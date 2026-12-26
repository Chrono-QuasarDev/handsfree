# Google Play Launch Checklist — Handsfree (Consumer MVP)

> Scope: Consumer-facing MVP first (MTN, Telecel, AT Ghana). Agent Pro Mode is deferred.

## 1. Permissions & Manifest
- Only `CALL_PHONE` is requested (`INTERNET`, `READ_SMS`, `READ_CONTACTS`, and `READ_PHONE_STATE` are absent).
- `allowBackup="false"`, `fullBackupContent="false"`, `canPerformGestures="false"`.
- `UssdCaptureService` is registered only in `app/src/debug/AndroidManifest.xml` (excluded from release builds).
- Adaptive launcher icon + Android 13+ monochrome icon configured.
- Verified on every PR by `permissions-audit` and `safety-audit` CI jobs.

## 2. Play Console Data Safety Form
- **Does your app collect or share user data?** No.
- **Is all data processed strictly on-device?** Yes.
- **Network traffic:** None (no `INTERNET` permission in the release APK).
- **Local storage:** History, saved flows, and favorites are encrypted on-device (AES-256) and excluded from cloud backup.

## 3. AccessibilityService Declaration (`answer/10964491`)
- **`isAccessibilityTool`:** `false` (automation utility, not a disability aid).
- **Core functionality:** Helps users step through repetitive USSD menus (such as data bundles and balance checks) after they review and tap **Dial**.
- **Prominent Disclosure:** Standalone screen shown during onboarding and accessible anytime from **Settings → Accessibility disclosure**.
- **Strict limits:**
  - Active only while a user-initiated flow is running (scoped to phone/dialer packages via `OemTelephonyPackages.ALLOWED`, 90s watchdog).
  - Never reads other apps, messages, or notifications.
  - Never logs keystrokes, reads password/PIN fields, or uses gesture taps.
  - Never initiates USSD calls autonomously.

## 4. 45-Second Demo Video Script (Unlisted YouTube Link)
1. **0–10s:** Open Handsfree → show onboarding **Accessibility access** disclosure → tap **Agree & enable** → toggle **Handsfree — automation** ON.
2. **10–20s:** Return to Home → tap **Airtime Bal** (Tier 1 silent check, shows balance) → tap **Flexi Data**.
3. **20–35s:** Review Pre-Flight sheet (amount, speed) → tap **Dial** → watch `*700#` step automatically to receipt (stops before any PIN field).
4. **35–45s:** Open **History** showing the saved receipt → open **Settings** showing `ON` toggle and offline privacy summary.

## 5. Signed Release Bundle
Generate an upload keystore locally (never commit it):
```bash
keytool -genkeypair -v -keystore handsfree-upload.jks -keyalg RSA -keysize 2048 -validity 10000 -alias handsfree
```
Build the Play Store bundle:
```bash
./gradlew :app:bundleRelease
```
Upload `app/build/outputs/bundle/release/app-release.aab` to Play Console **Internal Testing** first with 12+ testers before requesting Production access.
