#!/usr/bin/env bash
# Single-publisher guard for Radd Stream APK publishes.
#
# Why: on 24 Dec 2026 two publish lanes raced. One published APK4423
# (green CI427, config v25), the other published APK4424 as GitHub
# Latest, deleted the 4423 release mid-publish, and overwrote
# radd-stream.apk on both VMs. Only one publisher may run at a time.
#
# Usage:
#   scripts/publish_lock.sh run <command...>   # run under the lock
#   scripts/publish_lock.sh check              # exit 0 free, 75 held
#
# The lock is an flock on ${RADD_PUBLISH_LOCK:-/tmp/radd-publish.lock}.
# A second publisher is refused at once (exit 75, EX_TEMPFAIL) with
# the holder pid/start time; it must wait for the first publish to
# finish and then re-verify tip/CI/config before publishing anything.
# Never delete the lock file to force a publish.
set -u

LOCK_FILE="${RADD_PUBLISH_LOCK:-/tmp/radd-publish.lock}"
HOLDER_FILE="${LOCK_FILE}.holder"

usage() {
    echo "usage: $0 run <command...> | check" >&2
    exit 64
}

refuse() {
    echo "REFUSED: another APK publish is already running." >&2
    if [ -f "$HOLDER_FILE" ]; then
        echo "holder: $(cat "$HOLDER_FILE" 2>/dev/null)" >&2
    fi
    echo "Wait for it to finish, then re-verify tip, CI, config and" >&2
    echo "download-back SHA before publishing. Never force the lock." >&2
    exit 75
}

case "${1:-}" in
    check)
        exec 9>"$LOCK_FILE" || exit 1
        if flock -n 9; then
            echo "publish lock free: $LOCK_FILE"
            exit 0
        fi
        refuse
        ;;
    run)
        shift
        [ "$#" -ge 1 ] || usage
        exec 9>"$LOCK_FILE" || exit 1
        flock -n 9 || refuse
        printf 'pid=%s started=%s cmd=%s\n' "$$" \
            "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$*" > "$HOLDER_FILE"
        trap 'rm -f "$HOLDER_FILE"' EXIT
        "$@"
        ;;
    *)
        usage
        ;;
esac
