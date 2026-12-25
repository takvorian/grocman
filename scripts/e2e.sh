#!/bin/sh
# Runs the end-to-end tests (Q-QA-5, e2e/) against a stack of their own (deploy/docker-compose.e2e.yml), locally and in
# CI alike: starts the stack from an existing image, waits until the application is healthy, runs the tests, and
# removes the stack again, also after a failure or Ctrl+C. Run from anywhere, after building the image:
#   (cd web && npm ci && npm run build) && (cd backend && ./gradlew bootJar)
#   sh scripts/build-image.sh --apk none grocman:local
#   sh scripts/e2e.sh [--keep] [image] [-- arguments of "playwright test"]
#   sh scripts/e2e.sh --stop
#     image    default: GROCMAN_E2E_IMAGE, else grocman:local; never built here
#     --keep   leaves the stack running afterwards, and uses the one that is running already (for debugging)
#     --stop   removes a stack that was kept or left behind
# GROCMAN_E2E_HTTP_PORT: port on localhost (default 18090). Installs the packages of e2e/ and the browser if missing.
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

# Called by the EXIT trap only: keeps the exit code of the run.
finish() {
    status=$?
    trap - EXIT
    trap '' INT TERM
    if [ "$status" -ne 0 ]; then
        mkdir -p "$(dirname "$log_file")"
        compose logs --no-color > "$log_file" 2>&1 || true
        echo "Failed. Log of the stack: $log_file" >&2
    fi
    if [ "$keep" = true ]; then
        echo "The stack keeps running at $GROCMAN_E2E_URL; remove it with: sh scripts/e2e.sh --stop"
    else
        remove_stack || echo "WARNING: the stack could not be removed: sh scripts/e2e.sh --stop" >&2
    fi
    exit "$status"
}

keep=false
image=${GROCMAN_E2E_IMAGE:-grocman:local}
image_given=false
while [ "$#" -gt 0 ]; do
    case "$1" in
        --keep) keep=true ;;
        --stop)
            [ "$#" -eq 1 ] || usage
            remove_stack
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

if ! docker image inspect "$image" > /dev/null 2>&1; then
    echo "ERROR: there is no local image $image; build it first: sh scripts/build-image.sh --apk none $image" >&2
    exit 1
fi
running=$(compose ps --all --quiet)
if [ "$keep" = false ] && [ -n "$running" ]; then
    echo "ERROR: the stack grocman-e2e exists already, kept or used by another run." >&2
    echo "Use it with --keep, or remove it: sh scripts/e2e.sh --stop" >&2
    exit 1
fi

if [ ! -f e2e/node_modules/.package-lock.json ] || [ e2e/package-lock.json -nt e2e/node_modules/.package-lock.json ]; then
    (cd e2e && npm ci)
fi
(cd e2e && npx playwright install chromium)

trap finish EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

echo "Starting the stack from $image"
compose up --detach --wait --wait-timeout "$start_timeout_seconds"
(cd e2e && npx playwright test "$@")
