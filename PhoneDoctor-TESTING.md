# Phone Doctor — test build

**APK:** `D:\doctor phone\PhoneDoctor-test.apk` (also on Desktop as `PhoneDoctor-test.apk`)
Debug build, 25 MB. Do not distribute — debug-signed.

## Before you start

1. Phone and PC on the **same Wi-Fi**.
2. Auth server must be running on the PC:
   ```powershell
   cd "D:\doctor phone\PhoneDoctor\server"
   node src/server.js
   ```
   Keep that window open. Health check: http://192.168.31.177:8080/health
3. PC IPv4: **192.168.31.177** (re-check if it changes: `ipconfig`).
4. In the app: login screen → **gear icon** → server URL
   `http://192.168.31.177:8080` → Save.
   - If the PC's firewall blocks it, allow Node.js on private networks,
     or run as admin: `netsh advfirewall firewall add rule name="PhoneDoctor 8080" dir=in action=allow protocol=TCP localport=8080`
   - USB alternative: `adb reverse tcp:8080 tcp:8080`, then server URL
     `http://127.0.0.1:8080` (phone must have USB debugging on).
5. SMS is not configured, so the OTP is shown on the verify screen
   ("Development code: XXXXXX"). This disappears in release builds.

## Test checklist

### 1. Login / account
- [ ] Enter a 10-digit number → OTP screen opens.
- [ ] Dev code shown; correct code signs in.
- [ ] Wrong code → "Incorrect OTP", can retry.
- [ ] Resend waits 30s, then works.
- [ ] "Change number" goes back with the number cleared.
- [ ] Kill the app and reopen → stays signed in.
- [ ] Logout (top-right icon) → returns to login.
- [ ] Wrong server URL or server stopped → readable error, no crash.
- [ ] Airplane mode → error, no crash.

### 2. Dashboard
- [ ] Correct model, manufacturer, Android version/API.
- [ ] Battery level/status/health/temp match Settings.
- [ ] RAM, free storage, CPU cores, max MHz.
- [ ] Display resolution/dpi/size, camera count, sensor count.
- [ ] Network type, local IP, uptime.
- [ ] Health ring shows device estimate before any tests.
- [ ] Scroll to the bottom without layout glitches.

### 3. Checkup (run every test)
- [ ] **Multitouch** — touch all 12 circles; try 2–5 fingers.
- [ ] **Touch screen** — drag over all tiles until cleared.
- [ ] **Display check** — cycle all 5 colours; look for dead pixels/lines.
- [ ] **Earphones and mic** — plug earphones, play 300/2k/8k/12k Hz, confirm each.
- [ ] **Speaker and mic** — remove earphones, play all tones.
- [ ] **Headphone jack** — insert, then remove; both detected.
- [ ] **Accelerometer / Gyroscope** — tilt/rotate; progress rises.
- [ ] **Proximity** — cover the top sensor, then move away.
- [ ] **Compass** — rotate a full circle.
- [ ] **Light / temperature / humidity / pressure** — values appear (some phones lack sensors).
- [ ] **Step counter** — walk 5 steps.
- [ ] **Front / back microphone** — speak; level bar moves, peak > 8%.
- [ ] **Storage** — 32 MB write/read benchmark completes.
- [ ] **Memory** — throughput result appears.
- [ ] **CPU** — benchmark completes and shows a score.
- [ ] **Specification** — detected model/storage/RAM/Android shown.
- [ ] **Front / back camera** — preview opens, capture works, "pass" returns.
- [ ] **Vibrator** — device vibrates.
- [ ] **Flash** — torch turns on/off.
- [ ] **Volume control** — both volume keys detected.
- [ ] **Home button / Sleep-wake / S Pen** — shown as "Not available" (expected).
- [ ] **GPS** — fix acquired outdoors/near window, accuracy shown.
- [ ] **Wi-Fi** — SSID/IP shown, "Internet reachable".
- [ ] **Cellular network** — operator/SIM shown (SIM required).
- [ ] **Bluetooth** — shows enabled + paired count.
- [ ] **NFC** — shows enabled/disabled.
- [ ] **Connector (USB)** — plug a cable, detected.
- [ ] **Root status** — "Not rooted" on a stock phone.
- [ ] **Fingerprint** — biometric prompt, success marks pass.
- [ ] **Knox** — Samsung: supported/unknown; others: N/A.
- [ ] Deny camera/mic/location on a retest → graceful skip/error.
- [ ] Rotate the phone during a test → no crash.
- [ ] Background/foreground mid-test → returns cleanly.

### 4. Sell / price
- [ ] Detected model prefills.
- [ ] Pick storage + pincode → "Get my price".
- [ ] iPhone 13 + 128 GB ≈ ₹25,020 (base ₹24,520 + ₹500; varies daily).
- [ ] Galaxy S21 5G + 128 GB ≈ ₹12,960 (base ₹12,460 + ₹500).
- [ ] A phone under ₹10k adds ₹300 instead of ₹500.
- [ ] Refresh gets a new quote.
- [ ] Turn off internet → readable error; cached quote still works under 3h.
- [ ] Emulator/unknown model (e.g. `sdk_gphone64`) → "No matching device found" (expected).

### 5. Report
- [ ] Score/counts match the checkup results.
- [ ] Every test's status listed.
- [ ] Share opens the share sheet with the text report.
- [ ] Report date and masked account number correct.

## Known limitations in this build
- OTP is displayed on screen (no SMS provider configured).
- Price is the source's "up to" value for perfect condition + your margin;
  condition-question discounts are not applied.
- Price catalogue is bundled and refreshed from the live site every 24h.
- Server is HTTP only; release build will require HTTPS.
- Home/Power/S Pen cannot be tested on modern Android by design.
- Debug-signed APK; not for public distribution.
