# Phone Doctor Security QA Report

**Date:** 2026-12-15  
**Scope:** Android app, Node/SQLite server, admin portal, catalogue/pricing contracts, Docker and Caddy deployment.

## Assessment summary

The application was tested locally against disposable SQLite databases, synthetic accounts, a loopback IMEI provider, a mocked email provider, an Android emulator, and a Docker Compose/Caddy deployment.

- **Server:** 124 checks pass (41 original + 83 adversarial).
- **Android:** 15 JVM tests pass; `lintDebug`, debug build, and release build pass.
- **Emulator:** pricing smoke test verified catalogue ₹31,000 → opened-box −₹6,200 → offer ₹24,800. Variant auto-detection displayed `3 GB RAM • 16 GB storage` and fetched a catalogue offer without any user-entered model or variant.
- **Deployment:** fresh volume, non-root container, HTTPS, Secure cookies, and production authorization verified.
- All confirmed Critical/High server findings below were fixed in the working tree.
- Passing tests do not establish that the application is secure. Residual risks and unexercised environments remain.

## Critical

### C1. Production could disclose OTPs and permit authentication bypass
- **Affected:** `server/src/server.js` (`request-otp`, `verify-otp`, models/price/IMEI endpoints), `LoginScreen.kt`.
- **Reproduction:** Run with `NODE_ENV=production`, no `OTP_DEV_MODE`, and no email provider; request an OTP.
- **Expected:** No OTP disclosure and protected APIs require authentication.
- **Actual:** `devMode=true`, `devOtp` returned, protected APIs returned 200.
- **Root cause:** Development mode defaulted on and doubled as an authorization bypass; only lowercase `false` disabled it.
- **Fix:** Secure production default, case-insensitive parsing, debug-only dev OTP/demo UI.
- **Regression:** Production fail-closed, protected endpoints, `OTP_DEV_MODE=FALSE`, mocked provider.

## High

### H1. Email OTP could claim a legacy phone-only account
- **Affected:** `server.js` (`verify-otp`).
- **Reproduction:** Phone-only user with `email=NULL`; verify OTP for that phone using an attacker email.
- **Expected:** Conflict/recovery flow.
- **Actual:** HTTP 200 and attacker email attached to the existing account.
- **Fix:** Any existing phone with a different or null email returns 409.
- **Regression:** Legacy phone-only claim test.

### H2. Fresh OTP token was unusable after block/unblock or force logout
- **Affected:** `server.js` (`verify-otp`, `authUser`).
- **Reproduction:** Revoke tokens, OTP-login again, call `/api/me`.
- **Expected:** 200 with current `token_version`.
- **Actual:** 401 because the new token retained `tv=1`.
- **Fix:** Select the complete user row, reject blocked users, re-read before signing.
- **Regression:** Re-login after block/unblock and force logout.

### H3. Admin sessions survived password reset and disable/re-enable
- **Affected:** `admin.js` admin reset/toggle and session validation.
- **Reproduction:** Reuse an old admin cookie after reset or after disable then enable.
- **Expected:** Session revoked.
- **Actual:** Old cookie still returned 200.
- **Fix:** Bind `token_version` into sessions and revalidate after asynchronous form reads.
- **Regression:** Reset, re-enable, and delayed privileged request tests.

### H4. Malformed Host header terminated the Node process
- **Affected:** `server.js` HTTP handler.
- **Reproduction:** Raw request with `Host: [`.
- **Expected:** Controlled response and live process.
- **Actual:** Connection reset; process exit code 1.
- **Fix:** Route with a fixed local base, return 400 on parse failure, add `clientError` handling.
- **Regression:** Malformed Host survival test.

### H5. Storage prefix matching returned the wrong SKU
- **Affected:** `server.js` (`GET /api/price`, `findMobile`).
- **Reproduction:** `12 GB` or `1 TB` for an iPhone 13 whose catalogue row is 128 GB.
- **Expected:** 404 or exact SKU.
- **Actual:** 128 GB price returned.
- **Fix:** Canonical capacity comparison and ambiguity rejection.
- **Regression:** Prefix, exact, unit-equivalent, and ambiguous storage tests.

### H6. Legacy `base_price` catalogue databases were not migrated
- **Affected:** `server.js` startup/catalogue writes.
- **Reproduction:** Start with an empty legacy schema or add a row to a populated one.
- **Expected:** Startup and writes succeed.
- **Actual:** Empty database exited on `NOT NULL base_price`; populated database returned 500.
- **Fix:** Transactional table rebuild preserving rows, IDs, prices, uniqueness.
- **Regression:** Empty and populated legacy migrations.

### H7. CSV import could silently destroy the catalogue
- **Affected:** `admin.js` catalogue import/export.
- **Reproduction:** Re-import an export containing commas/quotes/multiline values; import mixed valid/invalid rows with replace.
- **Expected:** Exact round-trip or atomic rejection.
- **Actual:** 132 rows became 131; 133 rows became 1 on invalid replace.
- **Additional:** Year 1900 was accepted; formula cells exported unchanged.
- **Fix:** RFC-style parser, full validation before the transaction, atomic replace, year/price bounds, formula-neutralized export.
- **Regression:** Round-trip, multiline, formula, invalid-year, and atomic rejection tests.

### H8. Fresh Docker named volume was not writable by the runtime user
- **Affected:** `server/Dockerfile`, `docker-compose.yml`.
- **Reproduction:** Start the image with a fresh `auth_data` volume as `USER node`.
- **Expected:** `/data/app.db` can be created.
- **Actual:** Image created `/data` as root without changing ownership.
- **Fix:** `chown -R node:node /data` before dropping privileges.
- **Regression:** Fresh Compose volume started; container reported `uid=1000(node)`, node-owned `/data`, and a successful write.

## Medium

### M1. IMEI matching accepted substring-only models
- **Affected:** `server.js` (`POST /api/imei/lookup`).
- **Reproduction:** Provider reports `iPhone 13`; app reports `iPhone`, `13 Pro`, or `13 mini`.
- **Expected:** Not a match.
- **Actual:** All returned `match`.
- **Fix:** Exact normalized model equality.
- **Regression:** Exact plus three false-positive cases.

### M2. Spoofed `X-Forwarded-For` bypassed rate limits
- **Affected:** `server.js` `clientIp`; OTP, price, IMEI, admin login.
- **Reproduction:** Thirteen requests with rotating XFF.
- **Expected:** 13th limited.
- **Actual:** All 13 returned 200.
- **Fix:** Ignore XFF unless `TRUST_PROXY=true`; trusted mode uses the right-most address; Caddy overwrites the header.
- **Regression:** Direct and trusted-proxy rate-limit tests.

### M3. Production admin cookie omitted `Secure`
- **Affected:** `admin.js` login/logout cookies.
- **Expected:** HTTPS production cookie includes `Secure`.
- **Actual:** Only an extra non-default flag added it.
- **Fix:** Automatic in `NODE_ENV=production`.
- **Regression:** Attribute test and live Caddy check.

### M4. Unauthenticated oversized admin identifier amplified persisted data
- **Affected:** `admin.js` login/audit.
- **Reproduction:** 1 MiB login email.
- **Expected:** Rejected/bounded.
- **Actual:** About 1 MiB persisted in both email and detail fields.
- **Fix:** 254-byte email, 1,024-byte password, bounded audit fields.
- **Regression:** Audit-size test.

### M5. Malformed or oversized JSON produced 500 or connection reset
- **Affected:** `server.js` `readJson`.
- **Expected:** 400 for malformed/shape errors; 413 for size.
- **Actual:** 500 for JSON `null`/malformed; socket hang-up for oversized.
- **Fix:** Shape validation and typed 400/413 errors without destroying the request.

### M6. Android stale network results could overwrite newer state
- **Affected:** `PriceScreen.kt`, `PhysicalAssessmentScreen.kt`, `PhysicalAssessment.kt`.
- **Problem:** Delayed quotes could restore old inputs; IMEI lookup persisted before Continue and stale responses could be saved for a new IMEI.
- **Fix:** Request generations and atomic assessment persistence.
- **Validation gap:** Build and emulator smoke pass; no Compose instrumentation regression.

### M7. Backgrounding or opening camera/GPS could time out a check as failed
- **Affected:** `TestHostActivity.kt`, `CheckupScreen.kt`.
- **Problem:** Countdowns continued while paused, adding a failure deduction.
- **Fix:** Pause on `ON_PAUSE`/`ON_STOP` and while an external activity is active.
- **Validation gap:** Code-verified and built; no lifecycle instrumentation test.

### M8. Secure-session write failure still navigated Home
- **Affected:** `Session.kt`, `LoginScreen.kt`.
- **Problem:** Encryption failure was silent.
- **Fix:** `saveAuth` reports success and navigation occurs only after required values are stored.

### M9. Hardware tests called permission-protected telephony/Bluetooth APIs without runtime guards
- **Affected:** `Tests.kt`, `TestHostActivity.kt`, `Checks.kt`.
- **Evidence:** Android lint reported nine errors: telephony service state (MissingPermission/NewApi) and Bluetooth discovery/bond operations.
- **Fix:** READ_PHONE_STATE declaration for the call test, API/version and permission guards, and runtime SCAN+CONNECT requests for modern Bluetooth. The dispatch override was explicitly suppressed after review.
- **Regression:** `lintDebug` now passes with zero errors.

## Low

- **Malformed admin cookie:** `pd_admin=%` returned 500; now treated as unauthenticated.
- **Logout CSRF:** Logout without a CSRF token destroyed the session; now 403 with session preserved.
- **Offer reconciliation:** Displayed deductions did not explain final ₹10 rounding; the UI now shows the pre-rounding amount.
- **Android API contract drift:** Removed obsolete non-null `basePrice`, made `updatedAt` nullable, added token support to `Api.models`; covered by `ApiContractTest`.
- **Tracked generated test artifacts:** A synthetic SQLite DB/WAL, test JWT secret, and OTP log remain tracked from an earlier commit. They are now ignored, but removal from Git requires an explicitly authorized Git mutation.

## Negative findings

No concrete SQL injection, JWT signature/algorithm bypass, stored HTML injection, OTP replay winner, exported test activity, hardcoded Android Keystore key, IMEI persistence, or provider-secret embedding was found. Debug and release APKs were scanned without emitting secret values.

## Coverage summary

- Every shipped endpoint, OTP lifecycle, JWT expiry/tampering, blocked users, session fixation/expiry/revocation, full admin role matrix, CSRF, delayed requests, concurrent OTP/catalogue writes, CSV boundaries, migrations, Host/JSON abuse, proxy trust, production defaults, IMEI errors, APK secrets, Docker and Caddy.
- Pricing: 20% opened box, six-month boundary, age cap, failed-test cap, physical-issue cap, IMEI states, aggregate stages, per-stage rounding, final ₹5 tie, skipped/untested results, zero/negative values, and `Int.MAX_VALUE`.
- RAM/storage variants: exact RAM+storage selection, storage prefix rejection, unit equivalence, ambiguity rejection, blank-RAM legacy fallback, six-column CSV, and no-RAM schema migration.
- External services were mocked; no real OTP email or IMEI credit was consumed.

## Unresolved issues

1. Tracked synthetic test artifacts remain in Git history/index until a Git mutation is authorized.
2. Release builds still default to a private-LAN HTTP server, which release cleartext policy blocks.
3. Stored app tokens are not revalidated at startup; a revoked token can briefly show a signed-in UI.
4. IMEI model-match relates to the detected handset while the catalogue model is now detected independently; a product policy for reconciling those identities is still needed.
5. `Build.MODEL` hardware codes are not mapped to marketing catalogue names through an alias catalogue.
6. Android UI async/lifecycle fixes lack instrumentation tests.
7. Physical camera, sensors, audio, vibrator, connector, and other hardware behavior still requires a real phone.
8. Admin sessions and rate limits are process-local; multiple replicas require shared backing.
9. The release APK is unsigned, and the password-reset temporary credential has no self-service change flow.

These results establish specific properties under the tested environments; they do not constitute proof that the application is secure.
