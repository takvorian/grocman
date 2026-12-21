#!/bin/sh
# Prints the JDK version a Gradle build declares as its toolchain, so that CI installs exactly that one and the
# number lives in one place only:
#   sh scripts/jdk-version.sh backend    JavaLanguageVersion.of(<n>) in backend/build.gradle.kts
#   sh scripts/jdk-version.sh android    jvmToolchain(<n>) in android/build-logic/build.gradle.kts
# Exit code 1 when the declaration is not found.

set -eu

root=$(cd "$(dirname "$0")/.." && pwd)
case "${1:-}" in
    backend) version=$(sed -n 's/.*JavaLanguageVersion\.of(\([0-9][0-9]*\)).*/\1/p' "$root/backend/build.gradle.kts") ;;
    android) version=$(sed -n 's/.*jvmToolchain(\([0-9][0-9]*\)).*/\1/p' "$root/android/build-logic/build.gradle.kts") ;;
    *) echo "usage: sh scripts/jdk-version.sh backend|android" >&2; exit 2 ;;
esac
if [ -z "$version" ] || [ "$(printf '%s\n' "$version" | wc -l)" -ne 1 ]; then
    echo "no single toolchain declaration found for $1" >&2
    exit 1
fi
echo "$version"
