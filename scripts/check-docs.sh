#!/bin/sh
# Checks that the English and German documentation match in structure (Q-DOC-1, Q-DOC-2):
#   - docs/en and docs/de contain the same files,
#   - README.md / README.de.md and every pair of files under docs/ have the same headings: same order, same levels
#     and the same dialog identifiers (W01, A03, ...) in each heading.
# Headings inside fenced code blocks are ignored. Needs only POSIX sh, find, awk, sort, diff
# (Linux and Windows Git Bash). Run from anywhere: sh scripts/check-docs.sh
# Exit code 0 = consistent, 1 = differences (printed), 2 = usage problem.

set -u

root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root" || exit 2

failures=0

fail() {
    echo "FAIL: $1"
    failures=$((failures + 1))
}

# Prints one line per heading: the level as "#" characters, followed by the identifiers found in the heading.
heading_outline() {
    awk '
        /^[ \t]*(```|~~~)/ { in_fence = !in_fence; next }
        in_fence { next }
        /^#+[ \t]/ {
            match($0, /^#+/)
            line = substr($0, 1, RLENGTH)
            rest = substr($0, RLENGTH + 1)
            while (match(rest, /[WA][0-9][0-9]/)) {
                line = line " " substr(rest, RSTART, RLENGTH)
                rest = substr(rest, RSTART + RLENGTH)
            }
            print line
        }
    ' "$1"
}

compare_headings() {
    english=$1
    german=$2
    if [ ! -f "$english" ] || [ ! -f "$german" ]; then
        fail "missing pair: $english / $german"
        return
    fi
    outline_en=$(heading_outline "$english")
    outline_de=$(heading_outline "$german")
    if [ -z "$outline_en" ]; then
        fail "$english has no headings"
    fi
    if [ "$outline_en" != "$outline_de" ]; then
        fail "different heading structure: $english / $german"
        printf '%s\n' "$outline_en" > "${TMPDIR:-/tmp}/check-docs-en.$$"
        printf '%s\n' "$outline_de" > "${TMPDIR:-/tmp}/check-docs-de.$$"
        diff "${TMPDIR:-/tmp}/check-docs-en.$$" "${TMPDIR:-/tmp}/check-docs-de.$$" | sed 's/^/    /'
        rm -f "${TMPDIR:-/tmp}/check-docs-en.$$" "${TMPDIR:-/tmp}/check-docs-de.$$"
    fi
}

if [ ! -d docs/en ] || [ ! -d docs/de ]; then
    echo "docs/en or docs/de not found below $root"
    exit 2
fi

files_en=$(cd docs/en && find . -type f -name '*.md' | sed 's|^\./||' | LC_ALL=C sort)
files_de=$(cd docs/de && find . -type f -name '*.md' | sed 's|^\./||' | LC_ALL=C sort)
if [ "$files_en" != "$files_de" ]; then
    fail "docs/en and docs/de contain different files"
    printf '    en: %s\n' $files_en
    printf '    de: %s\n' $files_de
fi

compare_headings README.md README.de.md
for file in $files_en; do
    compare_headings "docs/en/$file" "docs/de/$file"
done

if [ "$failures" -gt 0 ]; then
    echo "Documentation check: $failures problem(s)."
    exit 1
fi
echo "Documentation check: English and German documentation match ($(echo "$files_en" | wc -l | tr -d ' ') files in docs/ plus README)."
exit 0
