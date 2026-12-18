#!/bin/bash
# GrocMan backup (Pflichtenheft 3.4): daily dump of the GrocMan database into /backup.
#
# Usage: backup schedule | now | health
#   schedule  runs forever (default command of the image): checks the clock every minute and dumps when the daily
#             time has passed without a dump since then, or when the last attempt failed
#   now       dumps immediately (docker exec grocman-backup backup now)
#   health    health check of the image
#
# Environment: BACKUP_TIME (HH:MM), BACKUP_KEEP_DAYS (1-9999), TZ (time zone of BACKUP_TIME and the file names),
# MYSQL_PWD (password of the database user grocman on host db). The image sets the same defaults as Compose.
# Files: /backup/grocman-YYYY-MM-DD_HHMMSS.sql.gz (a volume must be mounted there).
# Tests: deploy/backup/test.sh (sources this file and replaces the clock seams and the paths).

set -u -o pipefail
umask 077

DIR=/backup
PATTERN='grocman-[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]_[0-9][0-9][0-9][0-9][0-9][0-9].sql.gz'
STARTED=/tmp/backup-started
FAILED=/tmp/backup-failed
LOCK=/tmp/backup.lock
POLL_SECONDS=60
MAX_RETRY_SECONDS=3600
MAX_BACKOFF_STEPS=6
HEALTHY_AGE_MINUTES=1560
FIRST_DUMP_GRACE_MINUTES=60
LOG_PREFIX=
WARNED_FUTURE=
FAILURES=0
RETRY_AT=0

# Clock seams; the tests replace them.
now_stamp() { date +%Y-%m-%d_%H%M; }
today() { date +%F; }
epoch_now() { date +%s; }

# Manual runs (docker exec) also write to the container log, i.e. the standard output of PID 1.
log() {
    local line
    line="$(date -Iseconds) $LOG_PREFIX$*"
    echo "$line"
    if [[ -n "$LOG_PREFIX" && $$ -ne 1 ]]; then
        echo "$line" >> /proc/1/fd/1 2> /dev/null || true
    fi
}

validate() {
    local ok=0
    if [[ ! "${BACKUP_TIME-}" =~ ^([01][0-9]|2[0-3]):[0-5][0-9]$ ]]; then
        log "Invalid GROCMAN_BACKUP_TIME '${BACKUP_TIME-}': expected HH:MM between 00:00 and 23:59" >&2
        ok=1
    fi
    if [[ ! "${BACKUP_KEEP_DAYS-}" =~ ^[1-9][0-9]{0,3}$ ]]; then
        log "Invalid GROCMAN_BACKUP_KEEP_DAYS '${BACKUP_KEEP_DAYS-}': expected a whole number from 1 to 9999" >&2
        ok=1
    fi
    if [[ -z "${TZ-}" || "$TZ" == *..* || ! -f "/usr/share/zoneinfo/$TZ" ]]; then
        log "Invalid GROCMAN_BACKUP_TIME_ZONE '${TZ-}': expected a time zone such as Europe/Berlin" >&2
        ok=1
    fi
    return $ok
}

# Checks what a dump needs besides valid settings: the password and a volume at /backup.
require_environment() {
    local ok=0
    if [[ -z "${MYSQL_PWD-}" ]]; then
        log "MYSQL_PWD is not set: pass the password of the database user grocman (GROCMAN_DB_PASSWORD)" >&2
        ok=1
    fi
    if ! mountpoint -q "$DIR"; then
        log "No volume is mounted at $DIR: dumps would be lost with the container (e.g. -v grocman-backup:$DIR)" >&2
        ok=1
    fi
    return $ok
}

# Prints YYYY-MM-DD_HHMM of a dump file name.
stamp_of() {
    local name=${1##*/grocman-}
    echo "${name:0:15}"
}

# File names sort chronologically.
newest_dump() {
    local file newest=
    for file in "$DIR"/$PATTERN; do
        [[ -e "$file" ]] && newest=$file
    done
    echo "$newest"
}

# $1 = now as YYYY-MM-DD_HHMM. Prints the newest dump that is not dated after now, or nothing.
newest_dump_until() {
    local file newest=
    for file in "$DIR"/$PATTERN; do
        [[ -e "$file" ]] || continue
        [[ "$(stamp_of "$file")" > "$1" ]] || newest=$file
    done
    echo "$newest"
}

# $1 = now as YYYY-MM-DD_HHMM. Logs each dump dated after now once.
warn_future() {
    local file
    for file in "$DIR"/$PATTERN; do
        [[ -e "$file" ]] || continue
        if [[ "$(stamp_of "$file")" > "$1" && " $WARNED_FUTURE " != *" $file "* ]]; then
            log "WARNING: $file is dated in the future and is ignored; check the clock of the host" >&2
            WARNED_FUTURE="$WARNED_FUTURE $file"
        fi
    done
}

# $1 = now as YYYY-MM-DD_HHMM. Prints the most recent scheduled point in time in the same format. Only noon is
# used for date arithmetic, so daylight saving time gaps and overlaps cannot break it.
last_slot() {
    local day=${1%_*} time=${1#*_} slot=${BACKUP_TIME/:/}
    if [[ "$time" < "$slot" ]]; then
        day=$(date -d "$day 12:00 1 day ago" +%F) || return 1
    fi
    echo "${day}_$slot"
}

# $1 = now as YYYY-MM-DD_HHMM, $2 = newest dump file or empty. True when no dump exists since the last slot.
due() {
    local slot
    slot=$(last_slot "$1") || return 1
    [[ -z "$2" ]] && return 0
    [[ "$(stamp_of "$2")" < "$slot" ]]
}

# $1 = number of failed attempts in a row. Prints the seconds to wait: 1, 2, 4 ... at most 60 minutes.
retry_delay() {
    local steps=$(($1 - 1)) delay
    ((steps > MAX_BACKOFF_STEPS)) && steps=$MAX_BACKOFF_STEPS
    delay=$((POLL_SECONDS << steps))
    ((delay > MAX_RETRY_SECONDS)) && delay=$MAX_RETRY_SECONDS
    echo "$delay"
}

# Deletes dumps dated more than BACKUP_KEEP_DAYS days before today; never the newest, never other file names.
rotate() {
    local cutoff newest file
    cutoff=$(date -d "$(today) 12:00 $BACKUP_KEEP_DAYS days ago" +%F) || return 1
    newest=$(newest_dump)
    for file in "$DIR"/$PATTERN; do
        [[ -e "$file" && "$file" != "$newest" ]] || continue
        if [[ "$(stamp_of "$file")" < "$cutoff" ]]; then
            rm -f "$file" && log "Deleted old backup $file"
        fi
    done
}

dump() {
    local file
    exec 9> "$LOCK"
    if ! flock -n 9; then
        log "BACKUP FAILED: another backup is running" >&2
        return 1
    fi
    file="$DIR/grocman-$(date +%Y-%m-%d_%H%M%S).sql.gz"
    if mariadb-dump --host=db --user=grocman --single-transaction --routines --events grocman \
        | gzip > "$file.part" && mv "$file.part" "$file"; then
        rm -f "$FAILED"
        log "Backup ok: $file"
        rotate
        return 0
    fi
    rm -f "$file.part"
    touch "$FAILED"
    log "BACKUP FAILED" >&2
    return 1
}

stop() {
    trap '' TERM INT
    log "Stopping"
    kill -TERM 0 2> /dev/null
    wait
    rm -f "$DIR"/*.part
    exit 0
}

# One pass of the scheduler loop. A failed attempt (also a manual one) is retried until a dump succeeds.
tick() {
    local now delay
    now=$(now_stamp)
    warn_future "$now"
    if (($(epoch_now) >= RETRY_AT)) \
        && { [[ -e "$FAILED" ]] || due "$now" "$(newest_dump_until "$now")"; }; then
        dump &
        if wait $!; then
            FAILURES=0 RETRY_AT=0
        else
            FAILURES=$((FAILURES + 1))
            delay=$(retry_delay "$FAILURES")
            RETRY_AT=$(($(epoch_now) + delay))
            log "Next attempt in $((delay / 60)) min"
        fi
    fi
}

schedule() {
    validate || exit 1
    require_environment || exit 1
    rm -f "$DIR"/*.part "$FAILED"
    touch "$STARTED"
    trap stop TERM INT
    log "Daily backup at $BACKUP_TIME ($TZ), keeping $BACKUP_KEEP_DAYS days"
    while true; do
        tick
        sleep "$POLL_SECONDS" &
        wait $!
    done
}

health() {
    local newest
    if [[ -e "$FAILED" ]]; then
        echo "last backup failed"
        exit 1
    fi
    newest=$(newest_dump_until "$(now_stamp)")
    if [[ -n "$newest" ]]; then
        [[ -n "$(find "$newest" -mmin -"$HEALTHY_AGE_MINUTES")" ]] && exit 0
        echo "newest backup is older than 26 hours"
        exit 1
    fi
    [[ -n "$(find "$STARTED" -mmin -"$FIRST_DUMP_GRACE_MINUTES" 2> /dev/null)" ]] && exit 0
    echo "no backup yet"
    exit 1
}

main() {
    case "${1:-}" in
        schedule) schedule ;;
        now)
            LOG_PREFIX="Manual: "
            validate && require_environment && dump
            ;;
        health) health ;;
        *)
            echo "Usage: backup schedule | now | health" >&2
            exit 2
            ;;
    esac
}

# Sourced by the tests: define the functions only.
if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
    main "$@"
fi
