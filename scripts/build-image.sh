#!/bin/sh
# Builds the complete image (E3: backend, web UI, APK) from the build outputs, locally and in CI alike.
# Run from anywhere, after the three builds (see docs/en/operations.md, "Building the image locally"):
#   (cd web && npm ci && npm run build)            -> web/dist
#   (cd android && ./gradlew assembleDebug)        -> the debug APK; CI embeds the signed release APK
#   (cd backend && ./gradlew bootJar)              -> backend/build/libs
#   sh scripts/build-image.sh [--apk debug|release|none] [tag ...]    default: --apk debug, tag grocman:local
# --apk chooses the APK explicitly, so that a leftover build output never goes in unnoticed: debug
# (app-debug.apk), release (the signed app-release.apk) or none (/download/grocman.apk answers 404). A chosen APK
# that is missing is an error. The script prints which web UI and which APK go into the image.
# Labels: GROCMAN_IMAGE_VERSION (default dev), GROCMAN_IMAGE_REVISION (default: the checked-out commit),
# GROCMAN_IMAGE_SOURCE (repository URL; also gives the documentation label). The creation time is the commit time.
# The web UI is required (exit code 1 without web/dist/index.html).

set -eu

root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"

apk_choice=debug
if [ "${1:-}" = --apk ]; then
    if [ "$#" -lt 2 ]; then
        echo "usage: sh scripts/build-image.sh [--apk debug|release|none] [tag ...]" >&2
        exit 2
    fi
    apk_choice=$2
    shift 2
fi
case "$apk_choice" in
    debug) apk=android/app/build/outputs/apk/debug/app-debug.apk ;;
    release) apk=android/app/build/outputs/apk/release/app-release.apk ;;
    none) apk= ;;
    *) echo "ERROR: --apk must be debug, release or none, not $apk_choice" >&2; exit 2 ;;
esac

# Prints path, size and modification time of a file.
describe() {
    echo "$1, $(wc -c < "$1" | tr -d ' ') bytes, modified $(date -r "$1" '+%Y-%m-%d %H:%M:%S')"
}

if [ ! -f web/dist/index.html ]; then
    echo "ERROR: web/dist/index.html is missing: run 'npm ci && npm run build' in web/ first." >&2
    exit 1
fi
echo "Web UI: web/dist ($(find web/dist -type f | wc -l | tr -d ' ') files), index.html: $(describe web/dist/index.html)"
if [ -z "$apk" ]; then
    echo "APK: none (--apk none): /download/grocman.apk answers 404."
elif [ -f "$apk" ]; then
    echo "APK ($apk_choice): $(describe "$apk")"
else
    echo "ERROR: --apk $apk_choice, but $apk is missing: build it first or choose another APK." >&2
    exit 1
fi

if [ "$#" -eq 0 ]; then
    set -- grocman:local
fi
tag_arguments=""
for tag in "$@"; do
    tag_arguments="$tag_arguments --tag $tag"
done

revision=${GROCMAN_IMAGE_REVISION:-$(git rev-parse HEAD 2> /dev/null || true)}
created=""
if [ -n "$revision" ]; then
    created=$(git show -s --format=%cI "$revision")
fi
source=${GROCMAN_IMAGE_SOURCE:-}
documentation=""
if [ -n "$source" ]; then
    documentation="$source/blob/main/docs/en/operations.md"
fi

# shellcheck disable=SC2086 # the tag arguments are split on purpose; tags contain no spaces
docker build --file backend/Dockerfile $tag_arguments \
    --build-arg "APK=$apk_choice" \
    --build-arg "VERSION=${GROCMAN_IMAGE_VERSION:-dev}" \
    --build-arg "REVISION=$revision" \
    --build-arg "CREATED=$created" \
    --build-arg "SOURCE=$source" \
    --build-arg "DOCUMENTATION=$documentation" \
    .
