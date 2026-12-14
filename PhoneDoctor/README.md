# Phone Doctor

Native Android device checkup + instant resale offer app.

- **App:** Kotlin + Jetpack Compose (`app/`). Hardware tests run on the phone; price and IMEI lookups use the configured server.
- **Server:** Node 24 + SQLite (`server/`). Phone OTP/user records, protected IMEI
  model-match lookup, and cached resale quote/catalog data live here.

## Build the app

```powershell
$env:JAVA_HOME = "C:\Program Files\Microsoft\jdk-21.0.13.21-hotspot"
$gradle = "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.4.1-bin\56ikwqv17gxd4lrtrdwx0msdb\gradle-9.4.1\bin\gradle.bat"
& $gradle -p . :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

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
which the app shows on the verify screen. Disable dev mode before release.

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
- `POST /api/auth/request-otp` and `POST /api/auth/verify-otp` — login uses mobile + email; OTP is sent to email. Phone and email are stored only in `users` after successful OTP verification (pending OTPs in `otps` are temporary). Unique phone/email constraints prevent duplicate accounts; conflicting phone/email pairs return HTTP 409. Tokens last 90 days.
- `GET /api/models?q=...` — search the seeded mobile catalogue.
- `GET /api/price?model=...&storage=...` — returns the catalogue current price and base price only
  (current − ₹2,000 if current < ₹20,000, otherwise current − ₹5,000).
- `POST /api/imei/lookup` — validates IMEI checksum and proxies the model lookup using
  the server-only `IMEICHECK_API_KEY`; it does not store or log the full IMEI.

Price and IMEI endpoints require a valid login token in production (`OTP_DEV_MODE=false`).
Local dev mode permits the demo session. Neither upstream provider key belongs in the APK.
Final price is calculated on the device from the server base price: deductions are sequential
(age, failed tests, physical issues, IMEI mismatch) with no minimum floor; skipped/not-tested
tests never reduce the offer. Edit `app/.../data/PriceCalculator.kt` to refine the dummy formula.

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
# Set DOMAIN, JWT_SECRET, IMEICHECK_API_KEY, OTP_DEV_MODE=false, and RESEND_API_KEY/MAIL_FROM.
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
4. Sell: type/auto-detect model + storage → server catalogue base price minus local sequential
   deductions for age/checkup failures/physical issues/IMEI mismatch (no floor).
5. Report: certificate with pass/fail and share.

## Notes

- IMEI and email provider keys are server-side environment variables and are not compiled into the APK.
- Prices are now a seeded catalogue in SQLite (`server/src/mobiles-seed.json`); no external price
  scraping is used. Update the seed or the `mobiles` table when refreshing prices.
- `android:usesCleartextTraffic` is enabled only in debug builds.
