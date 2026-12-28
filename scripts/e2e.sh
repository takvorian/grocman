#!/bin/sh
# Runs the end-to-end tests (Q-QA-5, e2e/) against a stack of their own (deploy/docker-compose.e2e.yml), locally and in
# CI alike: starts the stack from an existing image, waits until all of it is healthy, runs the tests, and removes
# the stack again, also after a failure, Ctrl+C or a closed terminal. One run at a time per machine. Run from
# anywhere, after building the image:
#   (cd web && npm ci && npm run build) && (cd backend && ./gradlew bootJar)
#   sh scripts/build-image.sh --apk none grocman:local
#   sh scripts/e2e.sh [--keep] [image] [-- arguments of "playwright test"]
#   sh scripts/e2e.sh --stop
#     image    default: GROCMAN_E2E_IMAGE, else grocman:local; never built here
#     --keep   leaves the stack running afterwards, and uses the one that is running already (for debugging)
#     --stop   removes a stack that was kept or left behind
# GROCMAN_E2E_HTTP_PORT, GROCMAN_E2E_MAIL_PORT: ports on localhost of the application (default 18090) and of the mail
# catcher (default 18091). Installs the packages of e2e/ and the browser if missing.
# Needs docker with Compose and Node. Exit code: that of the tests; 2 = usage; 1 also when the stack does not start.

set -eu

root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"

compose_file=deploy/docker-compose.e2e.yml
start_timeout_seconds=600
stop_timeout_seconds=10
log_file=e2e/test-results/stack.log

usage() {
    echo "usage: sh scripts/e2e.sh [--keep] [image] [-- playwright arguments] | --stop" >&2
    exit 2
}

compose() {
    docker compose --file "$compose_file" "$@"
}

remove_stack() {
    compose down --volumes --timeout "$stop_timeout_seconds"
}

# One run at a time on this machine, whatever checkout it comes from: Docker gives a container name only once, so
# creating this container (never started) is the lock. Its id tells this run's lock from a later one.
lock_name=grocman-e2e-lock
lock_id=

take_lock() {
    if ! lock_id=$(docker create --name "$lock_name" "$image" 2> /dev/null); then
        lock_id=
        echo "ERROR: another run of scripts/e2e.sh uses the stack grocman-e2e, or one was killed and left its lock" >&2
        echo "(container $lock_name). If no run is active: sh scripts/e2e.sh --stop" >&2
        exit 1
    fi
}

holds_lock() {
    [ -n "$lock_id" ] && [ "$(docker inspect --format '{{.Id}}' "$lock_name" 2> /dev/null)" = "$lock_id" ]
}

# Called by the EXIT trap only: keeps the exit code of the run. Removes only a stack this run has started, and none
# once --stop took the lock away. The terminal may be gone (HUP), so no failed output may end the clean-up.
finish() {
    status=$?
    trap - EXIT
    trap '' HUP INT TERM PIPE
    set +e
    if holds_lock; then
        if [ "$status" -ne 0 ] && [ "$stack_used" = true ]; then
            mkdir -p "$(dirname "$log_file")"
            compose logs --no-color > "$log_file" 2>&1
        fi
        if [ "$owns_stack" = true ]; then
            remove_stack > /dev/null 2>&1 || echo "WARNING: the stack could not be removed: sh scripts/e2e.sh --stop" >&2
        fi
        docker rm --volumes "$lock_id" > /dev/null 2>&1
        if [ "$status" -ne 0 ] && [ "$stack_used" = true ]; then
            echo "Failed. Log of the stack: $log_file" >&2
        fi
        if [ "$stack_used" = true ] && [ "$owns_stack" = false ]; then
            echo "The stack keeps running at $GROCMAN_E2E_URL; remove it with: sh scripts/e2e.sh --stop"
        fi
    fi
    exit "$status"
}

owns_stack=false
stack_used=false
keep=false
image=${GROCMAN_E2E_IMAGE:-grocman:local}
image_given=false
while [ "$#" -gt 0 ]; do
    case "$1" in
        --keep) keep=true ;;
        --stop)
            [ "$#" -eq 1 ] || usage
            remove_stack
            docker rm --force --volumes "$lock_name" > /dev/null 2>&1 || true
            exit 0
            ;;
        --) shift; break ;;
        -*) usage ;;
        *)
            [ "$image_given" = false ] || usage
            image=$1
            image_given=true
            ;;
    esac
    shift
done

export GROCMAN_E2E_IMAGE="$image"
export GROCMAN_E2E_URL="http://127.0.0.1:${GROCMAN_E2E_HTTP_PORT:-18090}"
export GROCMAN_E2E_MAIL_URL="http://127.0.0.1:${GROCMAN_E2E_MAIL_PORT:-18091}"

if ! docker image inspect "$image" > /dev/null 2>&1; then
    echo "ERROR: there is no local image $image; build it first: sh scripts/build-image.sh --apk none $image" >&2
    exit 1
fi

trap finish EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM

take_lock
running=$(compose ps --all --quiet)
if [ "$keep" = false ] && [ -n "$running" ]; then
    echo "ERROR: the stack grocman-e2e exists already: it was kept or left behind." >&2
    echo "Use it with --keep, or remove it: sh scripts/e2e.sh --stop" >&2
    exit 1
fi

if [ ! -f e2e/node_modules/.package-lock.json ] || [ e2e/package-lock.json -nt e2e/node_modules/.package-lock.json ]; then
    (cd e2e && npm ci)
fi
(cd e2e && npx playwright install chromium)

[ "$keep" = true ] || owns_stack=true
stack_used=true
echo "Starting the stack from $image"
compose up --detach --wait --wait-timeout "$start_timeout_seconds"
(cd e2e && npx playwright test "$@")
