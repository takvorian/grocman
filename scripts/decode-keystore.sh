#!/bin/sh
# Decodes the app's release keystore from the secret GROCMAN_KEYSTORE_BASE64 into a file and checks that it opens
# (Pflichtenheft 3.4; docs/en/operations.md, "Signing key of the app"). CI runs it, a local release build may too:
#   sh scripts/decode-keystore.sh <keystore file>
# Reads GROCMAN_KEYSTORE_BASE64, GROCMAN_KEYSTORE_PASSWORD and GROCMAN_KEY_ALIAS from the environment and needs
# base64 and the JDK's keytool. Every character outside the base64 alphabet is dropped before decoding, so that a
# value with line breaks (CR, LF), a byte order mark or UTF-16 (PowerShell 5.1 "> file") still decodes.
# The file is created readable by the owner only. Nothing of the secrets is ever printed. On failure the file is
# deleted and the exit code is 1.

set -eu

if [ "$#" -ne 1 ]; then
    echo "usage: sh scripts/decode-keystore.sh <keystore file>" >&2
    exit 2
fi
target=$1
for name in GROCMAN_KEYSTORE_BASE64 GROCMAN_KEYSTORE_PASSWORD GROCMAN_KEY_ALIAS; do
    if [ -z "$(printenv "$name" || true)" ]; then
        echo "ERROR: $name is not set." >&2
        exit 1
    fi
done

fail() {
    rm -f "$target"
    echo "ERROR: $1 See docs/en/operations.md, \"Signing key of the app\"." >&2
    exit 1
}

umask 077
if ! printf '%s' "$GROCMAN_KEYSTORE_BASE64" | tr -cd 'A-Za-z0-9+/=' | base64 -d > "$target" 2> /dev/null; then
    fail "GROCMAN_KEYSTORE_BASE64 is not base64."
fi
# -storepass:env keeps the password off the command line.
if ! keytool -list -keystore "$target" -storepass:env GROCMAN_KEYSTORE_PASSWORD -alias "$GROCMAN_KEY_ALIAS" \
        > /dev/null 2>&1; then
    fail "GROCMAN_KEYSTORE_BASE64 is no keystore that opens with GROCMAN_KEYSTORE_PASSWORD and holds the key GROCMAN_KEY_ALIAS."
fi
echo "Keystore decoded and checked."
