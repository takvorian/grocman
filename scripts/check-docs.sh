#!/bin/sh
# Checks that the English and German documentation match (Q-DOC-1, Q-DOC-2):
#   - docs/en and docs/de contain the same files;
#   - README.md / README.de.md and every pair of files under docs/ agree section by section in:
#     heading level and dialog identifiers (W01, A03, ...), code spans (`...`, placeholders <...> may be
#     translated), numbers in the text, number of table rows, list items and code blocks, the content of fenced
#     code blocks line by line (placeholders <...> may be translated), and link targets
#     (language folders and README.de.md are mapped to their English counterparts, #anchors are ignored).
# Needs only POSIX sh, find, awk, sort and diff (Linux and Windows Git Bash). Run from anywhere:
#   sh scripts/check-docs.sh
# Exit code 0 = consistent, 1 = differences (printed), 2 = usage problem.

set -u

root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root" || exit 2

failures=0
scratch=${TMPDIR:-/tmp}/check-docs.$$
trap 'rm -f "$scratch".en "$scratch".de' EXIT

fail() {
    echo "FAIL: $1"
    failures=$((failures + 1))
}

# Prints one block per section (a heading and the text up to the next heading) with everything that must be
# identical in both languages.
fingerprint() {
    awk '
        function flush() {
            if (section == "") return
            print section
            print "  code spans: " spans
            print "  numbers:    " numbers
            print "  links:      " links
            print "  table rows: " rows "  list items: " items "  code blocks: " blocks
            printf "%s", code
        }
        function start(heading) {
            flush()
            section = heading; spans = ""; numbers = ""; links = ""; rows = 0; items = 0; blocks = 0; code = ""
        }
        function add_spans(text,   span) {
            while (match(text, /`[^`]+`/)) {
                span = substr(text, RSTART + 1, RLENGTH - 2)
                gsub(/<[^>]*>/, "<>", span)
                spans = spans " [" span "]"
                text = substr(text, 1, RSTART - 1) " " substr(text, RSTART + RLENGTH)
            }
            return text
        }
        function add_links(text,   target) {
            while (match(text, /\]\([^)]*\)/)) {
                target = substr(text, RSTART + 2, RLENGTH - 3)
                sub(/#.*/, "", target)
                gsub(/README\.de\.md/, "README.md", target)
                gsub(/\/de\//, "/en/", target)
                sub(/^de\//, "en/", target)
                links = links " " target
                text = substr(text, 1, RSTART) " " substr(text, RSTART + RLENGTH)
            }
            return text
        }
        # Fenced code is compared line by line; only <...> placeholders may be translated.
        function add_code(text) {
            gsub(/<[^>]*>/, "<>", text)
            code = code "  code:       " text "\n"
        }
        function add_numbers(text) {
            while (match(text, /[0-9]+/)) {
                numbers = numbers " " substr(text, RSTART, RLENGTH)
                text = substr(text, RSTART + RLENGTH)
            }
        }
        BEGIN { section = "(before first heading)"; rows = 0; items = 0; blocks = 0; code = "" }
        /^[ \t]*(```|~~~)/ {
            if (!in_fence) blocks++
            in_fence = !in_fence
            add_code($0)
            next
        }
        in_fence { add_code($0); next }
        /^#+[ \t]/ {
            match($0, /^#+/)
            heading = substr($0, 1, RLENGTH)
            rest = substr($0, RLENGTH + 1)
            while (match(rest, /[WA][0-9][0-9]/)) {
                heading = heading " " substr(rest, RSTART, RLENGTH)
                rest = substr(rest, RSTART + RLENGTH)
            }
            start(heading)
            line = add_spans(rest)
            add_numbers(line)
            next
        }
        /^\|/ && $0 !~ /^\|[ \t:|-]+$/ { rows++ }
        /^[ \t]*([-*+]|[0-9]+\.)[ \t]/ {
            items++
            sub(/^[ \t]*([-*+]|[0-9]+\.)/, "")
        }
        {
            line = add_spans($0)
            line = add_links(line)
            add_numbers(line)
        }
        END { flush() }
    ' "$1"
}

compare_files() {
    english=$1
    german=$2
    if [ ! -f "$english" ] || [ ! -f "$german" ]; then
        fail "missing pair: $english / $german"
        return
    fi
    fingerprint "$english" > "$scratch".en
    fingerprint "$german" > "$scratch".de
    if ! grep -q '^#' "$scratch".en; then
        fail "$english has no headings"
    fi
    if ! diff "$scratch".en "$scratch".de > /dev/null; then
        fail "$english and $german differ (< English, > German):"
        diff "$scratch".en "$scratch".de | sed 's/^/    /'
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

compare_files README.md README.de.md
for file in $files_en; do
    compare_files "docs/en/$file" "docs/de/$file"
done

if [ "$failures" -gt 0 ]; then
    echo "Documentation check: $failures problem(s)."
    exit 1
fi
echo "Documentation check: English and German documentation match ($(echo "$files_en" | wc -l | tr -d ' ') files in docs/ plus README)."
exit 0
