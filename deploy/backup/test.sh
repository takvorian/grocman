#!/bin/bash
# Tests of deploy/backup/backup.sh: validation, schedule (also on daylight saving time days), retry and back-off,
# health, dump files, stop and rotation. Needs no database: mariadb-dump is replaced by a stub on PATH.
# Build the image first, then run from the repository root:
#   docker build -t grocman-backup:local deploy/backup
#   bash deploy/backup/test.sh [image]          (default image: grocman-backup:local)
# The script runs itself inside the image and sources the real /usr/local/bin/backup there.
# Exit code 0 = all tests passed, 1 = at least one failed.

set -u

if [[ -z "${GROCMAN_BACKUP_TEST_INSIDE:-}" ]]; then
    # Git Bash on Windows would rewrite /var/lib/mysql into a Windows path.
    export MSYS_NO_PATHCONV=1
    exec docker run --rm -i --tmpfs /var/lib/mysql -e GROCMAN_BACKUP_TEST_INSIDE=1 --entrypoint bash \
        "${1:-grocman-backup:local}" -c 'cat > /tmp/test.sh && exec bash /tmp/test.sh' < "${BASH_SOURCE[0]}"
fi

# shellcheck source=backup.sh
source /usr/local/bin/backup
# dump() keeps its lock on file descriptor 9 open in the calling shell, as it does in the short-lived "backup now"
# process; direct calls therefore run in a subshell, like the scheduler does.

export TZ=Europe/Berlin
BACKUP_TIME=03:00
BACKUP_KEEP_DAYS=14
WORK=$(mktemp -d)
DIR=$WORK/backup
STARTED=$WORK/started
FAILED=$WORK/failed
LOCK=$WORK/lock
STUBS=$WORK/stubs
export STUB_LOG=$WORK/stub-calls
export STUB_MODE=ok
export PATH="$STUBS:$PATH"
# The scheduler polls every 60 s; the simulation uses 5-minute steps, so the simulated times are multiples of
# 5 minutes. Single decisions below cover the minutes in between.
SIMULATION_STEP_SECONDS=300
STOP_LIMIT_SECONDS=3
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
    rm -rf "$DIR" "$FAILED" "$STARTED" "$STUB_LOG"
    mkdir -p "$DIR"
    touch "$STUB_LOG"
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

stub_calls() {
    wc -l < "$STUB_LOG" | tr -d ' '
}

# mariadb-dump stub: STUB_MODE ok (prints SQL), fail (exit 2) or slow (prints, then sleeps).
mkdir -p "$STUBS"
cat > "$STUBS/mariadb-dump" << 'STUB'
#!/bin/bash
echo "$$" >> "$STUB_LOG"
case "$STUB_MODE" in
    ok) echo "-- stub dump" ;;
    fail) echo "stub: cannot connect" >&2; exit 2 ;;
    slow) echo "-- stub dump"; exec sleep 20 ;;
esac
STUB
chmod 755 "$STUBS/mariadb-dump"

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
check "unset settings are rejected, not a shell error" rejected \
    "$( (unset BACKUP_TIME BACKUP_KEEP_DAYS TZ; validate > /dev/null 2>&1) && echo ok || echo rejected)"
# $1 = backup directory, $2 = password.
environment_result() {
    local DIR=$1 MYSQL_PWD=$2
    if (require_environment > /dev/null 2>&1); then echo ok; else echo rejected; fi
}

check "missing password is rejected" rejected "$(environment_result /proc "")"
check "directory without a mounted volume is rejected" rejected "$(environment_result "$WORK" x)"
check "password and mounted volume are accepted" ok "$(environment_result /proc x)"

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

# --- Single decisions ---------------------------------------------------------------------------------------------

# $1 = time zone, $2 = backup time, $3 = now, $4 = newest dump name or empty.
decision() {
    local -x TZ=$1
    local BACKUP_TIME=$2
    if due "$3" "${4:+$DIR/$4}"; then echo dump; else echo wait; fi
}

B=Europe/Berlin
check "no dump yet" dump "$(decision $B 03:00 2026-12-18_2204 "")"
check "newest dump two days old" dump "$(decision $B 03:00 2026-12-20_0915 grocman-2026-12-18_030000.sql.gz)"
check "before the time, yesterday's dump exists" wait "$(decision $B 03:00 2026-12-19_0259 grocman-2026-12-18_030000.sql.gz)"
check "at the time" dump "$(decision $B 03:00 2026-12-19_0300 grocman-2026-12-18_030000.sql.gz)"
check "after today's dump" wait "$(decision $B 03:00 2026-12-19_0301 grocman-2026-12-19_030012.sql.gz)"
check "manual dump after the time counts" wait "$(decision $B 03:00 2026-12-19_2200 grocman-2026-12-19_120000.sql.gz)"
check "manual dump before the time does not count" dump \
    "$(decision $B 03:00 2026-12-19_0300 grocman-2026-12-19_010000.sql.gz)"
check "New Year, before the time" wait "$(decision $B 03:00 2027-01-01_0000 grocman-2026-12-31_030000.sql.gz)"
check "New Year, missed day" dump "$(decision $B 03:00 2027-01-01_0100 grocman-2026-12-30_030000.sql.gz)"
check "23:59, one minute before" wait "$(decision $B 23:59 2027-03-28_2358 grocman-2027-03-27_235900.sql.gz)"
check "23:59, at the time" dump "$(decision $B 23:59 2027-03-28_2359 grocman-2027-03-27_235900.sql.gz)"
check "02:59 fall back, first pass" dump "$(decision $B 02:59 2026-10-25_0259 grocman-2026-10-24_025900.sql.gz)"
check "02:59 fall back, second pass" wait "$(decision $B 02:59 2026-10-25_0259 grocman-2026-10-25_025900.sql.gz)"
check "02:59 fall back, second hour before the time" wait \
    "$(decision $B 02:59 2026-10-25_0210 grocman-2026-10-25_025900.sql.gz)"
# A missed day whose backup time falls into the spring-forward gap of today: only noon-based arithmetic works.
check "missed day plus spring-forward gap, Europe/Berlin" dump \
    "$(decision $B 02:30 2027-03-28_0130 grocman-2027-03-26_023000.sql.gz)"
check "missed day plus spring-forward gap, America/New_York" dump \
    "$(decision America/New_York 02:30 2027-03-14_0100 grocman-2027-03-12_023000.sql.gz)"

# --- Dumps dated in the future --------------------------------------------------------------------------------------

reset_dir
create grocman-2026-12-18_030000.sql.gz grocman-2027-01-05_030000.sql.gz
check "future dump ignored for scheduling" "$DIR/grocman-2026-12-18_030000.sql.gz" \
    "$(newest_dump_until 2026-12-19_0200)"
check "future dump makes the day due" dump \
    "$(decision $B 03:00 2026-12-19_0300 "$(basename "$(newest_dump_until 2026-12-19_0300)")")"
WARNED_FUTURE=
warnings=$( (warn_future 2026-12-19_0300; warn_future 2026-12-19_0301) 2>&1 | grep -c WARNING)
check "future dump warned once" 1 "$warnings"
check "future dump kept" "grocman-2026-12-18_030000.sql.gz grocman-2027-01-05_030000.sql.gz" "$(listing)"
reset_dir
create grocman-2027-01-05_030000.sql.gz
check "only a future dump: none counts" "" "$(newest_dump_until 2026-12-19_0300)"

# --- Dump files (real clock, stubbed mariadb-dump) -----------------------------------------------------------------

reset_dir
STUB_MODE=ok
(dump) > /dev/null 2>&1
file=$(newest_dump)
check "successful dump creates a file" yes "$([[ -n "$file" ]] && echo yes || echo no)"
check "dump file readable by the owner only" 600 "$(stat -c %a "$file" 2> /dev/null)"
check "dump file holds the compressed output" "-- stub dump" "$(zcat "$file" 2> /dev/null)"
check "successful dump clears the failure flag" no "$([[ -e "$FAILED" ]] && echo yes || echo no)"
reset_dir
STUB_MODE=fail
(dump) > /dev/null 2>&1
check "failed dump leaves no file" "" "$(listing)"
check "failed dump sets the failure flag" yes "$([[ -e "$FAILED" ]] && echo yes || echo no)"

# --- Scheduler pass: retry after a failed (also manual) run, back-off -----------------------------------------------

BACKUP_TIME=00:00
reset_dir
STUB_MODE=ok
(dump) > /dev/null 2>&1
FAILURES=0 RETRY_AT=0
tick > /dev/null 2>&1
check "today's dump exists: no further dump" 1 "$(stub_calls)"
touch "$FAILED"
tick > /dev/null 2>&1
check "failure flag (e.g. failed manual run): retried although today's dump exists" 2 "$(stub_calls)"
check "retry success clears the flag" no "$([[ -e "$FAILED" ]] && echo yes || echo no)"

fake_epoch=1000000
# shellcheck disable=SC2329 # replaces the clock seam that tick() calls
epoch_now() { echo "$fake_epoch"; }
reset_dir
touch "$FAILED"
STUB_MODE=fail
FAILURES=0 RETRY_AT=0
attempts=""
for offset in 0 59 60 179 180 419 420; do
    fake_epoch=$((1000000 + offset))
    tick > /dev/null 2>&1
    attempts="$attempts $offset:$(stub_calls)"
done
check "back-off after failures: 1 min, 2 min, 4 min" " 0:1 59:1 60:2 179:2 180:3 419:3 420:4" "$attempts"
check "failures counted" 4 "$FAILURES"
STUB_MODE=ok
fake_epoch=$((1000000 + 420 + 480))
tick > /dev/null 2>&1
check "success after failures resets the back-off" "0 0" "$FAILURES $RETRY_AT"
unset -f epoch_now
epoch_now() { date +%s; }
delays=""
for failures in 1 2 3 4 5 6 7 8 20; do
    delays="$delays $(retry_delay "$failures")"
done
check "back-off 1, 2, 4 ... capped at 60 minutes" " 60 120 240 480 960 1920 3600 3600 3600" "$delays"
BACKUP_TIME=03:00

# --- Health (real clock) ------------------------------------------------------------------------------------------

health_result() {
    local output status
    output=$( (health) 2>&1)
    status=$?
    echo "$status $output"
}

reset_dir
touch "$FAILED"
create "grocman-$(date +%Y-%m-%d_%H%M%S).sql.gz"
check "health: failed attempt" "1 last backup failed" "$(health_result)"
reset_dir
create grocman-2026-01-01_030000.sql.gz
touch -d "25 hours ago" "$DIR/grocman-2026-01-01_030000.sql.gz"
check "health: newest dump 25 hours old" "0 " "$(health_result)"
touch -d "27 hours ago" "$DIR/grocman-2026-01-01_030000.sql.gz"
check "health: newest dump 27 hours old" "1 newest backup is older than 26 hours" "$(health_result)"
create grocman-2099-01-01_030000.sql.gz
check "health: a fresh future-dated dump does not count" "1 newest backup is older than 26 hours" "$(health_result)"
reset_dir
touch -d "10 minutes ago" "$STARTED"
check "health: no dump yet, shortly after the start" "0 " "$(health_result)"
touch -d "2 hours ago" "$STARTED"
check "health: no dump yet, long after the start" "1 no backup yet" "$(health_result)"
create grocman-2099-01-01_030000.sql.gz
check "health: only a future-dated dump" "1 no backup yet" "$(health_result)"

# --- Stop during a running dump (real process group) ----------------------------------------------------------------

reset_dir
STUB_MODE=slow setsid bash -c 'source /usr/local/bin/backup; DIR=$0; LOCK=$1; FAILED=$2; trap stop TERM INT; dump & wait $!' \
    "$DIR" "$LOCK" "$FAILED" > /dev/null 2>&1 &
runner=$!
for _ in $(seq 1 50); do
    [[ -s "$STUB_LOG" ]] && compgen -G "$DIR/*.part" > /dev/null && break
    sleep 0.1
done
stub_pid=$(head -n 1 "$STUB_LOG")
check "slow dump is running" yes "$(compgen -G "$DIR/*.part" > /dev/null && echo yes || echo no)"
started_at=$(date +%s)
kill -TERM "$runner"
wait "$runner"
stop_status=$?
stop_seconds=$(($(date +%s) - started_at))
check "stop ends the runner with exit 0" 0 "$stop_status"
check "stop takes at most $STOP_LIMIT_SECONDS s (took $stop_seconds s)" yes \
    "$( ((stop_seconds <= STOP_LIMIT_SECONDS)) && echo yes || echo no)"
check "stop kills the running mariadb-dump" no "$(kill -0 "$stub_pid" 2> /dev/null && echo yes || echo no)"
check "stop removes the partial file" "" "$(listing)"
kill "$stub_pid" 2> /dev/null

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

rm -rf "$WORK"
echo "Backup tests: $passed passed, $failed failed."
((failed == 0))
