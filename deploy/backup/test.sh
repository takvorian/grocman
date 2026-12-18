#!/bin/bash
# Tests of the schedule, validation, rotation and back-off rules of deploy/backup/backup.sh. Needs no database.
# Build the image first, then run from the repository root:
#   docker build -t grocman-backup:local deploy/backup
#   bash deploy/backup/test.sh [image]          (default image: grocman-backup:local)
# The script runs itself inside the image and sources the real /usr/local/bin/backup there.
# Exit code 0 = all tests passed, 1 = at least one failed.

set -u

if [[ -z "${GROCMAN_BACKUP_TEST_INSIDE:-}" ]]; then
    exec docker run --rm -i -e GROCMAN_BACKUP_TEST_INSIDE=1 --entrypoint bash "${1:-grocman-backup:local}" -s \
        < "${BASH_SOURCE[0]}"
fi

# shellcheck source=backup.sh
source /usr/local/bin/backup
set +o pipefail

export TZ=Europe/Berlin
BACKUP_TIME=03:00
BACKUP_KEEP_DAYS=14
DIR=$(mktemp -d)
# The scheduler polls every 60 s; the simulation uses 5-minute steps, so the tested times are multiples of 5 minutes.
SIMULATION_STEP_SECONDS=300
passed=0
failed=0

check() {
    if [[ "$2" == "$3" ]]; then
        passed=$((passed + 1))
    else
        failed=$((failed + 1))
        echo "FAIL: $1"
        echo "      expected: $2"
        echo "      actual:   $3"
    fi
}

reset_dir() {
    rm -rf "$DIR"
    mkdir -p "$DIR"
}

create() {
    local name
    for name in "$@"; do
        touch "$DIR/$name"
    done
}

listing() {
    (shopt -s nullglob && cd "$DIR" && files=(*) && echo "${files[*]}")
}

# --- Validation -------------------------------------------------------------------------------------------------

validation_result() {
    if (BACKUP_TIME=$1 BACKUP_KEEP_DAYS=$2 TZ=$3 validate > /dev/null 2>&1); then echo ok; else echo rejected; fi
}

for time in 00:00 03:00 12:30 23:59; do
    check "time $time is valid" ok "$(validation_result "$time" 14 Europe/Berlin)"
done
for time in 24:00 25:00 3:00 03:0 02:60 03-00 "" " 03:00" "03:00 "; do
    check "time [$time] is rejected" rejected "$(validation_result "$time" 14 Europe/Berlin)"
done
for keep in 1 14 9999; do
    check "keep days $keep is valid" ok "$(validation_result 03:00 "$keep" Europe/Berlin)"
done
for keep in 0 -3 x 1.5 10000 014 ""; do
    check "keep days [$keep] is rejected" rejected "$(validation_result 03:00 "$keep" Europe/Berlin)"
done
for zone in Europe/Berlin UTC America/New_York; do
    check "time zone $zone is valid" ok "$(validation_result 03:00 14 "$zone")"
done
for zone in Mars/Base ../etc/passwd Europe ""; do
    check "time zone [$zone] is rejected" rejected "$(validation_result 03:00 14 "$zone")"
done

# --- One scheduled dump per calendar day, also on daylight saving time days ----------------------------------------

# $1 = time zone, $2 = backup time, $3 = first of three simulated days. Walks the wall clock in steps, starting with
# a dump of the previous day, and prints the number of dumps per day ("2027-03-27=1 ...").
simulate() {
    local -x TZ=$1
    local BACKUP_TIME=$2 first=$3 start end previous newest now day
    local -A count=()
    start=$(date -d "$first 00:00" +%s)
    end=$(date -d "$(date -d "$first 12:00 3 days" +%F) 00:00" +%s)
    previous=$(date -d "$first 12:00 1 day ago" +%F)
    newest="$DIR/grocman-${previous}_${BACKUP_TIME/:/}00.sql.gz"
    while read -r now; do
        if due "$now" "$newest"; then
            newest="$DIR/grocman-${now}00.sql.gz"
            count[${now%_*}]=$((${count[${now%_*}]:-0} + 1))
        fi
    done < <(seq "$start" "$SIMULATION_STEP_SECONDS" $((end - 1)) | sed 's/^/@/' | date -f - +%Y-%m-%d_%H%M)
    for day in $(printf '%s\n' "${!count[@]}" | sort); do
        printf '%s=%s ' "$day" "${count[$day]}"
    done
}

one_per_day() {
    local first=$1
    printf '%s=1 %s=1 %s=1 ' "$first" "$(date -d "$first 12:00 1 day" +%F)" "$(date -d "$first 12:00 2 days" +%F)"
}

for time in 00:00 01:55 02:00 02:30 02:55 03:00 23:55; do
    # Spring forward (02:00-02:59 does not exist on 28 March 2027) and fall back (02:00-02:59 twice on 25 Oct 2026).
    check "Europe/Berlin spring forward, $time" "$(one_per_day 2027-03-27)" "$(simulate Europe/Berlin "$time" 2027-03-27)"
    check "Europe/Berlin fall back, $time" "$(one_per_day 2026-10-24)" "$(simulate Europe/Berlin "$time" 2026-10-24)"
done
for time in 02:30 01:30; do
    check "America/New_York spring forward, $time" "$(one_per_day 2027-03-13)" \
        "$(simulate America/New_York "$time" 2027-03-13)"
    check "America/New_York fall back, $time" "$(one_per_day 2026-10-31)" \
        "$(simulate America/New_York "$time" 2026-10-31)"
done
check "across New Year" "$(one_per_day 2026-12-31)" "$(simulate Europe/Berlin 03:00 2026-12-31)"
SIMULATION_STEP_SECONDS=60
check "Europe/Berlin spring forward, 23:59, one-minute steps" "$(one_per_day 2027-03-27)" \
    "$(simulate Europe/Berlin 23:59 2027-03-27)"
check "Europe/Berlin fall back, 02:59, one-minute steps" "$(one_per_day 2026-10-24)" \
    "$(simulate Europe/Berlin 02:59 2026-10-24)"

# --- Single decisions ---------------------------------------------------------------------------------------------

decision() {
    if due "$1" "$2"; then echo dump; else echo wait; fi
}

BACKUP_TIME=03:00
check "no dump yet" dump "$(decision 2026-12-18_2204 "")"
check "newest dump two days old" dump "$(decision 2026-12-20_0915 "$DIR/grocman-2026-12-18_030000.sql.gz")"
check "before the time, yesterday's dump exists" wait "$(decision 2026-12-19_0259 "$DIR/grocman-2026-12-18_030000.sql.gz")"
check "at the time" dump "$(decision 2026-12-19_0300 "$DIR/grocman-2026-12-18_030000.sql.gz")"
check "after today's dump" wait "$(decision 2026-12-19_0301 "$DIR/grocman-2026-12-19_030012.sql.gz")"
check "manual dump after the time counts" wait "$(decision 2026-12-19_2200 "$DIR/grocman-2026-12-19_120000.sql.gz")"
check "manual dump before the time does not count" dump \
    "$(decision 2026-12-19_0300 "$DIR/grocman-2026-12-19_010000.sql.gz")"
check "New Year, before the time" wait "$(decision 2027-01-01_0000 "$DIR/grocman-2026-12-31_030000.sql.gz")"
check "New Year, missed day" dump "$(decision 2027-01-01_0100 "$DIR/grocman-2026-12-30_030000.sql.gz")"

# --- Dumps dated in the future --------------------------------------------------------------------------------------

reset_dir
create grocman-2026-12-18_030000.sql.gz grocman-2027-01-05_030000.sql.gz
check "future dump ignored for scheduling" "$DIR/grocman-2026-12-18_030000.sql.gz" \
    "$(newest_dump_until 2026-12-19_0200)"
check "future dump makes the day due" dump "$(decision 2026-12-19_0300 "$(newest_dump_until 2026-12-19_0300)")"
WARNED_FUTURE=
warnings=$( (warn_future 2026-12-19_0300; warn_future 2026-12-19_0301) 2>&1 | grep -c WARNING)
check "future dump warned once" 1 "$warnings"
check "future dump kept" "grocman-2026-12-18_030000.sql.gz grocman-2027-01-05_030000.sql.gz" "$(listing)"
reset_dir
create grocman-2027-01-05_030000.sql.gz
check "only a future dump: none counts" "" "$(newest_dump_until 2026-12-19_0300)"

# --- Rotation -----------------------------------------------------------------------------------------------------

today() { echo 2026-12-18; }
BACKUP_KEEP_DAYS=14
reset_dir
create grocman-2026-11-01_030000.sql.gz grocman-2026-12-03_030000.sql.gz grocman-2026-12-04_030000.sql.gz \
    grocman-2026-12-18_030000.sql.gz restore.sql.gz grocman-copied.sql.gz grocman-2026-12-01.sql.gz
rotate > /dev/null
check "keep 14 days: from 4 December on, foreign names untouched" \
    "grocman-2026-12-01.sql.gz grocman-2026-12-04_030000.sql.gz grocman-2026-12-18_030000.sql.gz grocman-copied.sql.gz restore.sql.gz" \
    "$(listing)"
reset_dir
create grocman-2026-01-01_030000.sql.gz grocman-2026-02-01_030000.sql.gz
rotate > /dev/null
check "only old dumps: the newest stays" "grocman-2026-02-01_030000.sql.gz" "$(listing)"
BACKUP_KEEP_DAYS=1
reset_dir
create grocman-2026-12-16_030000.sql.gz grocman-2026-12-17_030000.sql.gz grocman-2026-12-18_030000.sql.gz
rotate > /dev/null
check "keep 1 day: yesterday and today" "grocman-2026-12-17_030000.sql.gz grocman-2026-12-18_030000.sql.gz" "$(listing)"

# --- Back-off -----------------------------------------------------------------------------------------------------

delays=""
for failures in 1 2 3 4 5 6 7 8 20; do
    delays="$delays $(retry_delay "$failures")"
done
check "back-off 1, 2, 4 ... 60 minutes" " 60 120 240 480 960 1920 3600 3600 3600" "$delays"

rm -rf "$DIR"
echo "Backup tests: $passed passed, $failed failed."
((failed == 0))
