#!/usr/bin/env bash
# Smoke test of the complete image (E3, Pflichtenheft 3.4), locally and in CI alike: starts the image with a MariaDB
# of its own, waits for /actuator/health and fetches the web UI, the texts of the sign-in page and the APK.
#   bash scripts/smoke-test-image.sh [image] [apk file]
#     image     default grocman:local
#     apk file  the APK that must be embedded (same size and SHA-256); without it the download may also be 404
# Containers and network are named grocman-smoke-*-<pid> and are removed at the end, also after a failure.
# Needs docker, curl and sha256sum. Exit code 0 = passed, 1 = failed.

set -euo pipefail

image=${1:-grocman:local}
expected_apk=${2:-}
# Git Bash on Windows would rewrite container paths and arguments that look like paths.
export MSYS_NO_PATHCONV=1

readonly MARIADB_IMAGE=mariadb:12.3
readonly START_TIMEOUT_SECONDS=300
readonly POLL_SECONDS=3
# Throw-away values of this test only.
readonly DB_PASSWORD=smoke-db-password
readonly SECRET_KEY=smoke-test-secret-key-not-for-production-use
readonly ADMIN_PASSWORD=smoke-admin-password

suffix=$$
network=grocman-smoke-$suffix
db=grocman-smoke-db-$suffix
app=grocman-smoke-app-$suffix
scratch=$(mktemp -d)
# With MSYS_NO_PATHCONV a Windows curl needs the Windows form of the scratch folder.
if command -v cygpath > /dev/null 2>&1; then
    scratch_native=$(cygpath -m "$scratch")
else
    scratch_native=$scratch
fi
failures=0

cleanup() {
    docker rm -f "$app" "$db" > /dev/null 2>&1 || true
    docker network rm "$network" > /dev/null 2>&1 || true
    rm -rf "$scratch"
}
trap cleanup EXIT

fail() {
    echo "FAIL: $1"
    failures=$((failures + 1))
}

pass() {
    echo "ok:   $1"
}

# Waits until the container's health check reports "healthy"; prints its log and stops when it ends or times out.
wait_healthy() {
    local container=$1 waited=0 status
    while true; do
        status=$(docker inspect --format '{{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{end}}' \
            "$container")
        case "$status" in
            "running healthy") return 0 ;;
            running*) ;;
            *) echo "container $container is $status"; docker logs "$container" 2>&1 | tail -50; exit 1 ;;
        esac
        if [ "$waited" -ge "$START_TIMEOUT_SECONDS" ]; then
            echo "container $container not healthy after $START_TIMEOUT_SECONDS s"
            docker logs "$container" 2>&1 | tail -50
            exit 1
        fi
        sleep "$POLL_SECONDS"
        waited=$((waited + POLL_SECONDS))
    done
}

# GET a path; writes body and headers to the scratch folder and prints the status code.
fetch() {
    curl --silent --show-error --output "$scratch_native/body" --dump-header "$scratch_native/headers" \
        --write-out '%{http_code}' \
        "http://127.0.0.1:$port$1"
}

header() {
    grep -i "^$1:" "$scratch/headers" | head -1 | cut -d: -f2- | tr -d '\r' | sed 's/^ *//'
}

echo "Smoke test of $image"
docker network create "$network" > /dev/null
docker run --detach --name "$db" --network "$network" \
    --env MARIADB_DATABASE=grocman --env MARIADB_USER=grocman --env "MARIADB_PASSWORD=$DB_PASSWORD" \
    --env MARIADB_RANDOM_ROOT_PASSWORD=1 \
    --health-cmd 'healthcheck.sh --connect --innodb_initialized' --health-interval 3s --health-retries 40 \
    "$MARIADB_IMAGE" > /dev/null
wait_healthy "$db"
pass "database started"

docker run --detach --name "$app" --network "$network" --publish 127.0.0.1::8080 \
    --env "GROCMAN_DB_URL=jdbc:mariadb://$db:3306/grocman" --env GROCMAN_DB_USER=grocman \
    --env "GROCMAN_DB_PASSWORD=$DB_PASSWORD" --env "GROCMAN_ADMIN_PASSWORD=$ADMIN_PASSWORD" \
    --env "GROCMAN_SECRET_KEY=$SECRET_KEY" --memory 1g \
    "$image" > /dev/null
wait_healthy "$app"
port=$(docker port "$app" 8080/tcp | head -1 | sed 's/.*://')
pass "application healthy (Docker health check /actuator/health), port $port"

status=$(fetch /actuator/health)
if [ "$status" = 200 ] && grep -q '"status":"UP"' "$scratch/body"; then pass "/actuator/health is UP"; else
    fail "/actuator/health answered $status"; fi

status=$(fetch /)
if [ "$status" = 200 ] && grep -q '<div id="app">' "$scratch/body"; then pass "/ is the web UI"; else
    fail "/ answered $status without the web UI"; fi
if [ -n "$(header Content-Security-Policy)" ]; then pass "/ has a Content-Security-Policy"; else
    fail "/ has no Content-Security-Policy"; fi

status=$(fetch /login)
if [ "$status" = 200 ] && grep -q '<div id="app">' "$scratch/body"; then pass "/login falls back to the web UI"; else
    fail "/login answered $status"; fi

status=$(fetch '/api/v1/i18n/en?scope=web')
if [ "$status" = 200 ] && grep -q '"web.login.' "$scratch/body"; then pass "texts of the sign-in page"; else
    fail "/api/v1/i18n/en?scope=web answered $status"; fi

status=$(fetch /download/grocman.apk)
if [ -n "$expected_apk" ]; then
    expected_size=$(wc -c < "$expected_apk" | tr -d ' ')
    actual_size=$(wc -c < "$scratch/body" | tr -d ' ')
    expected_hash=$(sha256sum < "$expected_apk" | cut -d' ' -f1)
    actual_hash=$(sha256sum < "$scratch/body" | cut -d' ' -f1)
    if [ "$status" = 200 ] && [ "$actual_size" = "$expected_size" ] && [ "$actual_hash" = "$expected_hash" ]; then
        pass "/download/grocman.apk is the expected APK ($actual_size bytes)"
    else
        fail "/download/grocman.apk answered $status with $actual_size bytes, expected $expected_size bytes"
    fi
    if [ "$(header Content-Type)" = application/vnd.android.package-archive ]; then pass "APK content type"; else
        fail "APK content type is $(header Content-Type)"; fi
elif [ "$status" = 200 ] || [ "$status" = 404 ]; then
    pass "/download/grocman.apk answered $status (no APK given to compare)"
else
    fail "/download/grocman.apk answered $status"
fi

status=$(fetch /api/v1/me)
if [ "$status" = 401 ]; then pass "/api/v1/me needs a sign-in"; else fail "/api/v1/me answered $status"; fi

if [ "$failures" -gt 0 ]; then
    echo "Smoke test: $failures check(s) failed."
    docker logs "$app" 2>&1 | tail -30
    exit 1
fi
echo "Smoke test passed."
