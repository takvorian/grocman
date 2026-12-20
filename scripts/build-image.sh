#!/bin/sh
# Builds the complete image (E3: backend, web UI, APK) from the build outputs, locally and in CI alike.
# Run from anywhere, after the three builds (see docs/en/operations.md, "Building the image locally"):
#   (cd web && npm ci && npm run build)            -> web/dist
#   (cd android && ./gradlew assembleDebug)        -> optional APK; CI embeds the signed release APK
#   (cd backend && ./gradlew bootJar)              -> backend/build/libs
#   sh scripts/build-image.sh [tag ...]            default tag: grocman:local
# Optional labels from the environment (CI sets them): GROCMAN_IMAGE_VERSION, GROCMAN_IMAGE_REVISION,
# GROCMAN_IMAGE_SOURCE (repository URL). The creation time is the commit time when a revision is given.
# The web UI is required (exit code 1 without web/dist/index.html); without APK the image is built and
# /download/grocman.apk answers 404.

set -eu

root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"

if [ ! -f web/dist/index.html ]; then
    echo "ERROR: web/dist/index.html is missing: run 'npm ci && npm run build' in web/ first." >&2
    exit 1
fi
release_apk=android/app/build/outputs/apk/release/app-release.apk
debug_apk=android/app/build/outputs/apk/debug/app-debug.apk
if [ -f "$release_apk" ]; then
    echo "APK: $release_apk (release)"
elif [ -f "$debug_apk" ]; then
    echo "APK: $debug_apk (debug)"
else
    echo "No APK in android/app/build/outputs/apk: the image is built without it (download answers 404)."
fi

if [ "$#" -eq 0 ]; then
    set -- grocman:local
fi
tag_arguments=""
for tag in "$@"; do
    tag_arguments="$tag_arguments --tag $tag"
done

revision=${GROCMAN_IMAGE_REVISION:-}
created=""
if [ -n "$revision" ]; then
    created=$(git show -s --format=%cI "$revision")
fi

# shellcheck disable=SC2086 # the tag arguments are split on purpose; tags contain no spaces
docker build --file backend/Dockerfile $tag_arguments \
    --build-arg "VERSION=${GROCMAN_IMAGE_VERSION:-dev}" \
    --build-arg "REVISION=$revision" \
    --build-arg "CREATED=$created" \
    --build-arg "SOURCE=${GROCMAN_IMAGE_SOURCE:-}" \
    .
