# Phone Doctor real-device and admin testing suite

This is the working test plan for real usage with the laptop as the server and a physical
phone as the client. It covers the Android app, the server, the admin site, and the
interaction between them.

**Use the QA APK:** `D:\doctor phone\PhoneDoctor-test.apk` (also on Desktop).
It is signed with the local debug certificate so it installs for testing, but it is
non-debuggable, has demo login and development OTP display disabled, and permits HTTP
for the laptop-LAN test only. Do not distribute it publicly. Build it with
`:app:assembleQa` if it needs refreshing.

It is not a substitute for the automated suites. It is the record of what a human tester
does, what they observe, and what the server-side reviewer checks afterward.

## Roles and rules

- **Tester:** operates the phone and admin site, records what is visible.
- **Server reviewer:** watches the captured server log, checks database/audit state when
  needed, correlates failures, and proposes or implements fixes.
- **Evidence first:** do not describe an issue as a confirmed bug without a reproduction,
  log line, screenshot, or database observation.
- **No secrets in notes:** never paste a full IMEI, OTP, bearer token, password, API key,
  or `.env` value into chat, screenshots, or this checklist. Use the last four IMEI digits,
  masked email, and test-only accounts.
- **Real providers only where intended:** real OTP email and real IMEI lookup can be used
  in this test, but only for the tester's own device and account. Count IMEI lookups.
- **Back up before destructive admin tests:** export the catalogue CSV and copy the SQLite
  database before deleting users, replacing the catalogue, or resetting admins.
- **One variable at a time:** note the phone, app build, server commit, and catalogue row
  before changing any of them.

## Environments

| Item | Local laptop test | Later Oracle test |
|---|---|---|
| Server | Node on laptop, port 8080 | Docker Compose + Caddy HTTPS |
| Phone connection | Same Wi-Fi, `http://<laptop-IPv4>:8080` | `https://<domain>` |
| App build | QA APK over HTTP | Signed release over HTTPS |
| Email | Real provider, `OTP_DEV_MODE=false` | Real provider |
| Database | Local persistent test database | `auth_data` volume |
| Admin site | `http://<laptop-IPv4>:8080/admin` | `https://<domain>/admin` |

The QA APK is required for the laptop HTTP test. Release builds block cleartext HTTP.

**OTP prerequisite:** the laptop currently has `OTP_DEV_MODE=false`, but no Resend or
SendGrid API key or sender address is configured. Until one provider is configured in the
ignored `.env`, OTP requests correctly return 503 and no real OTP can be delivered. Do not
switch the QA APK back to the debug build to bypass this; configure a provider or pause
real OTP testing.

## Immediate test scope

The first live-phone phase is **real OTP login and mobile price lookup only**. Do not run
admin role, user deletion, catalogue replacement, or admin-reset tests during this phase.
Those admin cases remain in this document for a later dedicated session.

Before testing a phone's price, check that its detected marketing model, RAM and storage
match a catalogue row. The 131 seed rows currently have blank RAM, which is treated as a
legacy wildcard. If the model or storage is absent, mark pricing `BLOCKED: catalogue row
missing`; do not test admin UI now. We can add the exact variant as controlled setup after
you provide the phone details, then resume price testing.

## Required pre-test intake

Answer these before each session. The server reviewer should confirm them before testing
starts.

```text
Session ID:
Date/time:
Tester:
Primary phone brand/model (marketing name):
Phone Build.MODEL / device / product:
Android version and API:
RAM:
Total storage:
SIM present? Carrier:
Network/Wi-Fi:
Battery level and charging state:
Physical condition (screen, body, cameras, buttons, ports, water damage):
Known hardware limitations (no NFC, no flash, no SD, etc.):
IMEI available on the phone/box? (Never send the full IMEI.)
App build/version installed:
Server URL configured in app:
Server Git commit:
Server database path:
Database backup location:
Real OTP email account (test account):
Email provider configured (Resend/SendGrid) and `OTP_DEV_MODE` state:
IMEI lookup credits approved for this session?
Admin account/role:
Expected catalogue brand/model/storage/RAM:
Catalogue row exists before test? (Yes/No/Unknown):
Phones expected to be tested in this session:
Focus areas:
Known defects to reproduce:
Anything the tester does not want touched (real accounts/data)?
```

If the expected catalogue variant is unknown, create a synthetic catalogue row for the
phone before the session and record its ID. Do not guess RAM or storage in the seed data.

## Server setup and log capture

Use a dedicated terminal. Keep the window open for the whole session.

```powershell
cd "D:\doctor phone\PhoneDoctor\server"
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
New-Item -ItemType Directory -Force .\logs | Out-Null
# Keep first-phase test accounts/catalogue separate from any existing local data.
New-Item -ItemType Directory -Force .\data\real-device-test | Out-Null
$env:DATA_DIR = (Resolve-Path .\data\real-device-test).Path
# The ignored repository-root .env must contain OTP_DEV_MODE=false and a configured
# RESEND_API_KEY or SENDGRID_API_KEY plus MAIL_FROM before real OTP can work.
# Confirm the intended .env is loaded. Do not print its contents.
node src/server.js 2>&1 | Tee-Object -FilePath ".\logs\real-device-$stamp.log"
```

Before testing:

- Confirm the server is using the intended database, not an old server already listening
  on port 8080.
- Confirm `OTP_DEV_MODE=false` for a real OTP test.
- Confirm an email provider is configured. Do not echo the key.
- Confirm `TRUST_PROXY=false` when the phone connects directly to Node over the LAN.
- Allow inbound TCP 8080 on the Windows private-network firewall.
- Run `ipconfig` and record the laptop IPv4 address.
- Open `http://<laptop-IPv4>:8080/health` from the phone browser.
- Back up `app.db`, `app.db-wal`, and `app.db-shm` if the server is stopped, or use
  SQLite `.backup` while running.

During testing, send the server reviewer short markers:

```text
START TC-AUTH-01
OBSERVED: OTP screen appeared
END TC-AUTH-01
```

At each marker the reviewer reads the captured log delta and records anything suspicious.

The current server does not emit a full access log. It logs startup/configuration,
provider errors, IMEI failures, and unexpected server errors. Admin mutations are also
recorded in the `admin_audit` table. Correlate those sources with the tester's timestamps.

## Testing sequence

Run in this order so destructive admin cases come after the app baseline.

1. **Session preparation** — intake, backup, start server with logging, confirm phone
   reaches `/health`.
2. **Admin baseline** — log in, confirm catalogue row and test user, note audit entries.
3. **Fresh app authentication** — clear app data, real OTP, no demo login.
4. **App shell and permissions** — onboarding, dashboard, rotation, backgrounding.
5. **Hardware checkup** — each test individually, then Run all.
6. **Physical assessment and IMEI**.
7. **Pricing** — detected model/RAM/storage, exact catalogue variant, deductions.
8. **Report and sharing**.
9. **Admin functional tests** — users, catalogue, CSV, admins, audit.
10. **Admin security/session tests**.
11. **Cross-system tests** — admin changes affect the app immediately.
12. **Log review and defect triage**.
13. **Repeat the core set on each additional phone**.
14. **Final regression and documentation update**.

## Result and severity format

Every case gets one result:

- **PASS** — expected behavior observed.
- **FAIL** — reproducible wrong behavior.
- **BLOCKED** — environment or prerequisite prevents testing.
- **SKIP** — test intentionally omitted; record why.

Severity:

- **Critical:** account takeover, secret exposure, data loss, server crash, or pricing
  that can be trivially manipulated.
- **High:** core flow unusable, wrong price/account state, privilege bypass, destructive
  admin error.
- **Medium:** wrong display, recoverable error, inconsistent state, or a major usability
  problem.
- **Low:** cosmetic issue or minor wording/layout problem.

## App test matrix

### A. Environment and launch

| ID | Action | Expected | Record |
|---|---|---|---|
| ENV-01 | Phone browser opens `http://<laptop-ip>:8080/health` | JSON `ok:true`, `devMode:false` for real OTP | Status, timestamp |
| ENV-02 | Enter a wrong server URL in the app | Readable error, no crash | Exact error |
| ENV-03 | Turn off Wi-Fi/server during a request | Readable network error, retry works | Error and recovery |
| ENV-04 | Lock/unlock and rotate the phone on each main screen | State survives, no crash | Screen, result |
| ENV-05 | Background the app during a timed hardware test | Timer pauses or test is interrupted safely; no false failure deduction | Test name, result |

### B. Authentication

Use a fresh test account and real OTP email. No demo login.

| ID | Action | Expected | Record |
|---|---|---|---|
| AUTH-01 | Clear app data, enter phone + email, request OTP | OTP arrives by email; no OTP appears in app | Delivery time |
| AUTH-02 | Enter wrong six-digit code | Rejected, attempts remain | Message |
| AUTH-03 | Request resend immediately | 30-second cooldown | Countdown |
| AUTH-04 | Enter five wrong codes, then correct code | Locked out; request new OTP | Status/message |
| AUTH-05 | Log in successfully | Home opens; token is stored securely | Screenshot |
| AUTH-06 | Kill and reopen the app | Still signed in | Result |
| AUTH-07 | Sign out | Login screen; no protected data remains | Result |
| AUTH-08 | Reuse an old/blocked/force-logged-out token | App returns to authentication or shows a clear unauthorized error | Server response |
| AUTH-09 | Same email with a different phone; same phone with a different email | Conflict message, no silent rebind | Message |
| AUTH-10 | Airplane mode during OTP request/verify | Error, no crash, retry after reconnect | Error |

### C. Dashboard and permissions

| ID | Action | Expected | Record |
|---|---|---|---|
| UI-01 | Compare model, Android version, battery, RAM, storage, CPU, camera/sensor counts with Settings | Values are plausible and labeled | Table of values |
| UI-02 | Deny each runtime permission when first requested | Clear explanation/skip; no crash | Permission and result |
| UI-03 | Grant permission, then retry | Test proceeds | Result |
| UI-04 | Scroll each screen fully | No clipped controls or overlapping text | Screenshot |
| UI-05 | Open every bottom tab | Correct screen, no blank state | Result |

### D. Hardware checkup

Run each test individually first. For every row record **PASS/FAIL/SKIP**, actual detail,
and whether the emulator/phone supports the hardware.

| ID | Test | What to do | Expected | Record |
|---|---|---|---|---|
| HW-00 | Multitouch | Press 2, then all requested circles | Touches register; threshold completes | Max fingers |
| HW-01 | Touch screen | Drag over every tile | All cleared; Back = not tested | Tiles missed |
| HW-02 | Display | Cycle every colour | Judge defects honestly; answer Yes/No | Colour defects |
| HW-03 | Earphones and mic | Plug earphones, listen to each tone, speak | Each frequency and microphone check works | Freq results |
| HW-04 | Speaker and mic | Unplug, play tones, speak | Speaker and mic respond | Result |
| HW-05 | Call function | SIM ready/network service | Pass only when registered; honest failure otherwise | SIM/operator |
| HW-06 | Headphone jack | Insert and remove jack | Both states detected | Result |
| HW-07 | Accelerometer | Tilt through axes | Progress and movement respond | Result |
| HW-08 | Gyroscope | Rotate the phone | Progress responds | Result |
| HW-09 | Proximity | Cover/uncover top sensor | State changes | Result |
| HW-10 | Compass | Rotate a full circle | Direction changes | Result |
| HW-11 | Storage | Run benchmark | Write/read completes with a result | Value |
| HW-12 | Memory | Run benchmark | Result appears | Value |
| HW-13 | Specification | Open | Detected model/RAM/storage/Android shown | Values |
| HW-14 | CPU | Run benchmark | Completes with a score | Score |
| HW-15 | Front camera | Open, preview, capture, confirm | Preview and confirmation work | Result |
| HW-16 | Back camera | Open, preview, capture, confirm | Preview and confirmation work | Result |
| HW-17 | Vibrator | Trigger | Phone vibrates | Duration |
| HW-18 | Flash | Compare flash on/off photos | Visible difference; user confirms | Result |
| HW-19 | GPS | Outdoors/near window, live map | Fix and accuracy shown; confirmation only after fix | Accuracy |
| HW-20 | Cellular network | With mobile data, Wi-Fi off | Cellular transport detected or honest failure | Carrier/IP |
| HW-22 | Wi-Fi | Connect to the test network | SSID/network state shown | SSID |
| HW-24 | Bluetooth | Enable Bluetooth, grant scan/connect | Scan or paired-device result; no permission crash | Found/paired |
| HW-27 | Home button | Press Home/gesture | Detected where Android allows | Result |
| HW-29 | Volume control | Press both volume keys | Both detected | Result |
| HW-30 | Sleep/wake | Press power | Detected where Android allows | Result |
| HW-31 | Receiver | Hold to ear and listen | Audio output audible | Result |
| HW-36 | Front microphone | Speak | Level responds | Peak |
| HW-37 | Rear microphone | Speak | Level responds | Peak |
| HW-38 | Connector | Plug and unplug USB/charger | Both attach and detach detected | Result |
| HW-45 | Light sensor | Cover/uncover | Lux changes | Values |
| HW-48 | Root status | Run | Correct stock/root result | Status |
| HW-49 | NFC | Enable NFC/tap if available | Enabled state shown; N/A if absent | Result |
| HW-52 | Fingerprint | Enroll/touch biometric prompt | Success and failure both handled | Result |
| HW-71 | S Pen | On non-Samsung | Not available/skip; no failure deduction | Result |
| HW-72 | Knox | Samsung/non-Samsung | Supported/unknown/N/A is honest | Result |

Cross-cutting checkup cases:

| ID | Action | Expected | Record |
|---|---|---|---|
| HW-X1 | Press Back before a test timer expires | Not tested/Skipped, not a failure | Test and result |
| HW-X2 | Let a required-action test time out | Failed with explicit timeout detail | Test |
| HW-X3 | Press Home during a test | No false failure; resume safely | Result after return |
| HW-X4 | Rotate during each test family | No crash or duplicate result | Family |
| HW-X5 | Run all tests | Sequential, no stuck host, no duplicate advances | Sequence |
| HW-X6 | Skip a test during Run all | Later tests continue; skipped adds no deduction | Sequence |
| HW-X7 | Fail a test during Run all | Later tests continue | Sequence |
| HW-X8 | Retest after a previous result | Previous result is cleared/replaced correctly | Stored result |

### E. Physical assessment and IMEI

| ID | Action | Expected | Record |
|---|---|---|---|
| PHY-01 | Enter 14 digits | Remaining-digit hint; Continue disabled | Result |
| PHY-02 | Enter an invalid 15-digit IMEI | Checksum error; Continue disabled | Result |
| PHY-03 | Enter a checksum-valid IMEI | Valid; lookup available | Masked last four only |
| PHY-04 | Look up model match | Yes/No/Unable to verify, without provider details | Result |
| PHY-05 | Change IMEI while a lookup is pending | Old response is ignored; no stale result saved | Observation |
| PHY-06 | Start a lookup then press Back/Skip | Previously saved assessment is not partially overwritten | Stored state |
| PHY-07 | Answer every physical question | Continue requires all answers | Missing answers |
| PHY-08 | Leave age unanswered | Continue disabled | Result |
| PHY-09 | Answer No on several conditions | Correct count reaches pricing | Count |
| PHY-10 | Complete and reopen report | Answers and age survive | Values |
| PHY-11 | Deny/lose network during lookup | Graceful error; no crash | Error |

Never record the full IMEI. Record “valid/invalid” and the last four digits if absolutely
needed for correlation.

### F. Pricing

| ID | Action | Expected | Record |
|---|---|---|---|
| PRICE-01 | Open Sell | Model, RAM, storage are detected; no editable variant fields | Displayed values |
| PRICE-02 | Detected variant exists in admin | Exact catalogue current price returned | Model/RAM/storage/price |
| PRICE-03 | Detected variant missing | Clear “not found” message, no arbitrary SKU | Message |
| PRICE-04 | Two rows share model/storage but differ in RAM | Exact detected RAM wins | Selected row |
| PRICE-05 | Same model has 64/128/256 GB | Detected storage selects the right row | Selected row |
| PRICE-06 | Change price in admin, retry in app | New price appears after refresh/retry | Before/after |
| PRICE-07 | Opened box | Exactly 20% of catalogue price deducted first | Amount |
| PRICE-08 | Age 6/7/56 months | No deduction at 6; 0.6% at 7; 30% cap at 56+ | Amounts |
| PRICE-09 | 9/10 failed checkup tests | 27%, then 30% cap | Amounts |
| PRICE-10 | 9/10 physical No answers | 22.5%, then 25% cap | Amounts |
| PRICE-11 | IMEI match true/false/unknown | Only false deducts 5% | Amounts |
| PRICE-12 | All deductions together | Sequential on remaining value, no floor | Full deduction list |
| PRICE-13 | Final value ends in 5 | Rounds to nearest ₹10 | Before/after |
| PRICE-14 | Skipped/untested checks | No failed-test deduction | Count |
| PRICE-15 | Server offline | Error, no stale quote for different inputs | Error |

Record the displayed catalogue price, each deduction, pre-rounding remainder, and offer.

### G. Report

| ID | Action | Expected | Record |
|---|---|---|---|
| REP-01 | Open report after a mixed pass/fail run | Score and counts match stored results | Values |
| REP-02 | Check each test row | Status matches the checkup result | Mismatches |
| REP-03 | Check physical section | Age, condition answers, model-match shown correctly | Values |
| REP-04 | Share | Share sheet opens with the complete report | Target app |
| REP-05 | Regenerate after changing results | Report reflects current state | Before/after |

## Admin test matrix

Use the laptop browser first and the phone browser afterward. Use synthetic users and
catalogue rows unless the tester explicitly asks to modify real data.

### H. Login and sessions

| ID | Action | Expected | Record |
|---|---|---|---|
| ADM-01 | Open `/admin` signed out | Redirect to login | URL |
| ADM-02 | Wrong email/password | Generic 401; no account disclosure | Message |
| ADM-03 | Correct bootstrap credentials | Dashboard; HttpOnly cookie | Cookie flags, masked |
| ADM-04 | Restart server, reuse cookie | Session invalidated (in-memory session design) | Status |
| ADM-05 | Logout with CSRF | Session gone; login page | Result |
| ADM-06 | Logout without CSRF | 403; session remains | Status |
| ADM-07 | Malformed cookie `pd_admin=%` | Treated as signed out, no 500 | Status |
| ADM-08 | Wait for configured session expiry in staging | Session rejected | Time |

### I. Roles and privilege boundaries

Create one manager and one viewer test account.

| ID | Action | Expected | Record |
|---|---|---|---|
| ROLE-01 | Viewer opens users/mobiles/audit | Read-only pages allowed | Status |
| ROLE-02 | Viewer submits every mutation form | 403 for user/catalogue/admin mutations | IDs |
| ROLE-03 | Manager creates/edits users and catalogue | Allowed | Result |
| ROLE-04 | Manager opens `/admin/admins` or creates an admin | 403 | Status |
| ROLE-05 | Superadmin creates/disables/resets another admin | Allowed with audit |
| ROLE-06 | Last enabled superadmin tries to disable itself | Prevented | Message |
| ROLE-07 | Signed-out user posts a mutation | Redirect to login; no state change | DB check |

### J. User administration

Use a synthetic phone/email.

| ID | Action | Expected | Record |
|---|---|---|---|
| USER-01 | Create user manually | Row appears with canonical phone/email | ID |
| USER-02 | Edit phone/email | Row updates; app identity changes accordingly | Before/after |
| USER-03 | Duplicate phone or email | Rejected, no duplicate | Message |
| USER-04 | Block user | Existing app token rejected | App status |
| USER-05 | Unblock and complete fresh OTP login | New token works | App status |
| USER-06 | Force logout | Existing token rejected; fresh login works | App status |
| USER-07 | Delete synthetic user | Row removed; no orphan admin effects | ID |
| USER-08 | Search by phone/email | Correct filtered result | Query |

### K. Catalogue and CSV

| ID | Action | Expected | Record |
|---|---|---|---|
| CAT-01 | Add model with storage and RAM | Appears with both variant fields | Row ID |
| CAT-02 | Add same model/storage with different RAM | Two distinct variants | Row IDs |
| CAT-03 | Add exact duplicate variant | Updates existing row, no duplicate | Count |
| CAT-04 | Update current price | App sees new exact price | Before/after |
| CAT-05 | Delete variant | App no longer prices it | App response |
| CAT-06 | Export CSV | Header includes RAM; quoted/multiline values survive |
| CAT-07 | Re-import export with Replace | Catalogue row count and values unchanged | Before/after counts |
| CAT-08 | Import invalid year/price/field count | Atomic rejection; catalogue unchanged | Count |
| CAT-09 | Import formula-looking text | Export neutralizes spreadsheet formula |
| CAT-10 | Import five-column legacy CSV | Accepted with blank RAM |
| CAT-11 | Import six-column RAM CSV | Accepted and priced exactly |
| CAT-12 | Very large CSV | Controlled rejection, no server crash | Status |
| CAT-13 | Cancel/back during admin form | No partial change |

Back up the catalogue before CAT-07 and any Replace test.

### L. Admin management, audit, and UI

| ID | Action | Expected | Record |
|---|---|---|---|
| ADM-10 | Create manager/viewer | Login works with assigned role |
| ADM-11 | Disable admin, reuse old session | Old session revoked |
| ADM-12 | Re-enable admin | New login required; old session not resurrected |
| ADM-13 | Reset password | Temporary password shown once; old session revoked |
| ADM-14 | Open audit log | Every test mutation appears with actor/time/target |
| ADM-15 | Put HTML/script text in a catalogue field | Rendered escaped, never executed |
| ADM-16 | Submit a mutation without CSRF | 403, no change |
| ADM-17 | Phone browser layout | Tables/forms usable, no horizontal clipping that prevents action |
| ADM-18 | Refresh/back/duplicate submission | No unintended duplicate mutation |

## Cross-system cases

| ID | Action | Expected | Record |
|---|---|---|---|
| CROSS-01 | Admin changes a price; app requests it | App gets the changed price |
| CROSS-02 | Admin blocks the logged-in user; app retries | App is unauthorized and must log in again |
| CROSS-03 | Admin force-logs-out; user requests new OTP | New token works |
| CROSS-04 | Admin creates RAM variant; phone detects that RAM | Exact variant selected |
| CROSS-05 | Admin deletes the variant; app requests | Clear not-found response |
| CROSS-06 | Two admins edit the same variant concurrently | One consistent row; audit shows both operations |

## Multi-phone regression plan

No dedicated test fleet is required. Use available phones from different manufacturers
and Android versions. For each phone, run a **core** set unless it is the primary phone.

| Phone tier | Required cases |
|---|---|
| Primary phone | Full matrix |
| Second phone | ENV, AUTH, UI, available hardware, PHY, PRICE, REPORT |
| Third phone | ENV, AUTH, UI, available hardware, PRICE |
| Any older Android | AUTH, permissions, dashboard, available sensors, storage/RAM detection |

For each phone, create a new session ID. Do not reuse catalogue rows with guessed RAM or
storage; create an exact variant if necessary.

## Server-log review checklist

After the session, search the captured log for:

- `[error]` and HTTP 500s.
- Unhandled exceptions, `ECONNRESET`, or process exits.
- `[imei] provider lookup failed`.
- `[email] provider error`.
- Unexpected `429` during normal paced use.
- `401` immediately after a successful login.
- `403` for a normal user.
- `409` conflicts after the tester used a fresh account.
- SQLite `SQLITE_`, constraint, or disk errors.
- Admin bootstrap messages after the first boot.
- OTP/dev-mode messages. In a real test, there must be no OTP in the log.

Also compare the `admin_audit` table with the admin actions performed. Record the log path
and the relevant timestamps in the session report.

## Defect triage

For every failure:

1. Record the case ID, timestamp, app screen, and last action.
2. Reproduce once with the same phone/variant.
3. If possible, reproduce with a second phone or the emulator.
4. Decide whether it is app-side, server-side, catalogue data, network, or unclear.
5. Note it as:
   - confirmed app defect,
   - confirmed server defect,
   - data/configuration issue,
   - environment-only issue,
   - not reproducible.
6. For a confirmed defect, add the smallest useful automated regression test.
7. Retest the original case after the fix.

Stop the session immediately for server crash, data loss, suspected secret exposure, or
obvious account/authorization bypass.

## Session record template

```text
# Test session [ID] - [date]

## Intake
[Copy the completed pre-test intake]

## Environment
Server log:
Database/backup:
App build:
Phone(s):

## Results
| ID | PASS/FAIL/BLOCK/SKIP | Expected | Observed | Evidence |
|----|---------------------|----------|----------|----------|
|    |                     |          |          |          |

## Server log observations
- Path:
- Relevant timestamps:
- Errors:
- Correlation:

## Admin audit observations
-

## Issues found
| Issue | Side | Severity | Reproduced? | Evidence | Fix/retest |
|-------|------|----------|-------------|----------|------------|
|       |      |          |             |          |            |

## Tester notes
-

## Follow-up
-
```

## Exit criteria

A phone/session is done when:

- All required cases have a result.
- Every FAIL has an issue entry and evidence.
- Every server-side error has been correlated or dismissed with a reason.
- No unresolved Critical/High issue remains in the tested flow.
- The tester has explicitly verified the final app/admin state.
- The server log and completed session record are retained.

## Current known limitations

- RAM values are not fabricated in the 131-row seed catalogue. Blank RAM is a legacy
  wildcard until an admin adds the exact variant.
- Hardware marketing-name aliases are limited; a phone whose `Build.MODEL` is only a
  hardware code may not resolve to a catalogue marketing name.
- Admin sessions and rate limits are process-local. Restarting the server signs out admins
  and resets limits.
- The admin password-reset flow shows a temporary password, but there is no self-service
  password-change screen yet.
- The release APK defaults to a private HTTP server URL and therefore requires
  configuration; release cleartext traffic is disabled.
- Some hardware checks cannot be exercised on every phone or an emulator. Record them as
  unsupported/skipped rather than failed.
