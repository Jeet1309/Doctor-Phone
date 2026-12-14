# Phone Doctor

Native Android device checkup + instant resale offer app.

- **App:** Kotlin + Jetpack Compose (`app/`). All device tests and the live
  resale-price fetch run **on the phone**.
- **Server:** Node 24 + SQLite (`server/`). Only phone-OTP auth and the user
  table live here.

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

Defaults to `http://0.0.0.0:8080`, SQLite in `server/data/app.db`, dev OTP
returned in the API response and printed to the console.

With no SMS provider configured the response includes `devOtp`, which the app
shows on the verify screen (debug builds only by design — remove before release).

### Real SMS

Set one provider in `server/.env` (see `.env.example`):

| Provider | Cost | Notes |
|---|---|---|
| Fast2SMS | ~₹0.15–0.25/SMS, prepaid | Cheapest for India |
| MSG91 | ~₹0.20/SMS, prepaid | DLT template required |
| Twilio | ~₹5–7/SMS | International |

No subscription is needed — only prepaid SMS credit.

### Deploy (free)

Oracle Cloud Always Free (recommended):

```bash
git clone <repo> && cd PhoneDoctor/server
cp .env.example .env   # set JWT_SECRET, OTP_DEV_MODE=false, SMS keys
docker compose up -d --build
```

Put Caddy/nginx in front for HTTPS. The app's release build blocks cleartext
HTTP, so point it at your HTTPS domain:

App → login screen → gear icon → server URL.

## App flow

1. Phone number → OTP (server) → JWT stored AES-GCM encrypted via Android Keystore.
2. Dashboard: device specs, battery, storage, RAM, sensor count.
3. Checkup: ~38 hardware/sensor/wireless tests, results stored locally.
4. Sell: type/auto-detect model + storage + pincode → live market buyback price
   fetched on-device, plus the configured margin (₹300 under ₹10k, ₹500 above).
5. Report: certificate with pass/fail and share.

## Notes

- No price-provider key is shipped in the APK. The IMEI lookup key is currently injected from the local
  `.env` into BuildConfig for testing and is extractable from the test APK; move it behind the server before
  distribution. The price source is a public
  web page; nothing secret is embedded.
- `android:usesCleartextTraffic` is enabled only in debug builds.
