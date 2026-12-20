#!/bin/sh
# Version and tags of the published images (Pflichtenheft 3.4), the same for grocman and grocman-backup.
#   sh scripts/image-tags.sh <git ref> <commit sha>
# Prints two lines in the format of $GITHUB_OUTPUT:
#   version=<version for the OCI label and the app>   tags=<tags separated by spaces>
#   refs/heads/main  -> version main-<short sha>, tags: latest <short sha>
#   refs/tags/v1.2.3 -> version 1.2.3, tags: 1.2.3 1.2
#   refs/tags/v1.2.3-rc.1 (pre-release) -> version 1.2.3-rc.1, tags: 1.2.3-rc.1
# Only main pushes the commit tag, so that a tag run never moves it. The first tag is the one smoke-tested.
# Anything else is not published: exit code 1. The short SHA has 7 characters, as GitHub shows it.

set -eu

if [ "$#" -ne 2 ]; then
    echo "usage: sh scripts/image-tags.sh <git ref> <commit sha>" >&2
    exit 2
fi
ref=$1
sha=$2
short=$(printf '%s' "$sha" | cut -c1-7)
if ! printf '%s' "$short" | grep -Eq '^[0-9a-f]{7}$'; then
    echo "not a commit SHA: $sha" >&2
    exit 1
fi

case "$ref" in
    refs/heads/main)
        echo "version=main-$short"
        echo "tags=latest $short"
        ;;
    refs/tags/v*)
        version=${ref#refs/tags/v}
        if printf '%s' "$version" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+$'; then
            echo "version=$version"
            echo "tags=$version ${version%.*}"
        elif printf '%s' "$version" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+-[0-9A-Za-z.-]+$'; then
            echo "version=$version"
            echo "tags=$version"
        else
            echo "not a version tag (v<major>.<minor>.<patch>[-<pre-release>]): $ref" >&2
            exit 1
        fi
        ;;
    *)
        echo "only main and version tags v* are published, not $ref" >&2
        exit 1
        ;;
esac
