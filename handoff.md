# Handoff — Phone Doctor Plus replica

## What this is
A native Android (Kotlin + Jetpack Compose) clone of the original **Phone Doctor Plus 2.0.58** checkup app,
built by reverse-engineering the original APK (decrypted DEX via Frida, analysed with jadx). It reproduces
the hardware test suite and (as far as practical) the original UI/UX.

Out of scope for this workstream: the OTP login server and the live resale-price feature (both exist in the
repo but are separate concerns; the checkup replica does not depend on them beyond a demo login).

## Repository layout
```
PhoneDoctor/
  app/src/main/java/com/phonedoctor/plus/
    MainActivity.kt                 onboarding / login / tab shell
    core/Theme.kt                   light cool-grey/slate/green palette
    data/Checks.kt                  35 check definitions + groups
    data/CheckupStore.kt            persisted results (SharedPreferences pd_checkups.xml)
    ui/checkup/CheckupScreen.kt     list, run-all sequence, report entry, 10s touch timer glue
    ui/test/TestHostActivity.kt     single test host: immersive scope, key handling, result overlay
    ui/test/Tests.kt                all in-process test implementations
    ui/test/CameraTestActivity.kt   Camera1 preview + capture + photo confirm + flash on/off compare
    ui/test/MapTestActivity.kt      fullscreen osmdroid map, pin, Signal/Speed/Altitude, ✕/✓
    ui/test/FlashTestActivity.kt    legacy flash activity (unused; camera activity handles flash)
  app/src/main/assets/              cashify_slugs.json (price), cpu_bench.jpg (CPU benchmark)
  app/src/main/res/drawable-nodpi/  ~499 drawables extracted from the original APK
server/                             OTP + user DB (Node 24, node:sqlite) — not part of checkup work
issues_checklist.csv                two-column issue/verification checklist for the owner
```

## Build / run
```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-21.0.13.21-hotspot"
& "C:\Users\jeetg\.gradle\wrapper\dists\gradle-9.4.1-bin\56ikwqv17gxd4lrtrdwx0msdb\gradle-9.4.1\bin\gradle.bat" `
  -p "D:\doctor phone\PhoneDoctor" :app:assembleDebug --console=plain --no-daemon
```
Output: `PhoneDoctor\app\build\outputs\apk\debug\app-debug.apk`
Test APK copied to `D:\doctor phone\PhoneDoctor-test.apk` (+ Desktop).

Emulator notes: AVD `WellnessPixel` (Pixel 7, x86_64, API 36) works only with `-gpu host`.
ADB hangs the shell tool — always use `C:\Users\jeetg\AppData\Local\Temp\opencode\adb-run.ps1 -ArgsLine "..." -TimeoutMs N`.

## Test behaviour (current)
- **Auto-run**: Checkup → "Run all tests". Sequential; failures never stop the run. A required
  interaction that times out is Failed; pressing Back before expiry is Not tested/Skipped. Timeouts per
  type: Volume/NFC 12 s, Wi-Fi 25 s, Touch 10 s, Display confirmation 15 s, Multitouch 25 s,
  Camera/Flash 35 s, GPS 45 s, CPU/Memory/Storage 90 s, Audio 35 s, others 30 s.
- **Result display**: PASS/FAIL overlay is shown on the page (green/red, 2 s auto-run, 2.6 s single test),
  then the next test / report opens.
- **Immersive** only for: Touch, Display, Multitouch, Dead zone, Dead pixel, Camera, Flash, GPS/Location,
  Accelerometer, Gyroscope. All other tests keep system bars and insets.
- **Volume**: detected via `dispatchKeyEvent` + `onKeyDown` + AudioManager/Settings volume-stream observer.
- **Home**: `onUserLeaveHint`. **Power**: screen off/on receiver.
- **Touch screen**: 10 s countdown (small bottom-corner), interpolated swipe clearing; at 10 s all tiles
  cleared = pass, remaining tiles = fail; Back first = Not tested.
- **Display**: shows all five colors, then asks the user to confirm; Yes passes, No or 15 s expiry fails.
- **Multitouch**: 2 points, then 4; pass requires 4 simultaneous pointers. After 25 s without this, fails
  and records the maximum simultaneous count detected.
- **Audio** (speaker/receiver/earphone/mic): 4 rows — 300 / 2000 / 8000 / 12000 Hz with live ✓/✗;
  pass when ≥3 detected (matching the original, where 12 kHz often fails).
- **Vibrator**: flat hard-surface instruction, pattern + microphone RMS check, ✓/✗.
- **Camera**: Camera1 preview → autofocus → capture → photo shown with NO / "Yes, looks good".
- **Flash**: one shot with flash, one without, focus-aware (autofocus + settle), centre-crop brightness.
- **Connector**: requires plug AND unplug of USB/charger (`ACTION_POWER_*` + USB attach/detach,
  receiver registered `RECEIVER_EXPORTED`; initial sticky charge state counts as plugged).
- **GPS**: both single and all-run launch the same fullscreen map test after location permission is
  resolved. It subscribes to GPS/network updates (not only cached locations), shows fix accuracy, centers
  on the latest fix, and enables confirmation only after a fix. Rejection, Back or 45 s without a fix is
  **Not tested/Skipped**.
- **Accelerometer**: fullscreen ball game, 4 large targets, tilt-controlled ball, 20 % hit radius,
  four targets randomized per play; calibrated against the initial sensor baseline, reports live X/Y
  values, and only passes after the sensor range changes and all four targets are reached. Larger ball
  and targets improve visibility.
- **Gyroscope**: rotating-phone graphic, requires 720° accumulated rotation.
- **Compass / proximity / light**: dial graphic; light requires a real >15 lux change.
- **Bluetooth**: 8 s discovery scan; passes only with found or paired devices.
- **Fingerprint**: any finger that reaches the sensor counts as a pass (`onAuthenticationFailed`).
- **Call function**: SIM-ready + network-in-service check (no longer a duplicate of Cellular).
- **CPU/Memory/Storage**: original algorithms (JPEG 48×, arraycopy MB/s, 20 MB RW) with 3-run storage average.
- **Checkup summary card**: run-all and certificate actions are separate full-width buttons to prevent
  certificate text wrapping vertically on narrow phones.

## Pricing formula (current, on-device)
1. Server `GET /api/price` returns catalogue **currentPrice** only (admin-managed).
2. Device applies sequential deductions on remaining value, in order:
   1) Opened box 20% (always)
   2) Age 0.6%/month after 6 months (cap 30%) — from the physical age answer
   3) Failed checkup tests 3% each (cap 30%)
   4) Physical "No" answers 2.5% each (cap 25%)
   5) IMEI model mismatch 5%
3. Skipped/not-tested tests and unanswered physical items cause no deduction. No floor; final rounded to ₹10.

## Admin portal (server)
- `/admin` — server-rendered. Bootstrap superadmin from `ADMIN_BOOTSTRAP_EMAIL`/`ADMIN_BOOTSTRAP_PASSWORD`
  (only when the admins table is empty).
- Roles: superadmin / manager / viewer. Sessions are expiring in-memory random-token cookies
  (HttpOnly, Secure in production), per-session CSRF, token-version revocation, scrypt password
  hashes and login rate limits. Restarting the server signs out all admins.
- Users: search, manual create, edit phone/email, block/unblock (kills tokens), force logout
  (`token_version`), delete — all audited.
- Mobiles: add/edit current price/delete, atomic CSV import (with optional full replace) and
  formula-safe CSV export — audited.
- Admins: create (role), disable, password reset (last superadmin protected) — audited.
- The old 2k/5k base cut was removed; `mobiles` stores the current price only, and the opened-box 20%
  lives in the device formula.

## Email OTP + catalogue pricing
- Login: mobile + email; 6-digit OTP sent to email (Resend/SendGrid via env; dev OTP in dev mode).
  `users` stores phone + email; `otps` keyed by email with cooldown, rate limits, attempt lockout,
  disposable-email blocking and 5-minute expiry.
- Server catalogue: `server/src/mobiles-seed.json` (131 models) seeds SQLite `mobiles` with the
  current price only. A variant is unique by brand + model + storage + RAM; blank RAM is a legacy
  wildcard until populated. Endpoints: `GET /api/models?q=`, `GET /api/price?model=&storage=&ram=`
  (current price only), `POST /api/imei/lookup`. Production defaults to `OTP_DEV_MODE=false`.
- Sell screen detects model, RAM and storage from the phone; users do not select the variant.
  Detected capacities are rounded to commercial SKUs by `VariantDetector`.
- Final price is computed on-device (`data/PriceCalculator.kt`): sequential deductions on remaining
  value — age (0.6%/month after 6 months, cap 30%), failed checkup tests (3% each, cap 30%),
  physical "No" answers (2.5% each, cap 25%), IMEI mismatch (5%). No floor. Skipped tests ignored.
- Physical screen asks single-choice phone age: 3 months, 6 months, 1 year, 2 years, 4 years.

## IMEI lookup (test configuration)
- Physical screen: IMEI is entered manually and validated locally with the 15-digit Luhn checksum. The
  user-facing lookup/report only says whether the provider model matches the detected phone (Yes/No/
  Unable to verify); it does not display TAC, provider model details or IMEI digits.
- The local root/server `.env` is ignored by Git. Provider credentials are read only by the Node
  server and are not compiled into the current debug or release APKs.
- Provider: IMEICheck free model/brand endpoint (`alpha.imeicheck.com`). The server compares the
  provider's normalized model with Android's detected model/manufacturer and returns only match,
  mismatch or unknown. Tests use a loopback mock and never consume provider credits.
- Lookup identifies TAC/model only. It does not verify ownership, blacklist status or authenticity.

## Known gaps / verification
- Automated baseline (2026-12-15): 124 server checks, 15 Android JVM tests, Android lint,
  debug/release builds, emulator pricing/variant smoke, and Docker Compose/Caddy startup.
  The adversarial suite is `PhoneDoctor/server/test/security-tests.js`; the saved audit is
  `SECURITY_REPORT.md`.
- Real-device/LAN/admin testing is driven by `PhoneDoctor/TESTING.md`. It requires real OTP
  email, a backed-up database and a captured server log.
- Sell now auto-detects model, RAM and storage. Catalogue variants are unique by brand +
  model + storage + RAM; blank seed RAM is a legacy wildcard until populated.
- Latest visual pass: cool light-grey background, white surfaces, slate-blue secondary text/actions and
  restrained green success actions. Home hero is light instead of navy; Checkup score/actions are
  vertically arranged so the certificate label cannot wrap; login/onboarding and price offer surfaces
  use the same light palette.
- Accelerometer game now randomizes four separated target positions each play, calibrates against the
  initial sensor baseline, displays live tilt X/Y, and requires both sensor range movement and all four
  target reaches before passing. Target and ball sizes are enlarged for visibility.
- Emulator lacks a real back camera/flash/audio loopback/BT devices; camera, flash, audio,
  vibrator, BT, connector and other hardware must be confirmed on physical phones.
- Last emulator run: touch swipes/taps did not register (suspected emulator input quirk after immersive
  changes) — tracked as item 35 in `issues_checklist.csv`.
- Not yet visually 1:1 with the original: General/Professional tabs, 5-icon Testing bar, circular play
  button + % ring + Finish pill, report "EXAMINED" grid.
- `issues_checklist.csv` (repo root) is the owner's verification sheet: put `1` if correct, `0` if still
  broken, anything else = not verified.

## Useful references
- Original APK: `D:\doctor phone\Phone+Doctor+Plus_2.0.58_APKPure.apk`
- Decompiled sources: `D:\doctor phone\OriginalDecompiled`
- Screen recordings analysed: `D:\doctor phone\videos\video1.mp4`, `video2.mp4`
- Reference frame sheets: `%TEMP%\opencode\frames\`
- GitHub: https://github.com/Jeet1309/Doctor-Phone.git
