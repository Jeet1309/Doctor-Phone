# Phone Doctor

Native Android device checkup + instant resale offer app.

- **App:** Kotlin + Jetpack Compose (`app/`). Hardware tests run on the phone; price and IMEI lookups use the configured server.
- **Server:** Node 24 + SQLite (`server/`). Email-OTP auth/user records, admin web portal
  (`/admin`), mobile catalogue and IMEI model-match lookup live here.

## Build the app

```powershell
$env:JAVA_HOME = "C:\Program Files\Microsoft\jdk-21.0.13.21-hotspot"
$gradle = "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.4.1-bin\56ikwqv17gxd4lrtrdwx0msdb\gradle-9.4.1\bin\gradle.bat"
& $gradle -p . :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

For real OTP/LAN testing, build the non-demo QA APK:

```powershell
& $gradle -p . :app:assembleQa
```

QA APK: `app/build/outputs/apk/qa/app-qa.apk`. It is debug-key signed for installation,
non-debuggable, hides development OTP/demo login, and allows HTTP only so a phone on the
same Wi-Fi can reach the laptop server. Do not distribute it publicly.

Requires: Android SDK platform 37 / build-tools 37, JDK 17+.

## Run the auth server

```powershell
cd server
node src/server.js
```

Defaults to `http://0.0.0.0:8080`, SQLite in persistent Docker volume `auth_data` (or `DATA_DIR` for local runs). For local
development, the server reads `server/.env` and the repository-root `.env` if present.
Dev OTP mode returns the OTP in the response and prints it to the console.

With no email provider configured and `OTP_DEV_MODE=true`, the response includes `devOtp`,
which debug app builds show on the verify screen. Dev mode defaults to off when
`NODE_ENV=production`; keep it off in release and shared environments.

### Email OTP delivery

Set one provider in `server/.env` (see `.env.example`):

| Provider | Env | Notes |
|---|---|---|
| Resend | `RESEND_API_KEY`, `MAIL_FROM` | Simple HTTP API, verify sender domain |
| SendGrid | `SENDGRID_API_KEY`, `MAIL_FROM` | Single sender verification/domain auth |

With no provider configured, set `OTP_DEV_MODE=true` for local development; the OTP is
returned in the API response. For production set `OTP_DEV_MODE=false`.

### APIs

- `GET /health`
- `POST /api/auth/request-otp` and `POST /api/auth/verify-otp` — login uses mobile + email; OTP is sent to email. Phone and email are stored only in `users` after successful OTP verification (pending OTPs in `otps` are temporary). Unique phone/email constraints prevent duplicate accounts; conflicting phone/email pairs return HTTP 409. Tokens last 90 days. Blocked accounts (admin) are rejected and `token_version` lets an admin force-logout all devices.
- `GET /api/models?q=...` — search the seeded mobile catalogue.
- `GET /api/price?model=...&storage=...&ram=...` — returns the catalogue current price for the
  exact model variant. Variants are unique by brand, model, storage and RAM; a blank RAM entry is
  treated as legacy/unspecified until an admin fills it. All pricing
  deductions happen on the device: opened-box 20% first, then age (0.6%/month after 6 months, cap 30%),
  failed checkup tests (3% each, cap 30%), physical "No" answers (2.5% each, cap 25%) and IMEI mismatch
  (5%), applied sequentially with no floor. Skipped/not-tested checks never reduce the offer.
- `POST /api/imei/lookup` — validates IMEI checksum and proxies the model lookup using
  the server-only `IMEICHECK_API_KEY`; it does not store or log the full IMEI.

Model, price and IMEI endpoints require a valid login token in production (`OTP_DEV_MODE=false`).
Local dev mode permits the demo session. Neither upstream provider key belongs in the APK.
Final price is calculated on the device from the server catalogue price: deductions are sequential
(opened-box 20%, age, failed tests, physical issues, IMEI mismatch) with no minimum floor;
skipped/not-tested tests never reduce the offer. Edit `app/.../data/PriceCalculator.kt` to refine the
formula; it ships with the app and changes only via an app update.

### Admin portal

`https://<DOMAIN>/admin` (server-rendered; no framework). For laptop-only
testing, use `http://<laptop-LAN-IP>:8080/admin` from the laptop or a phone on the same Wi-Fi.

- First superadmin is bootstrapped from `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD`
  when the `admins` table is empty. Change its password after first login and remove the env values.
- Roles: **superadmin** (everything, admin management), **manager** (users + catalogue),
  **viewer** (read-only).
- Features: dashboard, user list/search, manual account creation, edit phone/email,
  block/unblock (kills tokens), force logout, delete; mobile catalogue variants by storage and
  RAM with add/edit price/delete, atomic CSV import (optionally replacing the catalogue) and
  formula-safe CSV export;
  admin creation, disable/reset; full audit log of every mutation.
- Sessions: expiring in-memory random tokens in HttpOnly cookies with per-session CSRF and
  token-version revocation. Password reset/disable kills existing sessions; a server restart
  signs out all admins. Login is rate-limited; the last enabled superadmin cannot be disabled.
  Production cookies are `Secure`; the included Caddy/Compose configuration manages trusted
  proxy headers.

### Deploy (Oracle Cloud Always Free)

Oracle Cloud is suitable for a low-volume launch: the current Always Free A1 allowance is
up to **2 OCPUs / 12 GB RAM total** and **200 GB total block volume** in the tenancy's home
region, plus **10 TB/month outbound transfer**. Availability depends on regional capacity;
idle instances can be reclaimed if Oracle's idle thresholds are met. Keep SQLite on the
mounted persistent `auth_data` volume and back it up regularly (Object Storage has a small
Always Free allowance).

Before deployment, create a DNS A record pointing your API hostname at the VM public IP and
allow SSH/HTTP/HTTPS in the OCI network rules. Then:

```bash
git clone <repo> && cd Doctor-Phone/PhoneDoctor/server
cp .env.example .env
# Set DOMAIN, JWT_SECRET, ADMIN_BOOTSTRAP_EMAIL/PASSWORD, IMEICHECK_API_KEY,
# OTP_DEV_MODE=false, and RESEND_API_KEY/MAIL_FROM.
docker compose up -d --build
```

Caddy automatically provisions HTTPS for `DOMAIN`. OCI ingress needs ports 80 and 443;
the auth container itself is only bound to loopback port 8080 on the host. Configure the
Android app's server URL with `https://<DOMAIN>`; release builds block cleartext HTTP.

Configure the Android app's URL from Login → gear icon → server URL.

## App flow

1. Phone number → OTP (server) → JWT stored AES-GCM encrypted via Android Keystore.
2. Dashboard: device specs, battery, storage, RAM, sensor count.
3. Checkup: ~38 hardware/sensor/wireless tests, results stored locally.
4. Sell: automatically detects model, RAM and storage → server catalogue current price minus
   local sequential deductions for age/checkup failures/physical issues/IMEI mismatch (no floor).
5. Report: certificate with pass/fail and share.

## Tests

Current automated baseline: **124 server checks**, **15 Android JVM tests**, Android
`lintDebug`, debug/release builds, and a Docker Compose/Caddy smoke test.

```powershell
# Server integration + isolated adversarial/security suite (fresh temp databases;
# loopback IMEI mock; no real email or IMEI provider calls)
cd server
npm test

# Android pricing, variant detection and API-contract unit tests
cd ..
& $gradle :app:testDebugUnitTest
```

For real-phone, LAN-server and admin-site testing, use the session-driven
[TESTING.md](TESTING.md) suite. It includes the pre-test intake, hardware matrix,
admin matrix, server-log review and result templates. The saved security audit is at
`..\SECURITY_REPORT.md`.

## Notes

- IMEI and email provider keys are server-side environment variables and are not compiled into the APK.
- Prices are now a seeded catalogue in SQLite (`server/src/mobiles-seed.json`); no external price
  scraping is used. Update the seed or the `mobiles` table when refreshing prices.
- `android:usesCleartextTraffic` is enabled only in debug builds.
