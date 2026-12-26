#!/usr/bin/env bash
set -euo pipefail

fail=0
check_absent() {
  local label="$1"
  local pattern="$2"
  shift 2
  if grep -rnE "$pattern" "$@" >/tmp/handsfree_safety_hit.txt 2>/dev/null; then
    echo "FAIL [$label]:"
    cat /tmp/handsfree_safety_hit.txt
    fail=1
  else
    echo "OK   [$label]"
  fi
}

check_present() {
  local label="$1"
  local pattern="$2"
  local file="$3"
  if grep -qE "$pattern" "$file"; then
    echo "OK   [$label]"
  else
    echo "FAIL [$label]: missing '$pattern' in $file"
    fail=1
  fi
}

echo "Running Handsfree static safety audit..."

# 1. Zero ClipboardManager text injection
check_absent "no-clipboard" "ClipboardManager|setPrimaryClip" app/src/main core

# 2. Accessibility policy invariants
check_absent "no-isAccessibilityTool" 'isAccessibilityTool\s*=\s*"true"' app/src/main
check_present "no-gestures" 'android:canPerformGestures="false"' app/src/main/res/xml/accessibility_service_config.xml
check_present "a11y-description" 'android:description=' app/src/main/res/xml/accessibility_service_config.xml

# 3. Backup disabled & capture service kept debug-only
check_present "no-backup" 'android:allowBackup="false"' app/src/main/AndroidManifest.xml
check_absent "capture-debug-only" "UssdCaptureService" app/src/main/AndroidManifest.xml

# 4. Never log raw USSD dialog text, receipts, PINs, or passphrases
check_absent "no-sensitive-logging" 'Log\.[vdiwe]\([^)]*(rawText|receiptText|passphrase|userPin|pinText)' app/src/main

# 5. Keep executor locked to OemTelephonyPackages allowlist
check_present "executor-pkg-allowlist" "OemTelephonyPackages\.ALLOWED" app/src/main/java/com/handsfree/exec/UssdExecutorService.kt

# 6. Keep consumer UI free of internal developer jargon in string literals
if grep -rnE '"[^"]*(READ_PHONE_STATE|allowBackup=|SQLCipher|in CI)[^"]*"' app/src/main/java/com/handsfree/ui/ >/tmp/handsfree_safety_hit.txt 2>/dev/null; then
  echo "FAIL [no-ui-dev-jargon]:"
  cat /tmp/handsfree_safety_hit.txt
  fail=1
else
  echo "OK   [no-ui-dev-jargon]"
fi

# 7. No silent/background USSD execution
check_absent "no-background-ussd" "sendUssdRequest|SilentUssdClient" app/src/main

# 8. No consumer-facing session log sharing UI
check_absent "no-share-log-ui" "shareSessionLog|Session log" app/src/main/java/com/handsfree/MainActivity.kt app/src/main/java/com/handsfree/ui

rm -f /tmp/handsfree_safety_hit.txt
if [ "$fail" -ne 0 ]; then
  echo "Safety audit FAILED."
  exit 1
fi
echo "Safety audit PASSED."
