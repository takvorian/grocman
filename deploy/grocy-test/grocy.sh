#!/bin/sh
# Runs a throw-away Grocy on this machine, fills it with a made-up household and records what its API answers. The
# recordings are test data of the backend: the import from Grocy (FM-IMP) is built and tested against them.
#
# Usage: sh deploy/grocy-test/grocy.sh <step>
#   up       starts the stack (docker-compose.yml beside this script) and waits until Grocy answers
#   seed     fills a fresh instance; refuses one that is filled already
#   record   reads everything the import needs and writes it, byte for byte (but for the
#            kernel of this machine), to backend/src/test/resources/importing/grocy (or to $GROCY_RECORDINGS)
#   compare  records once more into a folder beside this script, compares that with the recordings there, apart from what
#            Grocy makes anew every time (normalise.php)
#   down     removes the stack with all its data
#
# The same recordings from a clean state: down, up, seed, record. See README.md.
set -eu

here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
recordings=${GROCY_RECORDINGS:-$root/backend/src/test/resources/importing/grocy}
address=http://127.0.0.1:18177
# No secret: it opens only this instance, which only this machine can reach and which seed.php fills with made-up data.
key=grocman-grocy-test-key

compose() {
  docker compose -f "$here/docker-compose.yml" "$@"
}

# Runs a script of this folder in the container of Grocy, which has PHP; Git Bash must leave the path alone.
in_grocy() {
  MSYS_NO_PATHCONV=1 docker exec -i -e "GROCY_KEY=$key" grocman-grocy php "/grocy-test/$1"
}

# fetch <file> <expected status> <key> <path>: one request, its answer as it came, one line of the index
fetch() {
  answered=$(curl -sS -g --max-time 60 -A grocman-grocy-test -H "GROCY-API-KEY: $3" -o "$target/$1" \
    -w '%{http_code}	%{content_type}' "$address$4")
  # curl writes no file for an answer without content
  [ -e "$target/$1" ] || : > "$target/$1"
  case $answered in
    "$2	"*) ;;
    *)
      echo "ERROR: GET $4 answered $answered instead of $2" >&2
      exit 1
      ;;
  esac
  printf 'GET %s\t%s\t%s\n' "$4" "$answered" "$1" >> "$target/index.tsv"
}

entity() {
  fetch "objects-$(printf %s "$1" | tr _ -).json" 200 "$key" "/api/objects/$1"
}

record_to() {
  target=$1
  mkdir -p "$target"
  if [ -n "$(ls -A "$target")" ]; then
    # Only a folder of recordings is emptied
    [ -e "$target/index.tsv" ] || { echo "ERROR: $target holds something else than recordings" >&2; exit 1; }
    rm -f "$target"/*
  fi
  printf 'request\tstatus\tcontent type\tfile\n' > "$target/index.tsv"

  fetch system-info.json 200 "$key" /api/system/info
  fetch system-time.json 200 "$key" /api/system/time
  fetch system-db-changed-time.json 200 "$key" /api/system/db-changed-time
  fetch system-config.json 200 "$key" /api/system/config
  fetch users.json 200 "$key" /api/users
  for name in quantity_units quantity_unit_conversions quantity_unit_conversions_resolved locations shopping_locations \
    product_groups products product_barcodes stock stock_log shopping_lists shopping_list recipes recipes_pos \
    recipes_nestings meal_plan meal_plan_sections userfields; do
    entity "$name"
  done
  fetch objects-stock-log-page.json 200 "$key" '/api/objects/stock_log?order=id:asc&limit=10&offset=20'
  fetch objects-stock-log-page-behind-the-end.json 200 "$key" '/api/objects/stock_log?order=id:asc&limit=10&offset=100000'
  fetch objects-products-single.json 200 "$key" /api/objects/products/1
  # azN2cTBob25pZy5wbmc= is k3vq0honig.png in Base64, the name of the picture in products.json
  fetch file-product-picture.png 200 "$key" /api/files/productpictures/azN2cTBob25pZy5wbmc=

  fetch error-wrong-key.txt 401 no-such-key /api/system/info
  fetch error-unknown-object.json 404 "$key" /api/objects/products/999999
  fetch error-unknown-entity.json 400 "$key" /api/objects/no_such_entity
  fetch error-unknown-picture.json 404 "$key" /api/files/productpictures/Z2lidC1lcy1uaWNodC5wbmc=

  # The one value that is not Grocy's: the kernel of the machine that records
  sed 's/"os":"[^"]*"/"os":"Linux"/' "$target/system-info.json" > "$target/system-info.tmp"
  mv "$target/system-info.tmp" "$target/system-info.json"

  if grep -rlF "$key" "$target"; then
    echo "ERROR: the API key is in the recordings named above" >&2
    exit 1
  fi
  echo "Recorded $(($(wc -l < "$target/index.tsv") - 1)) answers in $target"
}

# All recordings of a folder as one text without what differs from run to run
normalised() {
  for file in "$1"/*; do
    case $file in *.png) continue ;; esac
    printf '\n=== %s\n' "$(basename "$file")"
    cat "$file"
  done | in_grocy normalise.php
}

compare() {
  # Beside this script, never in the temporary folder of the machine; .gitignore names it
  work=$(mktemp -d "$here/.compare.XXXXXX")
  trap 'rm -rf "$work"' EXIT
  trap 'exit 1' HUP INT TERM
  record_to "$work/new"
  normalised "$recordings" > "$work/before.txt"
  normalised "$work/new" > "$work/after.txt"
  if diff "$work/before.txt" "$work/after.txt" \
    && cmp "$recordings/file-product-picture.png" "$work/new/file-product-picture.png"; then
    echo "The new recordings match those in $recordings"
  else
    echo "ERROR: the new recordings differ from those in $recordings (< there, > new)" >&2
    exit 1
  fi
}

case ${1:-} in
  up) compose up -d --wait --wait-timeout 300 ;;
  seed) in_grocy seed.php ;;
  record) record_to "$recordings" ;;
  compare) compare ;;
  down) compose down -v ;;
  *)
    echo "Usage: sh deploy/grocy-test/grocy.sh up|seed|record|compare|down" >&2
    exit 2
    ;;
esac
