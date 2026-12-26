# Project Handsfree — Production App Research, USSD Codebase Teardown & Design Blueprint

> **Date:** December 25, 2026 · **Mode:** Plan & Design (no app code modified) · **Target Market:** Ghana first (MTN `620-01`, Telecel `620-02`, AT `620-03`)
>
> **Scope verified live via GitHub API, source-code inspection, and web research:**
> - **30 popular production app repositories** (**1,131★ to 124,086★**, every single one verified >1,000★)
> - **18+ USSD automation repositories** inspected down to their `AccessibilityService`, `AndroidManifest.xml`, XML configs, and domain logic
> - **Play Store market apps & Google Play 2025–2026 Accessibility Policy** (`answer/10964491`)
> - **Full loophole audit** of the current `Chrono-QuasarDev/handsfree` codebase (post-PR #17 & PR #18)

---

## Executive Summary: What Separates a Toy From a Real App

After working through 30 top open-source apps and 18 USSD repos, one pattern hits you in the face:

**Most USSD apps fail because they are written like hackathon demos** — a single giant `AccessibilityService` with `ClipboardManager` hacks, hardcoded menu numbers, missing `packageNames` locks, `Log.d(event.text)` leaks, zero unit tests, zero design system, and fragile delays. Meanwhile, the **30 beloved apps (1K–124K★)** share an unmistakable engineering DNA:

1. **A boring, compiler-enforced core** — pure Kotlin domain/engine modules, strict Gradle version catalogs (`libs.versions.toml`), custom static rules (`detekt`, `ktlint`, `spotless`), and explicit state machines instead of ad-hoc flags.
2. **A dedicated, cohesive Design System** — semantic color/type/shape tokens (`BitwardenTheme`, `NowInAndroid` `:core:designsystem` + `:app-nia-catalog`, `Seal`'s high-contrast + harmonized Material 3 roles) rather than raw `Text()`/`Button()` scattered across a 400-line `MainActivity`.
3. **Obsessive trust & offline engineering** — `allowBackup="false"`, `FLAG_SECURE`/incognito input wrappers, minimal permissions (even zero `INTERNET` where possible), SQLCipher + Keystore encrypted storage, and `debug` vs `release` / `playstore` vs `standalone` flavor separation.
4. **Honest, recoverable UX** — offline-first persistence, graceful `Pending → Confirmed` state transitions, zero silent failures, home-screen Glance widgets, and fast first-tap workflows.

The good news: **Handsfree's core (`:core:model`, `:core:parse`, `:core:engine`, `CaptureToFlowGenerator`, `FsmFlowEngine`) already beats almost every public USSD repo on GitHub.** Now the job is elevating everything *around* that working engine to Signal / Bitwarden / NowInAndroid / Seal craftsmanship.

---

## Part 1: Deep Study of 30 Popular Production GitHub Apps (1,000+ Stars)

Every star count, fork count, license, push date, module tree, and dependency marker below was fetched directly from GitHub on **Dec 25, 2026**.

### 1.1 Master Comparison Matrix (30 Verified 1K+★ Apps)

| # | Repository | Stars | Forks | Stack | License | Active | Modules | Notable Production Patterns |
|---|---|---:|---:|---|---|---|---|---|
| 1 | [`immich-app/immich`](https://github.com/immich-app/immich) | **124,086★** | 8,091 | TS / Flutter | AGPL-3.0 | Dec 2026 | Multi-pkg | Monorepo discipline, offline-first sync UX, fast media browsing |
| 2 | [`localsend/localsend`](https://github.com/localsend/localsend) | **106,277★** | 6,258 | Flutter + Rust | Apache-2.0 | Dec 2026 | Multi-pkg | Zero-account, local-only trust UX, instant 1-tap everyday utility |
| 3 | [`android/architecture-samples`](https://github.com/android/architecture-samples) | **45,933★** | 11,822 | Kotlin / Compose | Apache-2.0 | Dec 2026 | 2 | Clean UDF (`UiState` + `StateFlow` + `ViewModel`), `shared-test` fakes |
| 4 | [`JunkFood02/Seal`](https://github.com/JunkFood02/Seal) | **31,979★** | 1,681 | Kotlin / Compose M3 | GPL-3.0 | Dec 2026 | 2 | Gorgeous M3 design system, `:color` module, high-contrast mode, tonal harmonization |
| 5 | [`signalapp/Signal-Android`](https://github.com/signalapp/Signal-Android) | **29,852★** | 7,004 | Kotlin | AGPL-3.0 | Dec 2026 | 25+ | **SQLCipher**, `:core:util-jvm`, `:core:database`, `:core:ui`, `biometric`, `baseline-profile` |
| 6 | [`mihonapp/mihon`](https://github.com/mihonapp/mihon) | **26,517★** | 2,050 | Kotlin / Compose M3 | Apache-2.0 | Dec 2026 | 18 | Clean `:domain` / `:data` / `:core:navigation`, **SQLDelight**, **Glance**, `i18n`, `baseline-profile` |
| 7 | [`android/compose-samples`](https://github.com/android/compose-samples) | **23,616★** | 5,505 | Kotlin / Compose | Apache-2.0 | Dec 2026 | Samples | Canonical Compose patterns (`JetNews`, `Reply`, `Jetcaster`, `Jetchat`) |
| 8 | [`ImranR98/Obtainium`](https://github.com/ImranR98/Obtainium) | **23,072★** | 789 | Flutter | GPL-3.0 | Dec 2026 | App | Power-user utility UX, direct APK update trust model, `dynamic_color` |
| 9 | [`android/nowinandroid`](https://github.com/android/nowinandroid) | **22,240★** | 4,757 | Kotlin / Compose M3 | Apache-2.0 | Dec 2026 | 25+ | Gold-standard **`:core:designsystem` + `:app-nia-catalog`**, Hilt, Room, **Roborazzi**, offline-first |
| 10 | [`MetrolistGroup/Metrolist`](https://github.com/MetrolistGroup/Metrolist) | **16,675★** | 1,758 | Kotlin / Compose M3 | GPL-3.0 | Dec 2026 | 5 | Clean KMP-ready `:shared`, Koin, Room, DataStore, WorkManager, Robolectric |
| 11 | [`thunderbird/thunderbird-android`](https://github.com/thunderbird/thunderbird-android) | **14,458★** | 2,962 | Kotlin / Compose M3 | Apache-2.0 | Dec 2026 | 25+ | White-label **multi-app composition** (`app-k9mail`, `app-thunderbird`, `app-common`), Koin, Detekt, Glance |
| 12 | [`beemdevelopment/Aegis`](https://github.com/beemdevelopment/Aegis) | **13,929★** | 655 | Java | GPL-3.0 | Nov 2026 | 1 | Encrypted local vault, biometric unlock, zero-cloud, exemplary `SECURITY.md` & backup export UX |
| 13 | [`breezy-weather/breezy-weather`](https://github.com/breezy-weather/breezy-weather) | **12,551★** | 475 | Kotlin / Compose M3 | LGPL-3.0 | Dec 2026 | 6 | Refined M3 visual craft, crisp `:domain`/`:data` split, SQLDelight, Spotless, ktlint |
| 14 | [`ankidroid/Anki-Android`](https://github.com/ankidroid/Anki-Android) | **12,542★** | 3,129 | Kotlin / Compose M3 | GPL-3.0 | Dec 2026 | 14 | Custom **`:lint-rules`**, **Roborazzi**, Turbine, `baselineprofile`, incremental XML→Compose migration |
| 15 | [`bitwarden/android`](https://github.com/bitwarden/android) | **9,844★** | 1,155 | Kotlin / Compose M3 | GPL-3.0 | Dec 2026 | 12 | Best-in-class **`BitwardenTheme`**, **`:detekt-rules`**, **`IncognitoInput`**, `:ui`/`:data`/`:core`, biometric |
| 16 | [`AntennaPod/AntennaPod`](https://github.com/AntennaPod/AntennaPod) | **8,491★** | 1,948 | Java / Kotlin | GPL-3.0 | Dec 2026 | 25+ | Battle-tested offline-first modularization (`:model`, `:event`, `:system`, `:net:*`) |
| 17 | [`Kunzisoft/KeePassDX`](https://github.com/Kunzisoft/KeePassDX) | **7,984★** | 474 | Kotlin | GPL-3.0 | Dec 2026 | 6 | Dedicated **`:crypto`** & **`:database`** modules, BouncyCastle, zero-trust local vault |
| 18 | [`NeoApplications/Neo-Store`](https://github.com/NeoApplications/Neo-Store) | **5,919★** | 202 | Kotlin / Compose M3 | GPL-3.0 | Dec 2026 | Multi | Polished M3 catalog/store UI, Koin, Room, WorkManager, biometric lock |
| 19 | [`tasks/tasks`](https://github.com/tasks/tasks) | **5,907★** | 702 | Kotlin / Compose M3 | GPL-3.0 | Dec 2026 | 9 | Offline-first, Room, WorkManager, `:googleplay` flavor separation, `baselineprofile` |
| 20 | [`deckerst/aves`](https://github.com/deckerst/aves) | **5,706★** | 285 | Flutter | BSD-3-Clause | Dec 2026 | App | Dense information design, snappy local filtering, `dynamic_color` |
| 21 | [`OuterTune/OuterTune`](https://github.com/OuterTune/OuterTune) | **5,496★** | 378 | Kotlin / Compose | GPL-3.0 | Oct 2026 | Multi | Modern M3 expressive surfaces, smooth transitions, local + sync hybrid |
| 22 | [`streetcomplete/StreetComplete`](https://github.com/streetcomplete/StreetComplete) | **5,211★** | 485 | Kotlin / Compose | GPL-3.0 | Dec 2026 | 3 | **Gold-standard field-utility UX** — huge thumb targets, offline queues, zero-jargon prompts |
| 23 | [`home-assistant/android`](https://github.com/home-assistant/android) | **4,144★** | 1,222 | Kotlin / Compose M3 | Apache-2.0 | Dec 2026 | 10 | **Glance widgets**, Quick Settings tiles, **Maestro** E2E UI tests, custom `:lint`, `.r8` hygiene |
| 24 | [`Ivy-Apps/ivy-wallet`](https://github.com/Ivy-Apps/ivy-wallet) | **3,191★** | 1,065 | Kotlin / Compose M3 | GPL-3.0 | *Archived Oct 2026* | 45 | Fintech/ledger M3 UI benchmark, **Paparazzi**, `ci-actions:compose-stability` *(warning: over-modularized!)* |
| 25 | [`FoedusProgramme/Gramophone`](https://github.com/FoedusProgramme/Gramophone) | **2,459★** | 179 | Kotlin | GPL-3.0 | Dec 2026 | 7 | Lightweight, zero-bloat startup, `baselineprofile`, crisp typography & spacing |
| 26 | [`CatimaLoyalty/Android`](https://github.com/CatimaLoyalty/Android) | **1,783★** | 281 | Java / Compose | GPL-3.0 | Dec 2026 | 3 | **Closest "everyday pocket utility" analog** — instant launch, 1-tap cards, `.design/` assets, zero clutter |
| 27 | [`FossifyOrg/Messages`](https://github.com/FossifyOrg/Messages) | **1,712★** | 257 | Kotlin / Compose | GPL-3.0 | Dec 2026 | 1 | Clean single-module restraint, Detekt, Room, privacy-first phone utility |
| 28 | [`kiwix/kiwix-android`](https://github.com/kiwix/kiwix-android) | **1,617★** | 600 | Kotlin | GPL-3.0 | Dec 2026 | 8 | Formal **`DESIGN.md`**, **`playstoremodule` vs `standalonemodule` flavor split!** |
| 29 | [`FossifyOrg/Phone`](https://github.com/FossifyOrg/Phone) | **1,455★** | 267 | Kotlin / Compose | GPL-3.0 | Dec 2026 | 1 | Telecom/dialer edge cases, SIM handling, minimal deps |
| 30 | [`ProtonMail/android-mail`](https://github.com/ProtonMail/android-mail) | **1,131★** | 85 | Kotlin / Compose M3 | GPL-3.0 | Dec 2026 | 161 | `compose-stability.conf`, Paparazzi, Detekt, strict crypto/domain isolation *(warning: extreme modularization overhead)* |

*(Note: `GrapheneOS/AppStore` was checked and excluded from the 30 because it has 659★.)*

---

### 1.2 Actual Code & Design System Findings (Directly Inspected)

#### A. Design Systems — How the Best Apps Actually Theme Compose
1. **`bitwarden/android` (`BitwardenTheme.kt`)** — *The single best pattern for Handsfree to copy:*
   - Wraps Material 3 instead of scattering `MaterialTheme.colorScheme` directly: exposes **`BitwardenTheme.colorScheme`**, **`BitwardenTheme.typography`**, **`BitwardenTheme.shapes`** via `CompositionLocalProvider` backed by `LocalBitwardenColorScheme`.
   - Why this crushes raw Material 3: semantic domain tokens (e.g., `status.verified`, `status.pending`, `status.pinHandoff`, `carrier.mtn`, `carrier.telecel`, `carrier.at`, `text.primary`, `background.secondary`) stay **100% consistent** in light, dark, and high-contrast sunlight modes!
   - Also wraps text inputs in **`IncognitoInput`** — preventing keyboards from learning/suggesting sensitive numbers, merchant IDs, or references! **Direct steal for Handsfree.**
2. **`JunkFood02/Seal` (`SealTheme.kt`)**:
   - Dedicated `:color` module with `isHighContrastModeEnabled` support, `applyOpacity(enabled: Boolean)` helper (`0.62f` disabled opacity), and **tonal color harmonization** (`MaterialColors.harmonize`) so carrier brand chips (MTN yellow, Telecel red, AT blue) look cohesive instead of garish!
3. **`android/nowinandroid` (`:core:designsystem` + `:app-nia-catalog`)**:
   - Keeps every reusable button, card, badge, top bar, dialog, and empty state in `:core:designsystem` — completely decoupled from business logic — with a tiny catalog preview app so design polish never slows down feature work.
4. **`kiwix/kiwix-android` (`DESIGN.md`)**:
   - Explicit written color naming, strict day/night parity, and separated **view style** vs **type scale** (never hardcoding inline font sizes or colors inside screens).
5. **`Ivy-Apps/ivy-wallet` & `ProtonMail/android-mail`**:
   - Both proved **over-modularization is a trap for small teams**: 45 modules (Ivy, now archived!) and 161 modules (Proton) require full platform teams just to maintain Gradle build logic. **Sweet spot for Handsfree: 6–8 focused modules** (matching `breezy-weather`, `KeePassDX`, `Metrolist`, `tasks/tasks`).

#### B. Architecture, Security & Quality Patterns Worth Stealing
| Pattern | Seen In | Why It Matters for Handsfree |
|---|---|---|
| **Play vs Standalone flavor split** | `kiwix/kiwix-android` (`playstoremodule` / `standalonemodule`), `tasks/tasks` (`:googleplay`) | Lets us ship a **100% Play-Store-compliant build** AND a **zero-restriction Agent Pro / debug build** (with `UssdCaptureService` ONLY in `debug`!) from one codebase |
| **Pure `:crypto` / encrypted DB module** | `Signal-Android` (SQLCipher), `KeePassDX` (`:crypto`, `:database`), `Aegis` | Local MoMo/USSD ledger, recent contacts, and saved receipts stay AES-256 encrypted with an Android Keystore key — safe even if a phone is stolen |
| **Custom `:detekt-rules` / `:lint-rules`** | `bitwarden/android`, `Anki-Android`, `home-assistant/android` | Enforce non-negotiable safety rules at **compile/CI time**: zero `import android` in `core/`, zero `Log.*` of dialog/input text, zero `.isPassword` text reads, zero unguarded `ACTION_CALL` |
| **Glance widgets + Quick Settings tiles** | `home-assistant/android`, `mihon`, `thunderbird-android` | **The #1 queue-killer feature:** 1-tap *"Check Balance"*, *"Telecel Flexi"*, or *"Cash In"* straight from the Android home screen or pull-down shade! |
| **Offline-first `Room` + `DataStore` + `WorkManager`** | `tasks/tasks`, `NowInAndroid`, `Metrolist`, `Neo-Store` | Persistent history, saved favorites, pacing speed, SIM choice, and background Ed25519-signed flow pack sync when Wi-Fi/data happens to be on |
| **Zero-jargon field-utility UX** | `StreetComplete`, `CatimaLoyalty`, `localsend` | Massive thumb-friendly touch targets (≥56 dp), 1-tap actions above the fold, instant visual feedback, works in bright Accra/Kumasi sunlight with zero clutter |
| **Snapshot / E2E UI verification** | `NowInAndroid` (Roborazzi), `Anki-Android` (Roborazzi), `home-assistant` (Maestro) | Prevents broken layouts on compact/budget Android screens (Tecno Spark, Infinix Hot, Samsung A17) |
| **Baseline Profiles + R8 (`minifyEnabled = true`)** | `mihon`, `thunderbird`, `Anki-Android`, `Gramophone` | Instant cold launch (<500 ms) even on 3 GB RAM budget phones common in Ghana |
| **Single-module DI simplicity (`AppContainer` or Koin)** | `mihon` (Metro), `thunderbird` (Koin), `StreetComplete` (Koin), `Seal` (Koin) | Zero Hilt/Dagger kapt/ksp build-time bloat for a small team; clean testable constructor injection |

#### C. Anti-Patterns Observed Even in Popular Repos (Avoid!)
- **Over-modularization** (`ProtonMail` 161 modules, `Ivy-Wallet` 45 modules) → crushes solo/small-team velocity and contributed to heavy maintenance burden.
- **Mixing legacy XML + Compose indefinitely** (`Anki-Android`, `AntennaPod`) → Handsfree is already 100% Compose — stay 100% Compose!
- **Hiding core navigation in deep hamburger drawers** → everyday payment/USSD tasks belong in a clean bottom bar (`Home`, `Flows`, `History`, `Settings`) or 1-tap favorites grid.
- **Skipping `compose-stability` / heavy `remember` recomposition** → causes jank on entry-level Transsion/Samsung A-series chips.

---

## Part 2: Brutal Source-Code Teardown of 18 USSD Automation Repositories

Every single repo below was actually fetched and inspected on **Dec 25, 2026**.

### 2.1 Complete USSD Repository Audit Matrix

| Repository | Stars | Active | Method | Verdict & Actual Code Findings |
|---|---:|---|---|---|
| [`Flowpayup/Payments-Without-Internet`](https://github.com/Flowpayup/Payments-Without-Internet) | **196★** | Nov 2026 | Dialer handoff + overlay + SMS | **Best engineering in the USSD space.** Has Room schemas (`3.json`), `DatabaseKeyManagerRecoveryTest`, 12+ device tests! **Bad:** requests **10+ dangerous permissions** (`INTERNET`, `READ_CONTACTS`, `CAMERA`, `SYSTEM_ALERT_WINDOW`, `RECEIVE_SMS`, `ANSWER_PHONE_CALLS`, `READ_PHONE_STATE`, `CALL_PHONE`, `MODIFY_AUDIO_SETTINGS`, `POST_NOTIFICATIONS`) + `allowBackup="true"`. |
| [`romellfudi/VoIpUSSD`](https://github.com/romellfudi/VoIpUSSD) | **196★** | Dec 2025 | `AccessibilityService` (Java) | **Most copied — and the source of most bugs on GitHub.** `USSDService.java` uses **`ClipboardManager`** to inject text into USSD dialogs (overwriting user's clipboard & leaking phone numbers/amounts!), legacy MVP Java architecture, zero `refresh()`, zero `isPassword` checks. |
| [`alaasalman/ussdinterceptor`](https://github.com/alaasalman/ussdinterceptor) | **170★** | Dec 2023 | Hidden internal API | **Dead museum piece.** `CDUSSDService.java` doesn't even use `AccessibilityService` — it binds to `com.android.internal.telephony.IExtendedNetworkService` (dead since Android 5/6!) and uses `Intent.ACTION_INSERT`/`ACTION_DELETE` global broadcasts. Never touch. |
| [`UseHover/Stax`](https://github.com/UseHover/Stax) | **104★** | Feb 2024 | Hover SDK (`AccessibilityService`) | **Best UX benchmark + business cautionary tale.** 743 files, clean `SimScreen.kt` + `ListSimsUseCase.kt` + permission dialogs. **Bad:** outdated **Material 2**, depends on closed Hover SDK, required Google Sign-In/cloud, **zero full-time staff since May 1, 2023** despite 250K+ users because B2D USSD SDK + free consumer app had no sustainable revenue. |
| [`EddieKamau/ussd_advanced`](https://github.com/EddieKamau/ussd_advanced) | **21★** | May 2024 | Flutter + `USSDServiceKT.java` | **Copy-paste fork of `VoIpUSSD`** (literally keeps Romell's 2020 copyright header!). Same **`ClipboardManager` leak**, sets `notificationTimeout="0"`, only listens to `typeWindowStateChanged` (misses Samsung `typeWindowContentChanged` updates!). |
| [`arcslash/react-native-ussd`](https://github.com/arcslash/react-native-ussd) | **16★** | May 2026 | RN + Kotlin | SIM info + dialing only. No multi-step automation. No license. |
| [`theGBguy/USSDNavigator`](https://github.com/theGBguy/USSDNavigator) | **15★** | Sep 2026 | `AccessibilityService` (Kotlin) | **Security anti-pattern.** `UssdService.kt` literally logs **`event.text`** straight to Logcat (leaks balances, phone numbers, and potentially PINs!) and uses `sendBroadcast`! |
| [`davidamunga/pesamirror`](https://github.com/davidamunga/pesamirror) | **10★** | Feb 2026 | `AccessibilityService` + SMS trigger | **Play Store ban magnet.** `accessibility_service_config.xml` **omits `android:packageNames`** (reads every app on the phone!). `SmsTriggerReceiver.kt` autonomously triggers USSD from incoming SMS — violates Google Play's Oct 2025/Jan 2026 policy explicitly banning autonomous Accessibility triggers! |
| [`Manuel2u/react-native-ussd-advanced`](https://github.com/Manuel2u/react-native-ussd-advanced) | **5★** | Mar 2026 | RN + `VoIpUSSD` fork | Another wrapper around the 2020 `VoIpUSSD` `USSDService.java` engine with RN bridge complexity. |
| [`autoussd/autoussd-aar`](https://github.com/autoussd/autoussd-aar) | **4★** | Jun 2023 | Closed AAR SDK | Stale, closed-source, vendor lock-in. Skip. |
| [`charann-n/MC-Pay`](https://github.com/charann-n/MC-Pay) | **3★** | **Dec 22, 2026** | Dialer/IVR + overlay (Kotlin) | **Hidden gem!** 182 files, clean pure-domain unit-tested **`UssdOutcomeResolver.kt`** (`YesPaid`, `NoFailedOrCancelled`, `NotSure`, `NotYet`, `Dismissed`, `ResolveLaterYes/No`) — never lies `"Paid!"` when a network drops! |
| [`f4w4z/wazpay`](https://github.com/f4w4z/wazpay) | **2★** | Jul 2026 | `AccessibilityService` (Kotlin) | **Catastrophic security flaw.** `ussd_service_config.xml` includes **`com.android.systemui,com.android.settings`** in `android:packageNames` — allowing read access to the lock screen, notifications, and settings! |
| [`GingerBreadSketchy/bingwacompanion`](https://github.com/GingerBreadSketchy/bingwacompanion) | **2★** | May 2026 | `AccessibilityService` + SMS | `accessibility_service_config.xml` **omits `android:packageNames`** completely (reads every app!). Nice `canPerformGestures="false"` touch though. |
| [`luffyIO/OfflineUPI`](https://github.com/luffyIO/OfflineUPI) | **0★** | Dec 19, 2026 | USSD + SMS | **Scope-creep warning:** bundles `CryptoWallet.kt` + `CryptoPriceService.kt` inside an offline USSD payment app! Confuses users and kills trust. |
| [`nchanjifaithful/UssdLab`](https://github.com/nchanjifaithful/UssdLab) | **0★** | Nov 2026 | `AccessibilityService` (Java) | **Dangerous idea (`PinVault.java`):** stores the user's banking PIN in Keystore-encrypted SharedPreferences and auto-types it! Even encrypted, storing/typing a user's MoMo/bank PIN creates massive fraud liability, zero user trust, and guaranteed Play removal. *(Good idea buried inside: `RecordPage.java` — confirming capture→flow is the right UX direction!)* |
| [`saqibsiddiq/qurbpay`](https://github.com/saqibsiddiq/qurbpay) | **0★** | Dec 8, 2026 | Pure domain + simulation | **Steal the architecture:** `payment-core` pure JVM module + **`src/debug/` simulation harness** (keeps dev/test tooling completely out of `release` APKs!). |
| [`sirBobz/autoreach-Bingwa`](https://github.com/sirBobz/autoreach-Bingwa) | **0★** | Jul 2026 | PHP/Laravel inside APK! | **Laughable stack choice:** 628 files bundling PHP + Laravel + Livewire inside an Android phone just to run USSD! *(One tiny gem to steal: `AdvancedUssdFlowParser.kt` intentionally preserves empty tokens in `*100**1#` as "confirm/blank step".)* |
| [`An0nym0us92/cellpay`](https://github.com/An0nym0us92/cellpay) | **0★** | Dec 20, 2026 | Flutter + optional read-only a11y | **Trust gold standard:** literally **zero `INTERNET` permission**, **`allowBackup="false"`**, and uses the **system contact picker** so it doesn't even ask for `READ_CONTACTS`! |
| [`michaelkage/DadPay`](https://github.com/michaelkage/DadPay) | **0★** | Dec 23, 2026 | Pre-chained `ACTION_CALL` | **Steal `SimRouter.kt`:** clean `android.telecom.extra.PHONE_ACCOUNT_HANDLE` dual-SIM routing with sealed `DialResult` (`Started(preferredSimApplied)`, `PermissionRequired`, `NoTelephonyHandler`, `Failed`). |
| [`hardhustlekd-max/mela`](https://github.com/hardhustlekd-max/mela) | **0★** | Oct 2026 | `sendUssdRequest` + Compose | **Steal `UssdEncoder.kt`** (`#` → `%23`, `+` → `%2B`) + clean `AppContainer` + Room + DataStore + Glance preset architecture. |

### 2.2 Shamelessly Steal vs. Fiercely Reject

**Steal right now:**
- **`An0nym0us92/cellpay`:** `allowBackup="false"`, zero-`INTERNET` offline flavor, system contact picker (zero `READ_CONTACTS`!).
- **`michaelkage/DadPay`:** `SimRouter.kt` (`EXTRA_PHONE_ACCOUNT_HANDLE` + sealed `DialResult`).
- **`charann-n/MC-Pay`:** `UssdOutcomeResolver.kt` (`PENDING → CONFIRMED / FAILED / UNKNOWN / DISMISSED` honest outcome state machine!).
- **`Flowpayup/Payments-Without-Internet`:** `DatabaseKeyManager` recovery tests, Room schema migration tests, comprehensive device tests.
- **`hardhustlekd-max/mela`:** `UssdEncoder.kt` + Glance home-screen widgets + `AppContainer` DI simplicity.
- **`saqibsiddiq/qurbpay`:** Moving dev/simulation/capture tools into `src/debug/` so `release` APKs stay tiny and locked down!
- **`GingerBreadSketchy/bingwacompanion`:** Explicit `android:canPerformGestures="false"` in `accessibility_service_config.xml` (proves to Google Play & users you cannot draw gesture taps!).
- **`sirBobz/autoreach-Bingwa`:** Preserving empty `**` tokens in chained USSD dial strings.
- **`UseHover/Stax`:** SIM linking UX + clear permission rationale sheet.

**Fiercely reject:**
- `ClipboardManager` text injection (`VoIpUSSD`, `ussd_advanced`) — overwrites clipboard & leaks secrets.
- `android:packageNames` missing or containing `systemui`/`settings` (`wazpay`, `bingwacompanion`, `pesamirror`).
- `PinVault` / storing or auto-typing banking PINs (`UssdLab`).
- `Log.d(event.text)` or global `sendBroadcast` of USSD text (`USSDNavigator`, `ussdinterceptor`).
- Autonomous SMS-triggered USSD (`pesamirror`) — guaranteed Play ban under Google's Oct 2025 / Jan 2026 policy.
- Bloated 10+ permission manifests or crypto wallets bolted onto a utility (`OfflineUPI`, `Flowpayup`).

---

## Part 3: Play Store Competitors, Why USSD Apps Stall & What Users Actually Need

### 3.1 Real Market Landscape (Dec 2026)

| App | Market | What It Gets Right | Where It Falls Short |
|---|---|---|---|
| **Ganyo Swift** (`com.ganyo.swift`, updated Aug 2026) | Ghana | Sharp **MTN MoMo Agent** focus (`Cash In`), daily/weekly/monthly sales accounting, manual PIN promise, referral loop | **MTN-only**, Agent-only (ignores everyday consumers, Telecel, AT, banks), requires cloud login with Agent Number |
| **Click2Go** (`com.knexis.click2go`, updated Nov 2026) | Ghana & Nigeria | Multi-network offline airtime/data/payments | Outdated UX, brittle chained codes, WhatsApp-line support, weak ledger/analytics, weak trust polish |
| **Dial It: MoMo & USSD** (`com.abctechouse.dialer`, updated Dec 18, 2026) | Rwanda (iOS/Android) | **Best consumer UX & retention model:** turns USSD into taps + turns MoMo SMS into spending picture, fee estimator, split transfers, PDF statements, ready-made gallery | Not in Ghana; iOS cannot automate multi-step dialogs |
| **Hover / Stax** (`UseHover/Stax`) | Pan-Africa | 250K+ users, 100+ bank/MoMo flows | **Wound down full-time team in May 2023** — VC burn + no ARPU from free consumer buttons + B2D SDK developers wouldn't pay enough |

### 3.2 Why Existing USSD Apps Don't Have 10× More Users
1. **Terrifying onboarding / trust cliff:** Users see a scary Android Accessibility warning ("This app can observe your actions and retrieve window content"), plus apps asking for `READ_CONTACTS` + `READ_SMS` + `SYSTEM_ALERT_WINDOW` + `INTERNET` — and immediately uninstall!
2. **Restricted Settings trap on sideloaded APKs (Android 13–17):** Users who install APKs via WhatsApp get blocked by Android's buried *App Info → 3 dots → Allow restricted settings* wall. Staying Play-Store-compliant is a **distribution superpower**.
3. **Brittle breakage when telcos tweak menus:** One promo banner shifts option `3` to `4` → every hardcoded app breaks silently for weeks until an APK update ships.
4. **Lying/confusing outcomes & vanishing receipts:** Closing a dialog after debiting airtime makes users panic (*"Did it buy? Did it fail? Why did I lose GHS 1?"*) — the exact bug we just felt during our own Telecel test!
5. **No reason to come back next week:** A "faster dialer button" is a forgettable utility unless it owns a **daily habit loop** — instant balances, favorites/recent people, spending/sales ledger, fee preview, and 1-tap widgets.
6. **Zero dual-SIM polish:** Ghanaian users overwhelmingly run **MTN + Telecel** (or MTN + AT) on one phone. Dialing Telecel `*700#` on the MTN SIM fails with a cryptic carrier error!

### 3.3 Google Play 2025–2026 Policy Reality (Verified from `answer/10964491`)
Exact quote from Google Play Console Help:
> *"Any use of the Accessibility API that enables an app to **autonomously initiate, plan, and execute actions or decisions** is strictly prohibited. This does not prohibit **deterministic, rule-based automation**, where behavior follows a static, human-defined script (for example, 'If Trigger X occurs, perform Action Y')."*

That wording **is actually good news for Handsfree** — if we stay disciplined:
- **DO NOT** set `isAccessibilityTool="true"` (we are not a disability tool; Play explicitly lists "automation tools" as ineligible).
- **DO** keep every flow **deterministic, human-triggered** (user taps → Pre-Flight Review Sheet → dials → rule-based FSM runs → yields at PIN).
- **DO** add a **dedicated Prominent Disclosure & Affirmative Consent screen** before opening Accessibility Settings (plus a clean video showing consent, decline, and re-prompt flows).
- **DO** set `android:canPerformGestures="false"`, lock `android:packageNames`, and add a clear `android:description` string.
- **DO** use **optional `NotificationListenerService`** instead of `READ_SMS` for MoMo/Telecel/AT receipt reconciliation!

---

## Part 4: Ruthless Audit of `Chrono-QuasarDev/handsfree` Today (17 Concrete Loopholes)

Exact issues found in our own repo right now (post-PR #17 & PR #18):

| # | Severity | Location | Loophole / Bottleneck | Fix |
|---|---|---|---|---|
| 1 | **Critical** | `AndroidManifest.xml:9` | `android:allowBackup="true"` — cloud backup can copy captures/prefs/future ledger | Set `android:allowBackup="false"` + strict `data_extraction_rules.xml` |
| 2 | **Critical** | `AndroidManifest.xml:4` | Unused `INTERNET` permission destroys our verifiable offline trust story | Remove `INTERNET` in the core/offline flavor; only add in an explicit flow-sync flavor later |
| 3 | **Critical** | `AndroidManifest.xml:22-33` | `UssdCaptureService` is `android:exported="true"` in **release** builds too! | Move `UssdCaptureService` + capture UI to `src/debug/` (steal `qurbpay`'s pattern!) |
| 4 | **Critical** | `app/build.gradle.kts:15,22` | `targetSdk = 35` (Play 2026 requires API 36!) & `isMinifyEnabled = false` in release | Bump to `targetSdk = 36`, enable R8 + `proguard-rules.pro` + strip `Log.d` in release |
| 5 | **High** | `UssdDialer.kt:12-27` | No dual-SIM `EXTRA_PHONE_ACCOUNT_HANDLE` routing & no `try/catch` around `startActivity` | Adopt `DadPay`'s `SimRouter` (`DialResult` sealed type + SIM selector!) |
| 6 | **High** | `accessibility_service_config.xml` | Missing `android:description` and `android:canPerformGestures="false"` | Add human-readable description + `canPerformGestures="false"` |
| 7 | **High** | `UssdExecutorService.kt:30-40` | `onUnbind`/`onDestroy` clear `dismissHandler` but leave `activeRunner` alive (stale session if service reconnects) | Stop `FlowCoordinator` (`allowDismiss = false`) on unbind/destroy |
| 8 | **High** | `UssdExecutorService.kt` | `ALLOWED_PACKAGES` (2 pkgs) **doesn't match** `accessibility_service_config.xml` (6 pkgs!) — breaks Tecno/Infinix/Xiaomi | Centralize `OEM_TELEPHONY_PACKAGES` (Samsung + Transsion HiOS/XOS + Xiaomi + Pixel + AOSP) |
| 9 | **High** | `UssdExecutorService.kt` | No independent 90s kill-switch timer — if user leaves dialer mid-flow, service stays armed | Post a hard 90s `Handler` watchdog on `start()` that disarms `activeRunner` unconditionally |
| 10 | **High** | `FsmFlowEngine.kt` | Partial synonym matching (`contains`) caused `"6 MB - 1 day"` to accidentally match `"56 MB - 1 day"`! | Require word/token-boundary match for numbers/sizes in fallback synonym matching |
| 11 | **Medium** | `MainActivity.kt` (400+ lines) | Single-activity monolith, no `ViewModel`, no Navigation, no persistence (rotation/kill wipes receipt & speed setting!) | Split into `:core:designsystem` + `:core:data` + feature screens with `ViewModel` + `collectAsStateWithLifecycle()` |
| 12 | **Medium** | `FlowRunner.kt` vs `FsmFlowRunner.kt` | Two diverging execution runners & two flow schemas (`FlowDefinition` vs `FsmFlow`) | Unify onto `FsmFlowEngine` (keep legacy adapter only for frozen tests if needed) |
| 13 | **Medium** | `FsmFlowRunner.kt` / `FlowCoordinator.kt` | No `UssdOutcomeResolver` (`Pending → Confirmed / Failed / Unknown`) — drops silently if carrier kills dialog post-debit | Port `MC-Pay`'s pure outcome state machine + optional `NotificationListenerService` receipt matcher |
| 14 | **Medium** | `MainActivity.kt` | `Generate FSM flow` exports a `.fsm.json` file but **cannot import/run** generated flows inside the app! | Add local Room/file **Flow Library** so captured flows run immediately without rebuilding the APK |
| 15 | **Medium** | `UssdCaptureService.kt` | If user dials Telecel via system phone app, `entryCode` isn't captured; `userInput` is recorded without prompting to confirm non-PII | Add an in-app *"Record a Flow"* wizard (asks entry code, guides user step-by-step, scrubs phone numbers/amounts into variables automatically!) |
| 16 | **Low** | `app/build.gradle.kts` | No `detekt`/`ktlint`, no `compose-stability.conf`, no Baseline Profile, no screenshot tests | Add Detekt (with custom `no-log-dialog-text` rule), Baseline Profile, and Roborazzi golden screenshots |
| 17 | **Low** | `MainActivity.kt` | No `IncognitoInput` / `FLAG_SECURE` option, no accessibility onboarding/disclosure screen, no Glance widget | Add Bitwarden-style `IncognitoInput` for phone/amount fields, dedicated Disclosure screen, and 1-tap Glance widget |

---

## Part 5: Target Production Architecture for Handsfree

Keep it **pragmatic (7 modules — NOT Proton's 161!)**:

```mermaid
flowchart TD
    APP[":app (Navigation, DI AppContainer, Widgets, Play/Direct flavors)"]
    DS[":core:designsystem (HandsfreeTheme, Tokens, Components, Catalog previews)"]
    DATA[":core:data (Room + SQLCipher, DataStore prefs, FlowLibrary, NotificationReconciler)"]
    MODEL[":core:model (Pure JVM: UssdScreen, OutcomeState, SimProfile, FlowReceipt)"]
    PARSE[":core:parse (Pure JVM: ScreenParser, OptionExtractor, CaptureToFlowGenerator)"]
    ENGINE[":core:engine (Pure JVM: FsmFlowEngine, FsmFlowJson, OutcomeResolver, FeeEstimator)"]
    TELECOM[":core:telecom (SimRouter, UssdEncoder, Tier 1 sendUssdRequest, Tier 2/3 Adapters)"]

    APP --> DS
    APP --> DATA
    APP --> TELECOM
    APP --> ENGINE
    DATA --> MODEL
    DATA --> ENGINE
    TELECOM --> MODEL
    TELECOM --> PARSE
    TELECOM --> ENGINE
    ENGINE --> MODEL
    PARSE --> MODEL
```

### Key Architectural Decisions
1. **3-Tier Hybrid Execution Router (`:core:telecom`):**
   - **Tier 1 (`sendUssdRequest()`):** Instant, silent single-step queries (airtime balance `*124#`, own number `*156#` / `*127#`) — zero dialog popup, zero Accessibility needed!
   - **Tier 2 (`ACTION_CALL` encoded + `SimRouter`):** Fallback whenever Accessibility is off or unsupported (plus easy future iOS companion parity).
   - **Tier 3 (`AccessibilityService` + `FsmFlowEngine`):** Multi-step interactive magic (Telecel `*700#`, MTN `*138#` / `*170#`, AT `*111#`), **human-triggered, paced, hard-stopped at PIN, never auto-dismissing receipts!**
2. **Product Flavors (inspired by `kiwix` + `qurbpay`):**
   - `debug`: includes `UssdCaptureService` + **"Record New Flow" Wizard** + diagnostics overlay.
   - `release` (Play): **no** `UssdCaptureService`, **no** `INTERNET` (or separate `flowSync` flavor), R8 enabled, zero debug logging, prominent disclosure enforced.
3. **Pure-Kotlin Safety & Quality Gates:**
   - `:core:model`, `:core:parse`, `:core:engine` remain **100% Android-free**.
   - Custom Detekt/lint rules block: `Log.*` of dialog text, `ClipboardManager` usage, reading `.text` on `isPassword` nodes, and missing `packageNames` lock.
4. **Encrypted Local-First Storage (`:core:data`):**
   - **Room + SQLCipher** (key in Android Keystore, `DatabaseKeyManager` with tested corruption recovery modeled on `Flowpayup`) storing:
     - **Transaction / Receipt Ledger** (`Pending → Confirmed / Failed / Unknown` with TxID dedup, carrier, amount, fee, timestamp!)
     - **Saved Flow Library** (bundled verified flows + user-recorded local flows + future Ed25519-signed remote packs)
     - **Favorites & Recent Recipients** (picked via system contact picker — zero `READ_CONTACTS` permission!)
   - **DataStore Preferences:** selected step delay (`Fast 0s` / `Normal 1s` / `Slow 2s`), default SIM per carrier, high-contrast/sunlight mode, disclosure consent flag.

---

## Part 6: Handsfree Design System (`:core:designsystem`)

Modeled directly on **`BitwardenTheme`**, **`SealTheme`**, **`StreetComplete`**, and **`CatimaLoyalty`** — calibrated specifically for **bright outdoor Ghana sunlight, budget Android screens (360 dp wide), one-handed queue use, and unmistakable financial trust**.

### 6.1 Brand Personality & Trust Rules
- **Feel:** Calm, crisp, instant, honest — like a Swiss pocket watch built for Accra traffic, **never** a flashy fintech hype app or sketchy "hacker dialer".
- **Visual proof of safety:** Every single flow preview visibly shows a tiny **Shield + "PIN stays yours"** pill on the step graph so users *see* where Handsfree stops and hands control back.
- **No dark patterns, no overlays hiding carrier PIN prompts, no lying `"Paid!"` badges.**

### 6.2 Color Tokens (`HandsfreeColorScheme` — semantic, not raw Material!)
| Token | Light (Sunlight-tuned) | Dark (AMOLED-friendly) | Purpose |
|---|---|---|---|
| `brand.primary` | `#0B6B53` (Deep Emerald) | `#52D6B0` | Trust, offline speed, primary CTAs (high contrast ≥7:1 on white) |
| `brand.onPrimary` | `#FFFFFF` | `#00382B` | Text/icons on primary buttons |
| `surface.canvas` | `#F6F8F7` | `#0E1311` | Clean low-glare backdrop |
| `surface.card` | `#FFFFFF` | `#161E1B` | Elevated rounded cards (16 dp radius, 1 dp hairline border in light mode) |
| `surface.elevated` | `#ECF1EF` | `#1F2A26` | Chips, summary pills, pre-flight fee box |
| `text.primary` | `#0F1A17` | `#E8F0ED` | Headings, amounts, primary labels |
| `text.secondary` | `#4A5D57` | `#9FB1AA` | Subtitles, timestamps, carrier metadata |
| `status.confirmed` | `#137333` / `#E6F4EA` | `#81C995` / `#132B1A` | SMS/Receipt verified completion |
| `status.pending` | `#A55C00` / `#FEF3E0` | `#FFB84D` / `#332200` | Dialed / awaiting confirmation |
| `status.pinHandoff` | `#1A56DB` / `#E8F0FE` | `#8AB4F8` / `#12233E` | Calm blue "Your turn — enter PIN" shield |
| `status.error` | `#B3261E` / `#FCE8E6` | `#F2B8B5` / `#3A1715` | Real failure / invalid input / service OFF |
| `carrier.mtn` | `#D4A000` (harmonized gold) | `#FFD43B` | Subtle MTN `620-01` badge dot/chip (never copying logos!) |
| `carrier.telecel` | `#C92A2A` (harmonized crimson) | `#FF6B6B` | Subtle Telecel `620-02` badge dot/chip |
| `carrier.at` | `#1971C2` (harmonized cobalt) | `#66A8FF` | Subtle AT `620-03` badge dot/chip |

### 6.3 Typography, Spacing & Touch Targets
- **Type Scale:** Clean sans-serif (`Inter` or system `Roboto` to keep APK tiny) with **`fontFeatureSettings = "tnum"` (tabular numerals)** on ALL GHS amounts, balances, fees, and timestamps so numbers align crisply in ledgers!
- **Spacing grid:** 4 dp base (`4 / 8 / 12 / 16 / 24 / 32 dp`), horizontal screen padding `16 dp`.
- **Corner radii:** Cards `16 dp`, primary buttons `14 dp`, input fields `12 dp`, status pills `999 dp`.
- **Touch targets:** Primary action buttons **≥ 56 dp tall**, quick-action tiles **≥ 88 dp tall** (`StreetComplete` rule — usable one-handed while walking or standing in a queue!).
- **High-Contrast Mode toggle** (stolen from `SealTheme`): thickens borders and bumps secondary text contrast for harsh midday glare on cheap LCDs.

### 6.4 Core Information Architecture (4 Tabs, Zero Clutter)

```mermaid
flowchart LR
    T1["Home (Balances + Favorites + Quick Actions)"]
    T2["Flows (All Networks + Record/Import Flow)"]
    T3["History (Encrypted Ledger: Pending -> Confirmed + Export)"]
    T4["Settings (SIM Routing, Speed, Trust/Privacy, Disclosure, OEM Battery Guide)"]
```

- **Home (Queue-Killer):**
  - Top bar: Compact **Trust Status Pill** (`● Ready · Offline` or `⚠ Enable Automation` — 1 tap to fix!).
  - **Unified Balance Strip:** MTN / Telecel / AT balance cards (powered by Tier 1 `sendUssdRequest()` with `Last checked 10m ago`!).
  - **Quick Actions Grid (2×2 / 2×3 big tiles):** *Buy Telecel Data*, *MTN Data Balance*, *Send Money*, *Buy Airtime*, *Cash Out*, *Record Flow*.
  - **Recent / Favorites row:** Tap a favorite person/vendor → opens **Pre-Flight Review Sheet** instantly.
  - **Last Receipt Card** (collapsible): exact confirmation text, local timestamp (`HH:mm:ss`), and honest status badge (`Confirmed` / `Pending`).
- **Pre-Flight Review Bottom Sheet (Mandatory before every dial!):**
  - Shows: Action + Carrier badge + **SIM selector** (e.g. `SIM 2 · Telecel`) + **Amount & Estimated Fee** (post-E-Levy repeal note: *"No E-Levy"*) + **Visual Step Strip** (`Buy Data → Flexi → Amount → Pay → Stop for you`) + **Pacing chip** (`Fast / Normal / Slow`) + huge **`Confirm & Dial`** button!
  - Uses **`IncognitoInput`** on amount/phone/merchant fields (stolen from `BitwardenTheme`).
- **Dedicated Onboarding (3 tiny screens, zero walls of text):**
  1. **Value + Trust Proof:** *"USSD typed for you. Your PIN stays yours. Works 100% offline."*
  2. **SIM Setup** (stolen from `UseHover/Stax`): Auto-detects SIM 1 & SIM 2 (MTN/Telecel/AT) with explicit permission rationale.
  3. **Prominent Accessibility Disclosure** (Play-compliant!): Plain-English standalone consent card explaining exact data read, active-session-only lock, zero PIN reading, explicit *"I agree & enable"* button — plus OEM-specific battery/restricted-settings helper for Samsung, Tecno/Infinix, and Xiaomi!

---

## Part 7: Solving the Scalability Problem ("No More Hand-Typing Flows")

Our live `CaptureToFlowGenerator` already proved this works on real Telecel hardware. Here is the production **Flow Flywheel**:

```mermaid
flowchart LR
    A["1. Record on Phone (Debug/Recorder Wizard)"] --> B["2. Auto-Scrub PII (phones, amounts, names -> typed vars)"]
    B --> C["3. Auto-Generate Valid FSM JSON (CaptureToFlowGenerator)"]
    C --> D["4. Save Directly to Local Flow Library (instant reuse, 0 rebuild!)"]
    D --> E["5. Opt-in 'Report Broken Menu' (scrubbed template only)"]
    E --> F["6. Signed Ed25519 Flow Pack Update (syncs when online, runs offline)"]
```

**Fixing the remaining capture → flow edge cases we spotted today:**
1. **Dynamic bundle menus** (e.g. `0.1` GHS → `6 MB - 1 day` vs `1.0` GHS → `56 MB - 1 day`): introduce **`optionGroup` / wildcard prompt** steps in `FsmAction.SelectOption` — either match by validity token (`"1 day"` vs `"No expiry"`) with **word boundaries**, OR support `userChoiceOnDevice` (pause cleanly, highlight options, learn the user's pick!).
2. **Pre-record wizard** asks *entry code* before dialing so `CaptureDump.entryCode` is always exact (no guessing `*700#` vs `*110#`).
3. **Zero-rebuild Flow Library:** Tapping *"Save to My Flows"* after recording puts the new flow immediately on the **Flows** tab — no APK rebuild, no PC, no JSON editing!
4. **Menu drift self-healing:** When `FsmFlowEngine` hits `PausedForGuide`, show the live step guide AND a tiny *"Save updated screen"* button (in debug/beta) that patches the synonym list locally.

---

## Part 8: Phased Execution Roadmap (Ready to Build!)

| Phase | Goal | Concrete Deliverables | Exit Gate |
|---|---|---|---|
| **Phase 1: Harden & Fix Trust/Loopholes** *(1–2 days)* | Make the existing working app genuinely safe & Play-ready | `allowBackup="false"`, `canPerformGestures="false"`, `android:description`, `targetSdk=36`, R8 release config, `debug`-only `UssdCaptureService`, unified `OEM_TELEPHONY_PACKAGES`, 90s watchdog, word-boundary synonym fix (`6 MB` vs `56 MB`), `onUnbind`/`onDestroy` cleanup, `INTERNET`-free offline flavor | CI green + release APK shrunk + zero extra perms + Play disclosure ready |
| **Phase 2: Design System & App Shell** *(3–4 days)* | Turn prototype `MainActivity` into a real, stunning app | `:core:designsystem` (`HandsfreeTheme`, semantic tokens, sunlight high-contrast, `IncognitoInput`, tabular numerals), 4-tab Navigation (`Home`, `Flows`, `History`, `Settings`), `ViewModel` + `StateFlow`, `SimRouter` dual-SIM targeting, 3-step onboarding + prominent disclosure | Runs smoothly on SM-A175F + looks like Seal/Bitwarden/Dial It |
| **Phase 3: Persistence, Flow Library & Honest Outcomes** *(3–5 days)* | Make it a daily habit & kill manual flow typing permanently | `:core:data` (Room + SQLCipher + Keystore recovery), local Flow Library (save/run/edit/delete generated `.fsm.json`), `UssdOutcomeResolver` (`Pending → Confirmed / Unknown`), Favorites & recent recipients via system contact picker, persistent pacing & SIM prefs | Zero data loss on rotation/kill; record → save → replay new flow with 0 PC/rebuild |
| **Phase 4: Speed, Tier 1 & Ghana Top 10 Flows** *(1 week)* | Deliver the magic that beats every competitor | Tier 1 silent `sendUssdRequest()` balances (`*124#`, `*156#`, `*127#`), Glance home-screen widgets, Fee Estimator (post-E-Levy repeal), opt-in `NotificationListenerService` receipt matching (TxID dedup), record & verify top 10 Ghana flows (MTN + Telecel + AT) | >92% completion rate across Samsung + Tecno/Infinix + Xiaomi |
| **Phase 5: Launch, Agent Pro & Scale** *(Weeks 3–6)* | Ship to Play Store + first real revenue | Baseline Profile, Roborazzi screenshot tests, custom Detekt safety rules, Ed25519-signed remote flow packs (in separate sync flavor), Play Store submission video, **Agent Pro Mode** (Cash In / Out queue + daily float ledger + CSV/PDF export) | Live on Play Store + first 30 beta users (15 everyday + 15 MoMo agents) |

---

## Decisions to Lock Before Phase 1 Coding Starts
1. **Merge PR #18 first** (already green & `CLEAN`), then build Phase 1 on a fresh branch from `main`? *(Recommended.)*
2. **Offline-first flavor:** Drop `INTERNET` completely from the default Play build until Phase 5's Ed25519 signed flow-pack sync? *(Huge trust win — strongly recommended.)*
3. **Database encryption:** Go straight to **Room + SQLCipher** (like Signal & Flowpayup) for the Phase 3 ledger/history? *(Recommended — tiny dependency cost, huge trust story.)*
4. **First audience priority for Phase 4 flows/UI:** Everyday consumer queue-killer first (balances, data, airtime, Send Money), MoMo Agent Pro screen right after — or Agent Pro first?
