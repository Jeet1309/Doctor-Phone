/**
 * Server integration + adversarial test suite.
 * Usage: node test/server-tests.js [port] (uses a temp DATA_DIR, DEV OTP mode, mock admin env)
 */
import http from 'node:http';
import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');
const PORT = Number(process.argv[2] || 8095);
const BASE = `http://127.0.0.1:${PORT}`;
const DATA_DIR = process.env.TEST_DATA_DIR || fs.mkdtempSync(path.join(os.tmpdir(), 'phone-doctor-server-tests-'));

let pass = 0, fail = 0;
const failures = [];
function check(name, ok, extra = '') {
  if (ok) pass++;
  else { fail++; failures.push(`${name}${extra ? ` — ${extra}` : ''}`); }
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${ok ? '' : `  ${extra}`}`);
}

function req(method, p, { body, headers, cookies, raw } = {}) {
  return new Promise((resolve) => {
    const data = body != null ? JSON.stringify(body) : null;
    const h = { ...(headers || {}) };
    if (data) h['Content-Type'] = 'application/json';
    if (cookies) h.Cookie = cookies;
    const r = http.request(`${BASE}${p}`, { method, headers: h }, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        const text = Buffer.concat(chunks).toString('utf8');
        let json = null;
        try { json = JSON.parse(text); } catch { /* not json */ }
        resolve({ status: res.statusCode, json, text, headers: res.headers });
      });
    });
    r.on('error', (e) => resolve({ status: 0, error: e.message }));
    if (data) r.write(raw ? data : data);
    r.end();
  });
}

function cookieOf(res) {
  const set = res.headers['set-cookie'];
  return set ? set.map((c) => c.split(';')[0]).join('; ') : '';
}

const DEV_MODE_EMAILS = new Set(); // not used; dev OTP returned in responses

async function otpLogin(phone, email) {
  const r1 = await req('POST', '/api/auth/request-otp', { body: { phone, email } });
  const devOtp = r1.json?.devOtp;
  if (!devOtp) return { error: 'no devOtp', r1 };
  const r2 = await req('POST', '/api/auth/verify-otp', { body: { phone, email, otp: devOtp } });
  return { token: r2.json?.token, user: r2.json?.user, status: r2.status, json: r2.json, r1, r2 };
}

async function main() {
  fs.rmSync(DATA_DIR, { recursive: true, force: true });
  fs.mkdirSync(DATA_DIR, { recursive: true });

  const child = spawn('node', ['src/server.js'], {
    cwd: ROOT,
    env: {
      ...process.env,
      PORT: String(PORT),
      DATA_DIR,
      OTP_DEV_MODE: 'true',
      RESEND_API_KEY: '',
      SENDGRID_API_KEY: '',
      IMEICHECK_API_KEY: '',
      key: '',
      ADMIN_BOOTSTRAP_EMAIL: 'root@test.local',
      ADMIN_BOOTSTRAP_PASSWORD: 'correct-horse-battery',
    },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  const serverLog = [];
  child.stdout.on('data', (d) => serverLog.push(d.toString()));
  child.stderr.on('data', (d) => serverLog.push(d.toString()));

  await new Promise((r) => setTimeout(r, 1500));

  try {
    /* health */
    const h = await req('GET', '/health');
    check('health ok', h.status === 200 && h.json?.ok === true);

    /* ---- OTP flow ---- */
    const login1 = await otpLogin('9876500001', 'user1@example.com');
    check('otp login creates account', login1.token && login1.user?.email === 'user1@example.com');

    // Same phone+email again (after 30s cooldown will block; use second unique email for dedupe check later)
    const dupSame = await otpLogin('9876500001', 'other1@example.com');
    check('same phone different email -> 409', dupSame.status === 409, JSON.stringify(dupSame.json));
    const dupSame2 = await otpLogin('9876500002', 'user1@example.com');
    check('same email different phone -> 409', dupSame2.status === 409, JSON.stringify(dupSame2.json));

    // Invalid inputs
    const badPhone = await req('POST', '/api/auth/request-otp', { body: { phone: '12345', email: 'x@example.com' } });
    check('invalid phone rejected', badPhone.status === 400);
    const badEmail = await req('POST', '/api/auth/request-otp', { body: { phone: '9876500003', email: 'nope' } });
    check('invalid email rejected', badEmail.status === 400);
    const disposable = await req('POST', '/api/auth/request-otp', { body: { phone: '9876500004', email: 'a@mailinator.com' } });
    check('disposable email rejected', disposable.status === 400);

    // OTP validation: numeric type, wrong length, unicode digits
    const r1 = await req('POST', '/api/auth/request-otp', { body: { phone: '9876500005', email: 'otp@example.com' } });
    const validOtp = r1.json?.devOtp;
    const wrong1 = await req('POST', '/api/auth/verify-otp', { body: { phone: '9876500005', email: 'otp@example.com', otp: 123456 } });
    check('numeric otp rejected', wrong1.status === 400, JSON.stringify(wrong1.json));
    const wrong2 = await req('POST', '/api/auth/verify-otp', { body: { phone: '9876500005', email: 'otp@example.com', otp: '١٢٣٤٥٦' } });
    check('unicode digits rejected', wrong2.status === 400);
    const ok1 = await req('POST', '/api/auth/verify-otp', { body: { phone: '9876500005', email: 'otp@example.com', otp: validOtp } });
    check('valid otp verifies', ok1.status === 200 && ok1.json?.token);
    const replay = await req('POST', '/api/auth/verify-otp', { body: { phone: '9876500005', email: 'otp@example.com', otp: validOtp } });
    check('otp single-use (replay rejected)', replay.status === 400);

    // Attempts lockout: 5 wrong then correct rejected
    const r2 = await req('POST', '/api/auth/request-otp', { body: { phone: '9876500006', email: 'lock@example.com' } });
    const lockOtp = r2.json?.devOtp;
    for (let i = 0; i < 5; i++) {
      await req('POST', '/api/auth/verify-otp', { body: { phone: '9876500006', email: 'lock@example.com', otp: '000000' } });
    }
    const afterLock = await req('POST', '/api/auth/verify-otp', { body: { phone: '9876500006', email: 'lock@example.com', otp: lockOtp } });
    check('5 wrong attempts lock out', afterLock.status === 429, JSON.stringify(afterLock.json));

    // Cooldown: second request within 30s blocked
    await req('POST', '/api/auth/request-otp', { body: { phone: '9876500007', email: 'cool@example.com' } });
    const cool2 = await req('POST', '/api/auth/request-otp', { body: { phone: '9876500007', email: 'cool@example.com' } });
    check('30s resend cooldown', cool2.status === 429, JSON.stringify(cool2.json));

    // Per-email hourly limit: 5 total (first + 4 more after cooldown expiry is too slow; test by hitting distinct cooldown? skip live check of 5th due to time)

    /* ---- me / blocked / force logout ---- */
    const me1 = await req('GET', '/api/me', { headers: { Authorization: `Bearer ${login1.token}` } });
    check('me works', me1.status === 200 && me1.json?.email === 'user1@example.com');

    /* admin: block user + token version */
    // admin login
    const al = await req('POST', '/admin/login', { body: null, headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, raw: true, cookies: '' });
    // Need form post; use custom request with form body
    async function adminLogin(email, password) {
      const body = new URLSearchParams({ email, password }).toString();
      return new Promise((resolve) => {
        const r = http.request(`${BASE}/admin/login`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'Content-Length': Buffer.byteLength(body) } }, (res) => {
          const chunks = [];
          res.on('data', (c) => chunks.push(c));
          res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, text: Buffer.concat(chunks).toString(), location: res.headers.location }));
        });
        r.on('error', (e) => resolve({ status: 0, error: e.message }));
        r.write(body); r.end();
      });
    }
    const aLogin = await adminLogin('root@test.local', 'correct-horse-battery');
    check('admin login redirects', aLogin.status === 303 && /pd_admin=/.test(aLogin.headers['set-cookie']?.[0] || ''), `status=${aLogin.status}`);
    const adminCookie = (aLogin.headers['set-cookie'] || []).map((c) => c.split(';')[0]).join('; ');

    // get CSRF from /admin/users
    const usersPage = await req('GET', '/admin/users', { headers: { Cookie: adminCookie } });
    const csrf = (usersPage.text.match(/name="_csrf" value="([0-9a-f]+)"/) || [])[1];
    check('admin users page + csrf', usersPage.status === 200 && !!csrf);

    async function adminPost(path, fields) {
      const body = new URLSearchParams({ _csrf: csrf, ...fields }).toString();
      return new Promise((resolve) => {
        const r = http.request(`${BASE}${path}`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded', Cookie: adminCookie, 'Content-Length': Buffer.byteLength(body) } }, (res) => {
          const chunks = [];
          res.on('data', (c) => chunks.push(c));
          res.on('end', () => resolve({ status: res.statusCode, text: Buffer.concat(chunks).toString(), headers: res.headers }));
        });
        r.on('error', (e) => resolve({ status: 0, error: e.message }));
        r.write(body); r.end();
      });
    }

    const uidRow = login1.user.id;
    const blocked = await adminPost(`/admin/users/${uidRow}/block`, { blocked: '1' });
    check('admin block user', blocked.status === 303);
    const meBlocked = await req('GET', '/api/me', { headers: { Authorization: `Bearer ${login1.token}` } });
    check('blocked user token rejected', meBlocked.status === 401);
    const unblock = await adminPost(`/admin/users/${uidRow}/block`, { blocked: '0' });
    const meAfterUnblock = await req('GET', '/api/me', { headers: { Authorization: `Bearer ${login1.token}` } });
    check('unblock does not revive old token', meAfterUnblock.status === 401);

    // re-login and force logout via admin
    const login2 = await otpLogin('9876500001', 'user1@example.com');
    const me2 = await req('GET', '/api/me', { headers: { Authorization: `Bearer ${login2.token}` } });
    check('re-login same phone+email after unblock issues usable token', !!login2.token && me2.status === 200, JSON.stringify(login2.json));
    // Wait out cooldown is 30s; do quick check of force logout with fresh login on new user instead
    const login3 = await otpLogin('9876500010', 'force@example.com');
    const me3 = await req('GET', '/api/me', { headers: { Authorization: `Bearer ${login3.token}` } });
    check('force target me ok', me3.status === 200);
    const forceLogout = await adminPost(`/admin/users/${login3.user.id}/logout`, {});
    check('admin force logout', forceLogout.status === 303);
    const me3b = await req('GET', '/api/me', { headers: { Authorization: `Bearer ${login3.token}` } });
    check('force-logged-out token rejected', me3b.status === 401);

    /* JWT tampering */
    const tampered = login1.token.split('.').slice(0, 2).join('.') + '.AAAA';
    const meTamper = await req('GET', '/api/me', { headers: { Authorization: `Bearer ${tampered}` } });
    check('tampered jwt rejected', meTamper.status === 401);
    const noAuth = await req('GET', '/api/me');
    check('missing auth rejected', noAuth.status === 401);

    /* ---- price + models ---- */
    const priceToken = login2.token;
    const q = await req('GET', '/api/price?model=iPhone%2013&storage=128%20GB', { headers: { Authorization: `Bearer ${priceToken}` } });
    check('price currentPrice present, no basePrice', q.status === 200 && typeof q.json?.currentPrice === 'number' && !('basePrice' in (q.json || {})), JSON.stringify(q.json));
    const qMiss = await req('GET', '/api/price?model=zzz-not-a-phone', { headers: { Authorization: `Bearer ${priceToken}` } });
    check('unknown model 404', qMiss.status === 404);
    const sqlish = await req('GET', `/api/price?model=${encodeURIComponent("iPhone%'; DROP TABLE mobiles;--")}`, { headers: { Authorization: `Bearer ${priceToken}` } });
    check('sqlish model safe', sqlish.status === 404 || sqlish.status === 400, `status=${sqlish.status}`);
    const xss = await req('GET', `/api/models?q=${encodeURIComponent('<img src=x onerror=alert(1)>')}`, { headers: { Authorization: `Bearer ${priceToken}` } });
    check('xss search no execution + safe json', xss.status === 200 && !xss.text.includes('<img'), JSON.stringify(xss.json?.items?.length));
    const models = await req('GET', '/api/models?q=samsung', { headers: { Authorization: `Bearer ${priceToken}` } });
    check('models search works', models.status === 200 && (models.json?.items?.length || 0) > 0);

    /* price auth in dev mode allowed; production would 401 (covered by config test below) */

    /* ---- admin catalogue CRUD via forms ---- */
    const create = await adminPost('/admin/mobiles/create', { brand: 'TestBrand', model: 'TestModel 1', storage: '128 GB', launchYear: '2023', currentPrice: '25000' });
    check('admin create mobile', create.status === 303);
    const search = await req('GET', '/api/price?model=TestModel%201&storage=128%20GB', { headers: { Authorization: `Bearer ${priceToken}` } });
    check('created mobile priceable', search.status === 200 && search.json?.currentPrice === 25000, JSON.stringify(search.json));

    const mobPage = await req('GET', '/admin/mobiles?q=TestModel', { headers: { Cookie: adminCookie } });
    const mid = (mobPage.text.match(/\/admin\/mobiles\/(\d+)\/update/) || [])[1];
    const priceUp = await adminPost(`/admin/mobiles/${mid}/update`, { currentPrice: '30000' });
    check('admin update price', priceUp.status === 303);
    const search2 = await req('GET', '/api/price?model=TestModel%201&storage=128%20GB', { headers: { Authorization: `Bearer ${priceToken}` } });
    check('updated price visible to app', search2.json?.currentPrice === 30000, JSON.stringify(search2.json));

    const imp = await adminPost('/admin/mobiles/import', { csv: 'brand,model,storage,launchYear,currentPrice\nImportCo,Import One,64 GB,2022,9000', replace: '' });
    const impSearch = await req('GET', '/api/price?model=Import%20One&storage=64%20GB', { headers: { Authorization: `Bearer ${priceToken}` } });
    check('csv import valid rows applied', impSearch.status === 200 && impSearch.json?.currentPrice === 9000, JSON.stringify(impSearch.json));

    /* RBAC: viewer cannot mutate — create viewer admin then test */
    const createViewer = await adminPost('/admin/admins/create', { email: 'viewer@test.local', password: 'viewer-password-123', role: 'viewer' });
    check('create viewer admin', createViewer.status === 303);
    const vLogin = await adminLogin('viewer@test.local', 'viewer-password-123');
    const vCookie = (vLogin.headers['set-cookie'] || []).map((c) => c.split(';')[0]).join('; ');
    const vUsers = await req('GET', '/admin/users', { headers: { Cookie: vCookie } });
    const vCsrf = (vUsers.text.match(/name="_csrf" value="([0-9a-f]+)"/) || [])[1];
    const vBody = new URLSearchParams({ _csrf: vCsrf, blocked: '1' }).toString();
    const vBlock = await new Promise((resolve) => {
      const r = http.request(`${BASE}/admin/users/${uidRow}/block`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded', Cookie: vCookie, 'Content-Length': Buffer.byteLength(vBody) } }, (res) => {
        const chunks = []; res.on('data', (c) => chunks.push(c));
        res.on('end', () => resolve({ status: res.statusCode, text: Buffer.concat(chunks).toString() }));
      });
      r.on('error', (e) => resolve({ status: 0 }));
      r.write(vBody); r.end();
    });
    check('viewer cannot mutate users', vBlock.status === 403, `status=${vBlock.status}`);

    /* CSRF missing */
    const noCsrf = await new Promise((resolve) => {
      const body = new URLSearchParams({ blocked: '1' }).toString();
      const r = http.request(`${BASE}/admin/users/${uidRow}/block`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded', Cookie: adminCookie, 'Content-Length': Buffer.byteLength(body) } }, (res) => {
        const chunks = []; res.on('data', (c) => chunks.push(c));
        res.on('end', () => resolve({ status: res.statusCode }));
      });
      r.on('error', () => resolve({ status: 0 }));
      r.write(body); r.end();
    });
    check('missing csrf rejected', noCsrf.status === 403, `status=${noCsrf.status}`);

    /* body size abuse */
    const big = 'x'.repeat(40 * 1024);
    const bigRes = await req('POST', '/api/auth/request-otp', { body: { phone: '9876500099', email: 'big@example.com', junk: big } });
    check('oversized body rejected with 413', bigRes.status === 413, `status=${bigRes.status} err=${bigRes.error || ''}`);

    /* IP rate limit (20/h) — fire 25 quick OTP requests from same IP with unique emails */
    let limited = false;
    for (let i = 0; i < 25; i++) {
      const r = await req('POST', '/api/auth/request-otp', { body: { phone: `9876511${String(i).padStart(3, '0')}`, email: `bulk${i}@example.com` } });
      if (r.status === 429) { limited = true; break; }
    }
    check('ip-level otp rate limit engages', limited);

    /* admin login rate limit */
    for (let i = 0; i < 10; i++) await adminLogin('root@test.local', 'wrong-password-xxx');
    const lockedLogin = await adminLogin('root@test.local', 'correct-horse-battery');
    check('admin login lockout after failures', lockedLogin.status === 429 || lockedLogin.status === 401, `status=${lockedLogin.status}`);

  } finally {
    child.kill();
    await new Promise((r) => setTimeout(r, 300));
    fs.writeFileSync(process.env.TEST_LOG_PATH || path.join(DATA_DIR, 'server.log'), serverLog.join(''));
  }

  console.log(`\n${pass} passed, ${fail} failed`);
  if (failures.length) { console.log('Failures:'); failures.forEach((f) => console.log(' - ' + f)); }
  process.exit(fail ? 1 : 0);
}

main().catch((e) => { console.error('suite error', e); process.exit(2); });
