#!/usr/bin/env bash
set -euo pipefail

# Toggle Handsfree AccessibilityService via ADB on debuggable (dev) APK builds
# while preserving all other enabled accessibility services on the device.

PKG="com.handsfree"
AUTOMATION_CLS="com.handsfree.exec.UssdExecutorService"
CAPTURE_CLS="com.handsfree.capture.UssdCaptureService"

ACTION="toggle"
SERVICE="automation"
SERIAL="${ANDROID_SERIAL:-}"
ALLOW_RELEASE=0

usage() {
    cat <<'EOF'
Usage: scripts/adb-accessibility.sh [enable|disable|toggle|status] [options]

Options:
  --service <automation|capture|both>  Target service (default: automation)
  -s, --serial <serial>                ADB device serial (or set ANDROID_SERIAL)
  --allow-release                      Allow running even if installed build is non-debuggable
  -h, --help                           Show this help

Examples:
  scripts/adb-accessibility.sh toggle
  scripts/adb-accessibility.sh enable --service automation
  scripts/adb-accessibility.sh status
EOF
}

while [ "$#" -gt 0 ]; do
    case "$1" in
        enable|disable|toggle|status)
            ACTION="$1"
            shift
            ;;
        --service)
            SERVICE="${2:-}"
            shift 2
            ;;
        -s|--serial)
            SERIAL="${2:-}"
            shift 2
            ;;
        --allow-release)
            ALLOW_RELEASE=1
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "ERROR: Unknown argument: $1" >&2
            usage >&2
            exit 2
            ;;
    esac
done

case "$SERVICE" in
    automation|capture|both) ;;
    *)
        echo "ERROR: --service must be automation, capture, or both (got '$SERVICE')" >&2
        exit 2
        ;;
esac

if ! command -v adb >/dev/null 2>&1; then
    echo "ERROR: adb not found on PATH" >&2
    exit 1
fi

ADB_ARGS=()
if [ -n "$SERIAL" ]; then
    ADB_ARGS=(-s "$SERIAL")
else
    DEVICE_COUNT=$(adb devices | awk 'NR>1 && $2=="device" {count++} END {print count+0}')
    if [ "$DEVICE_COUNT" -eq 0 ]; then
        echo "ERROR: No authorized ADB device connected" >&2
        exit 1
    elif [ "$DEVICE_COUNT" -gt 1 ]; then
        echo "ERROR: Multiple ADB devices connected; pass -s <serial> or set ANDROID_SERIAL" >&2
        adb devices >&2
        exit 1
    fi
fi

adb_cmd() {
    adb "${ADB_ARGS[@]}" "$@"
}

if ! adb_cmd shell pm path "$PKG" 2>/dev/null | tr -d '\r' | grep -q "^package:"; then
    echo "ERROR: Package $PKG is not installed on device. Install the debug APK first (e.g. ./gradlew :app:installDebug)." >&2
    exit 1
fi

if [ "$ALLOW_RELEASE" -ne 1 ]; then
    if ! adb_cmd shell dumpsys package "$PKG" 2>/dev/null | tr -d '\r' | grep -q "DEBUGGABLE"; then
        echo "ERROR: Installed $PKG APK is not a debuggable dev build (missing DEBUGGABLE flag). Pass --allow-release to override." >&2
        exit 1
    fi
fi

FULL_AUTO="$PKG/$AUTOMATION_CLS"
SHORT_AUTO="$PKG/.${AUTOMATION_CLS#"$PKG."}"
FULL_CAP="$PKG/$CAPTURE_CLS"
SHORT_CAP="$PKG/.${CAPTURE_CLS#"$PKG."}"

read_enabled_services() {
    local raw
    raw=$(adb_cmd shell settings get secure enabled_accessibility_services 2>/dev/null | tr -d '\r' || true)
    if [ "$raw" = "null" ]; then
        raw=""
    fi
    printf '%s' "$raw"
}

contains_service() {
    local list="$1"
    local full="$2"
    local short="$3"
    local IFS=':'
    for entry in $list; do
        if [ "$entry" = "$full" ] || [ "$entry" = "$short" ]; then
            return 0
        fi
    done
    return 1
}

remove_service() {
    local list="$1"
    local full="$2"
    local short="$3"
    local out=""
    local IFS=':'
    for entry in $list; do
        if [ -n "$entry" ] && [ "$entry" != "$full" ] && [ "$entry" != "$short" ]; then
            if [ -n "$out" ]; then
                out="$out:$entry"
            else
                out="$entry"
            fi
        fi
    done
    printf '%s' "$out"
}

add_service() {
    local list="$1"
    local full="$2"
    local short="$3"
    local cleaned
    cleaned=$(remove_service "$list" "$full" "$short")
    if [ -n "$cleaned" ]; then
        printf '%s:%s' "$cleaned" "$full"
    else
        printf '%s' "$full"
    fi
}

print_status() {
    local list enabled_flag auto_state cap_state
    list=$(read_enabled_services)
    enabled_flag=$(adb_cmd shell settings get secure accessibility_enabled 2>/dev/null | tr -d '\r' || true)
    if contains_service "$list" "$FULL_AUTO" "$SHORT_AUTO"; then
        auto_state="ON"
    else
        auto_state="OFF"
    fi
    if contains_service "$list" "$FULL_CAP" "$SHORT_CAP"; then
        cap_state="ON"
    else
        cap_state="OFF"
    fi
    echo "accessibility_enabled=$enabled_flag automation=$auto_state capture=$cap_state"
    echo "enabled_accessibility_services=$list"
}

unlock_restricted_settings() {
    adb_cmd shell cmd appops set "$PKG" ACCESS_RESTRICTED_SETTINGS allow >/dev/null 2>&1 \
        || adb_cmd shell appops set "$PKG" ACCESS_RESTRICTED_SETTINGS allow >/dev/null 2>&1 \
        || true
}

if [ "$ACTION" = "status" ]; then
    print_status
    exit 0
fi

CURRENT=$(read_enabled_services)

if [ "$ACTION" = "toggle" ]; then
    case "$SERVICE" in
        automation)
            if contains_service "$CURRENT" "$FULL_AUTO" "$SHORT_AUTO"; then
                ACTION="disable"
            else
                ACTION="enable"
            fi
            ;;
        capture)
            if contains_service "$CURRENT" "$FULL_CAP" "$SHORT_CAP"; then
                ACTION="disable"
            else
                ACTION="enable"
            fi
            ;;
        both)
            if contains_service "$CURRENT" "$FULL_AUTO" "$SHORT_AUTO" && contains_service "$CURRENT" "$FULL_CAP" "$SHORT_CAP"; then
                ACTION="disable"
            else
                ACTION="enable"
            fi
            ;;
    esac
fi

UPDATED="$CURRENT"
if [ "$ACTION" = "enable" ]; then
    unlock_restricted_settings
    if [ "$SERVICE" = "automation" ] || [ "$SERVICE" = "both" ]; then
        UPDATED=$(add_service "$UPDATED" "$FULL_AUTO" "$SHORT_AUTO")
    fi
    if [ "$SERVICE" = "capture" ] || [ "$SERVICE" = "both" ]; then
        UPDATED=$(add_service "$UPDATED" "$FULL_CAP" "$SHORT_CAP")
    fi
    adb_cmd shell settings put secure enabled_accessibility_services "$UPDATED"
    adb_cmd shell settings put secure accessibility_enabled 1
else
    if [ "$SERVICE" = "automation" ] || [ "$SERVICE" = "both" ]; then
        UPDATED=$(remove_service "$UPDATED" "$FULL_AUTO" "$SHORT_AUTO")
    fi
    if [ "$SERVICE" = "capture" ] || [ "$SERVICE" = "both" ]; then
        UPDATED=$(remove_service "$UPDATED" "$FULL_CAP" "$SHORT_CAP")
    fi
    adb_cmd shell settings put secure enabled_accessibility_services "$UPDATED"
    if [ -z "$UPDATED" ]; then
        adb_cmd shell settings put secure accessibility_enabled 0
    fi
fi

print_status
