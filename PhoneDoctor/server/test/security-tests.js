/**
 * Isolated adversarial security/regression suite.
 * Uses fresh temporary databases and a loopback IMEI mock. No external provider calls.
 * Usage: node test/security-tests.js
 */
import http from 'node:http';
import net from 'node:net';
import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { DatabaseSync } from 'node:sqlite';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const VALID_IMEI = '490154203237518';
let nextPort = 18120;
let pass = 0;
let fail = 0;
const failures = [];

function check(name, ok, evidence = '') {
  if (ok) pass++;
  else { fail++; failures.push(`${name}${evidence ? ` — ${evidence}` : ''}`); }
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${ok || !evidence ? '' : `  ${evidence}`}`);
}

function request(base, method, route, { body, form, headers = {}, cookie } = {}) {
  return new Promise((resolve) => {
    const h = { ...headers };
    let data = null;
    if (body !== undefined) {
      data = JSON.stringify(body);
      h['Content-Type'] = 'application/json';
    } else if (form !== undefined) {
      data = new URLSearchParams(form).toString();
      h['Content-Type'] = 'application/x-www-form-urlencoded';
    }
    if (cookie) h.Cookie = cookie;
    if (data != null) h['Content-Length'] = Buffer.byteLength(data);
    const req = http.request(`${base}${route}`, { method, headers: h }, (res) => {
      const chunks = [];
      res.on('data', (chunk) => chunks.push(chunk));
      res.on('end', () => {
        const text = Buffer.concat(chunks).toString('utf8');
        let json = null;
        try { json = JSON.parse(text); } catch { /* HTML/CSV */ }
        resolve({ status: res.statusCode, headers: res.headers, text, json });
      });
    });
    req.on('error', (error) => resolve({ status: 0, error: error.message, headers: {}, text: '', json: null }));
    if (data != null) req.write(data);
    req.end();
  });
}

function rawRequest(port, payload) {
  return new Promise((resolve) => {
    const socket = net.createConnection({ host: '127.0.0.1', port }, () => socket.end(payload));
    let text = '';
    socket.on('data', (chunk) => { text += chunk.toString('latin1'); });
    socket.on('end', () => resolve({ text }));
    socket.on('error', (error) => resolve({ text, error: error.message }));
    socket.setTimeout(3000, () => { socket.destroy(); resolve({ text, error: 'timeout' }); });
  });
}

async function startServer(dataDir, extraEnv = {}, imeiPort = null) {
  const port = nextPort++;
  const logs = [];
  const env = {
    ...process.env,
    PORT: String(port),
    HOST: '127.0.0.1',
    DATA_DIR: dataDir,
    OTP_DEV_MODE: 'true',
    NODE_ENV: 'development',
    RESEND_API_KEY: '',
    SENDGRID_API_KEY: '',
    MAIL_FROM: '',
    IMEICHECK_API_KEY: 'synthetic-local-only',
    IMEICHECK_ENDPOINT: imeiPort ? `http://127.0.0.1:${imeiPort}/lookup` : 'http://127.0.0.1:1/unreachable',
    key: '',
    ADMIN_BOOTSTRAP_EMAIL: 'root@test.local',
    ADMIN_BOOTSTRAP_PASSWORD: 'correct-horse-battery',
    ADMIN_COOKIE_SECRET: 'test-only-admin-secret',
    JWT_SECRET: 'test-only-jwt-secret',
    TRUST_PROXY: 'false',
    ...extraEnv,
  };
  for (const [key, value] of Object.entries(env)) if (value === null) delete env[key];
  fs.mkdirSync(dataDir, { recursive: true });
  const child = spawn(process.execPath, ['src/server.js'], { cwd: ROOT, env, stdio: ['ignore', 'pipe', 'pipe'] });
  child.stdout.on('data', (chunk) => logs.push(chunk.toString()));
  child.stderr.on('data', (chunk) => logs.push(chunk.toString()));
  const base = `http://127.0.0.1:${port}`;
  const started = Date.now();
  while (Date.now() - started < 6000) {
    if (child.exitCode != null) throw new Error(`server exited ${child.exitCode}: ${logs.join('')}`);
    const health = await request(base, 'GET', '/health');
    if (health.status === 200) return { child, base, port, dataDir, logs };
    await new Promise((resolve) => setTimeout(resolve, 80));
  }
  child.kill();
  throw new Error(`server did not start: ${logs.join('')}`);
}

async function stopServer(server) {
  if (!server || server.child.exitCode != null) return;
  server.child.kill();
  await Promise.race([
    new Promise((resolve) => server.child.once('exit', resolve)),
    new Promise((resolve) => setTimeout(resolve, 2000)),
  ]);
}

async function otpLogin(base, phone, email) {
  const requested = await request(base, 'POST', '/api/auth/request-otp', { body: { phone, email } });
  const otp = requested.json?.devOtp;
  const verified = otp ? await request(base, 'POST', '/api/auth/verify-otp', { body: { phone, email, otp } }) : requested;
  return { requested, verified, token: verified.json?.token, user: verified.json?.user };
}

async function adminLogin(base, email, password) {
  const response = await request(base, 'POST', '/admin/login', { form: { email, password } });
  const setCookie = response.headers['set-cookie']?.[0] || '';
  return { response, cookie: setCookie.split(';')[0], setCookie };
}

async function adminSession(base, email, password) {
  const login = await adminLogin(base, email, password);
  const users = await request(base, 'GET', '/admin/users', { cookie: login.cookie });
  const csrf = users.text.match(/name="_csrf" value="([0-9a-f]+)"/)?.[1] || '';
  return { ...login, csrf, users };
}

function adminPost(base, route, session, fields = {}, includeCsrf = true) {
  return request(base, 'POST', route, {
    cookie: session.cookie,
    form: { ...(includeCsrf ? { _csrf: session.csrf } : {}), ...fields },
  });
}

function withDb(dataDir, operation) {
  const db = new DatabaseSync(path.join(dataDir, 'app.db'));
  try { return operation(db); } finally { db.close(); }
}

function allowResend(dataDir, email) {
  withDb(dataDir, (db) => db.prepare('UPDATE otps SET sent_at = 0 WHERE email = ?').run(email));
}

function signExpiredToken(userId, tokenVersion) {
  const encode = (value) => Buffer.from(JSON.stringify(value)).toString('base64url');
  const header = encode({ alg: 'HS256', typ: 'JWT' });
  const payload = encode({ sub: userId, tv: tokenVersion, iat: Date.now() - 10000, exp: Date.now() - 5000 });
  const signature = crypto.createHmac('sha256', 'test-only-jwt-secret').update(`${header}.${payload}`).digest('base64url');
  return `${header}.${payload}.${signature}`;
}

async function startImeiMock() {
  const state = { body: { object: { brand: 'Apple', model: '', name: 'iPhone 13' } }, status: 200, calls: 0 };
  const server = http.createServer((req, res) => {
    state.calls++;
    res.writeHead(state.status, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(state.body));
  });
  await new Promise((resolve) => server.listen(nextPort++, '127.0.0.1', resolve));
  return { server, state, port: server.address().port };
}

function catalogueSnapshot(dataDir) {
  return withDb(dataDir, (db) => db.prepare('SELECT brand, model, storage, ram, launch_year, current_price FROM mobiles ORDER BY brand, model, storage, ram').all());
}

async function main() {
  const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'phone-doctor-security-'));
  console.log(`Disposable test root: ${temp}`);
  const imei = await startImeiMock();
  const mockMailFile = path.join(temp, 'mock-mail.jsonl');
  const mockMailPreload = path.join(temp, 'mock-mail.cjs');
  fs.writeFileSync(mockMailPreload, `
const fs = require('node:fs');
const realFetch = global.fetch;
global.fetch = (url, options = {}) => {
  const target = String(url);
  if (target.startsWith('https://api.resend.com/emails') || target.startsWith('https://api.sendgrid.com/v3/mail/send')) {
    fs.appendFileSync(process.env.MOCK_MAIL_FILE, JSON.stringify({
      target,
      body: options.body ? JSON.parse(String(options.body)) : null,
    }) + '\\n');
    return Promise.resolve(new Response(JSON.stringify({ id: 'mock-email' }), {
      status: 200,
      headers: { 'content-type': 'application/json' },
    }));
  }
  return realFetch(url, options);
};
`);
  let mainServer;
  try {
    mainServer = await startServer(path.join(temp, 'main'), {}, imei.port);
    const { base, dataDir } = mainServer;

    check('OPTIONS returns 204', (await request(base, 'OPTIONS', '/api/price')).status === 204);
    check('unknown JSON route returns 404', (await request(base, 'GET', '/api/not-a-route')).status === 404);

    const first = await otpLogin(base, '9876500001', 'user1@example.com');
    let root = await adminSession(base, 'root@test.local', 'correct-horse-battery');
    check('baseline OTP and admin login work', !!first.token && !!root.csrf);

    await adminPost(base, `/admin/users/${first.user.id}/block`, root, { blocked: '1' });
    allowResend(dataDir, 'user1@example.com');
    const blockedLogin = await otpLogin(base, '9876500001', 'user1@example.com');
    check('blocked account cannot obtain a fresh token', blockedLogin.verified.status === 403 && !blockedLogin.token,
      `status=${blockedLogin.verified.status}`);
    await adminPost(base, `/admin/users/${first.user.id}/block`, root, { blocked: '0' });
    allowResend(dataDir, 'user1@example.com');
    const afterUnblock = await otpLogin(base, '9876500001', 'user1@example.com');
    const meAfterUnblock = await request(base, 'GET', '/api/me', { headers: { Authorization: `Bearer ${afterUnblock.token}` } });
    check('fresh OTP token works after block/unblock', meAfterUnblock.status === 200, `status=${meAfterUnblock.status}`);

    await adminPost(base, `/admin/users/${first.user.id}/logout`, root);
    allowResend(dataDir, 'user1@example.com');
    const afterForce = await otpLogin(base, '9876500001', 'user1@example.com');
    const meAfterForce = await request(base, 'GET', '/api/me', { headers: { Authorization: `Bearer ${afterForce.token}` } });
    check('fresh OTP token works after force logout', meAfterForce.status === 200, `status=${meAfterForce.status}`);

    const tokenVersion = withDb(dataDir, (db) => db.prepare('SELECT token_version FROM users WHERE id = ?').get(first.user.id).token_version);
    const expired = await request(base, 'GET', '/api/me', { headers: { Authorization: `Bearer ${signExpiredToken(first.user.id, tokenVersion)}` } });
    check('correctly signed but expired JWT rejected', expired.status === 401, `status=${expired.status}`);

    const concurrentOtp = await request(base, 'POST', '/api/auth/request-otp', { body: { phone: '9876500002', email: 'race@example.com' } });
    const raceCode = concurrentOtp.json?.devOtp;
    const raceResults = await Promise.all(Array.from({ length: 12 }, () => request(base, 'POST', '/api/auth/verify-otp', {
      body: { phone: '9876500002', email: 'race@example.com', otp: raceCode },
    })));
    check('concurrent OTP replay has exactly one winner', raceResults.filter((r) => r.status === 200).length === 1,
      raceResults.map((r) => r.status).join(','));

    const raceA = await request(base, 'POST', '/api/auth/request-otp', { body: { phone: '9876500012', email: 'account-race-a@example.com' } });
    const raceB = await request(base, 'POST', '/api/auth/request-otp', { body: { phone: '9876500012', email: 'account-race-b@example.com' } });
    const accountRace = await Promise.all([
      request(base, 'POST', '/api/auth/verify-otp', { body: { phone: '9876500012', email: 'account-race-a@example.com', otp: raceA.json?.devOtp } }),
      request(base, 'POST', '/api/auth/verify-otp', { body: { phone: '9876500012', email: 'account-race-b@example.com', otp: raceB.json?.devOtp } }),
    ]);
    check('concurrent registration cannot duplicate or rebind a phone', accountRace.filter((r) => r.status === 200).length === 1 &&
      accountRace.filter((r) => r.status === 409).length === 1, accountRace.map((r) => r.status).join(','));

    const expiring = await request(base, 'POST', '/api/auth/request-otp', { body: { phone: '9876500003', email: 'expiry@example.com' } });
    withDb(dataDir, (db) => db.prepare('UPDATE otps SET expires_at = ? WHERE email = ?').run(Date.now() - 1, 'expiry@example.com'));
    const expiredOtp = await request(base, 'POST', '/api/auth/verify-otp', { body: { phone: '9876500003', email: 'expiry@example.com', otp: expiring.json?.devOtp } });
    check('expired OTP rejected', expiredOtp.status === 400 && /expired/i.test(expiredOtp.json?.message || ''), JSON.stringify(expiredOtp.json));

    withDb(dataDir, (db) => db.prepare('INSERT INTO users (phone, email, created_at) VALUES (?, NULL, ?)').run('+919876500099', Date.now()));
    const legacy = await otpLogin(base, '9876500099', 'attacker-controlled@example.com');
    const legacyEmail = withDb(dataDir, (db) => db.prepare('SELECT email FROM users WHERE phone = ?').get('+919876500099').email);
    check('legacy phone-only identity cannot be claimed by email OTP', legacy.verified.status === 409 && legacyEmail == null,
      `status=${legacy.verified.status} email=${legacyEmail}`);

    const exactPrice = await request(base, 'GET', '/api/price?model=iPhone%2013&storage=128%20GB');
    check('exact catalogue price works', exactPrice.status === 200 && exactPrice.json?.currentPrice === 31000, JSON.stringify(exactPrice.json));
    const brandOnly = await request(base, 'GET', '/api/price?model=iPhone&storage=128%20GB');
    check('brand-only model text is not priced as an arbitrary handset', brandOnly.status === 404, `status=${brandOnly.status} body=${brandOnly.text}`);
    for (const storage of ['12 GB', '25 GB', '1 TB']) {
      const wrong = await request(base, 'GET', `/api/price?model=iPhone%2013&storage=${encodeURIComponent(storage)}`);
      check(`storage prefix cannot select another SKU (${storage})`, wrong.status === 404, `status=${wrong.status} body=${wrong.text}`);
    }
    await adminPost(base, '/admin/mobiles/create', root, { brand: 'AmbigCo', model: 'Same Phone', storage: '64 GB', launchYear: '2024', currentPrice: '6000' });
    await adminPost(base, '/admin/mobiles/create', root, { brand: 'AmbigCo', model: 'Same Phone', storage: '128 GB', launchYear: '2024', currentPrice: '8000' });
    await adminPost(base, '/admin/mobiles/create', root, { brand: 'AmbigCo', model: 'Same Phone', storage: '1 TB', launchYear: '2024', currentPrice: '12000' });
    const ambiguous = await request(base, 'GET', '/api/price?model=AmbigCo%20Same%20Phone');
    check('ambiguous storage is not priced arbitrarily', ambiguous.status === 404 || ambiguous.status === 400, `status=${ambiguous.status}`);
    const disambiguated = await request(base, 'GET', '/api/price?model=AmbigCo%20Same%20Phone&storage=64%20GB');
    check('exact storage disambiguates catalogue variants', disambiguated.status === 200 && disambiguated.json?.currentPrice === 6000, disambiguated.text);
    const unitEquivalent = await request(base, 'GET', '/api/price?model=AmbigCo%20Same%20Phone&storage=0.125%20TB');
    check('equivalent storage units select the same SKU', unitEquivalent.status === 200 && unitEquivalent.json?.currentPrice === 8000, unitEquivalent.text);
    const terabyteEquivalent = await request(base, 'GET', '/api/price?model=AmbigCo%20Same%20Phone&storage=1024%20GB');
    check('1024 GB selects the exact 1 TB SKU', terabyteEquivalent.status === 200 && terabyteEquivalent.json?.currentPrice === 12000, terabyteEquivalent.text);

    await adminPost(base, '/admin/mobiles/create', root, { brand: 'VariantCo', model: 'V Phone', storage: '128 GB', ram: '8 GB', launchYear: '2024', currentPrice: '7000' });
    await adminPost(base, '/admin/mobiles/create', root, { brand: 'VariantCo', model: 'V Phone', storage: '128 GB', ram: '12 GB', launchYear: '2024', currentPrice: '9000' });
    const ramEight = await request(base, 'GET', '/api/price?model=VariantCo%20V%20Phone&storage=128%20GB&ram=8%20GB');
    const ramTwelve = await request(base, 'GET', '/api/price?model=VariantCo%20V%20Phone&storage=128%20GB&ram=12%20GB');
    const ramMissing = await request(base, 'GET', '/api/price?model=VariantCo%20V%20Phone&storage=128%20GB');
    check('RAM+storage variant selects the exact SKU', ramEight.json?.currentPrice === 7000 && ramTwelve.json?.currentPrice === 9000,
      `8GB=${ramEight.status}/${ramEight.json?.currentPrice} 12GB=${ramTwelve.status}/${ramTwelve.json?.currentPrice}`);
    check('RAM ambiguity is not priced arbitrarily', ramMissing.status === 404, `status=${ramMissing.status}`);
    await adminPost(base, '/admin/mobiles/create', root, { brand: 'LegacyRam', model: 'Phone', storage: '128 GB', launchYear: '2024', currentPrice: '5500' });
    const legacyRamFallback = await request(base, 'GET', '/api/price?model=LegacyRam%20Phone&storage=128%20GB&ram=8%20GB');
    await adminPost(base, '/admin/mobiles/create', root, { brand: 'LegacyRam', model: 'Phone', storage: '128 GB', ram: '8 GB', launchYear: '2024', currentPrice: '6500' });
    const exactRamWins = await request(base, 'GET', '/api/price?model=LegacyRam%20Phone&storage=128%20GB&ram=8%20GB');
    check('blank RAM is a legacy fallback and exact RAM wins', legacyRamFallback.json?.currentPrice === 5500 && exactRamWins.json?.currentPrice === 6500,
      `fallback=${legacyRamFallback.json?.currentPrice} exact=${exactRamWins.json?.currentPrice}`);
    check('missing catalogue model returns 404', (await request(base, 'GET', '/api/price?model=no-such-model-xyz&storage=128%20GB')).status === 404);

    for (const value of [null, [], 'not-an-object']) {
      const malformedShape = await request(base, 'POST', '/api/auth/request-otp', { body: value });
      check(`JSON ${JSON.stringify(value)} receives controlled 400`, malformedShape.status === 400, `status=${malformedShape.status}`);
    }
    const oversized = await request(base, 'POST', '/api/auth/request-otp', { body: { phone: '9876500004', email: 'big@example.com', padding: 'x'.repeat(40000) } });
    check('oversized JSON receives 413 without dropping connection', oversized.status === 413, `status=${oversized.status} error=${oversized.error || ''}`);
    const malformedJson = await new Promise((resolve) => {
      const req = http.request(`${base}/api/auth/request-otp`, { method: 'POST', headers: { 'Content-Type': 'application/json' } }, (res) => {
        res.resume(); res.on('end', () => resolve(res.statusCode));
      });
      req.on('error', () => resolve(0)); req.end('{bad json');
    });
    check('malformed JSON receives 400', malformedJson === 400, `status=${malformedJson}`);

    const malformedCookie = await request(base, 'GET', '/admin', { cookie: 'pd_admin=%' });
    check('malformed admin cookie is treated as unauthenticated', malformedCookie.status === 303, `status=${malformedCookie.status}`);
    const logoutNoCsrf = await adminPost(base, '/admin/logout', root, {}, false);
    check('logout requires CSRF', logoutNoCsrf.status === 403, `status=${logoutNoCsrf.status}`);
    const rootStillValid = await request(base, 'GET', '/admin/users', { cookie: root.cookie });
    check('rejected CSRF logout preserves session', rootStillValid.status === 200, `status=${rootStillValid.status}`);
    if (rootStillValid.status !== 200) root = await adminSession(base, 'root@test.local', 'correct-horse-battery');

    await adminPost(base, '/admin/admins/create', root, { email: 'manager@test.local', password: 'manager-password-123', role: 'manager' });
    const manager = await adminSession(base, 'manager@test.local', 'manager-password-123');
    const managerEscalation = await adminPost(base, '/admin/admins/create', manager, { email: 'escalated@test.local', password: 'escalated-password', role: 'superadmin' });
    check('manager cannot create a superadmin', managerEscalation.status === 403, `status=${managerEscalation.status}`);

    await adminPost(base, `/admin/admins/${withDb(dataDir, (db) => db.prepare('SELECT id FROM admins WHERE email = ?').get('manager@test.local').id)}/reset`, root);
    const afterReset = await request(base, 'GET', '/admin/users', { cookie: manager.cookie });
    check('password reset revokes existing admin session', afterReset.status === 303, `status=${afterReset.status}`);

    const managerId = withDb(dataDir, (db) => db.prepare('SELECT id FROM admins WHERE email = ?').get('manager@test.local').id);
    await adminPost(base, '/admin/admins/create', root, { email: 'manager2@test.local', password: 'manager-password-456', role: 'manager' });
    const manager2 = await adminSession(base, 'manager2@test.local', 'manager-password-456');
    const manager2Id = withDb(dataDir, (db) => db.prepare('SELECT id FROM admins WHERE email = ?').get('manager2@test.local').id);
    await adminPost(base, `/admin/admins/${manager2Id}/toggle`, root);
    await adminPost(base, `/admin/admins/${manager2Id}/toggle`, root);
    const resurrected = await request(base, 'GET', '/admin/users', { cookie: manager2.cookie });
    check('disable/re-enable cannot resurrect old admin session', resurrected.status === 303, `status=${resurrected.status}`);
    check('disabled manager id is distinct test fixture', managerId !== manager2Id);

    const adminPages = await Promise.all([
      request(base, 'GET', '/admin', { cookie: root.cookie }),
      request(base, 'GET', '/admin/mobiles', { cookie: root.cookie }),
      request(base, 'GET', '/admin/admins', { cookie: root.cookie }),
      request(base, 'GET', '/admin/audit', { cookie: root.cookie }),
    ]);
    check('dashboard, mobiles, admins and audit pages are reachable with RBAC', adminPages.every((r) => r.status === 200),
      adminPages.map((r) => r.status).join(','));
    const manager2Fresh = await adminSession(base, 'manager2@test.local', 'manager-password-456');
    check('manager cannot open superadmin administration', (await request(base, 'GET', '/admin/admins', { cookie: manager2Fresh.cookie })).status === 403);

    const manualPhone = '+919876543210';
    await adminPost(base, '/admin/users/create', root, { phone: manualPhone, email: 'manual@example.com' });
    let manual = withDb(dataDir, (db) => db.prepare('SELECT * FROM users WHERE phone = ?').get(manualPhone));
    check('admin user creation persists', manual?.email === 'manual@example.com');
    await adminPost(base, `/admin/users/${manual.id}/update`, root, { phone: '+919876543211', email: 'manual-updated@example.com' });
    manual = withDb(dataDir, (db) => db.prepare('SELECT * FROM users WHERE id = ?').get(manual.id));
    check('admin user update persists', manual?.phone === '+919876543211' && manual?.email === 'manual-updated@example.com');

    await adminPost(base, '/admin/admins/create', root, { email: 'viewer@test.local', password: 'viewer-password-123', role: 'viewer' });
    const viewer = await adminSession(base, 'viewer@test.local', 'viewer-password-123');
    const viewerMutations = [
      ['/admin/users/create', { phone: '+919111111111', email: 'denied@example.com' }],
      [`/admin/users/${manual.id}/update`, { phone: '+919111111111', email: 'denied@example.com' }],
      [`/admin/users/${manual.id}/block`, { blocked: '1' }],
      [`/admin/users/${manual.id}/delete`, {}],
      [`/admin/users/${manual.id}/logout`, {}],
      ['/admin/mobiles/create', { brand: 'Denied', model: 'Denied', storage: '64 GB', launchYear: '2024', currentPrice: '5000' }],
      ['/admin/mobiles/import', { csv: 'Denied,Denied,64 GB,2024,5000' }],
      ['/admin/mobiles/1/update', { currentPrice: '5000' }],
      ['/admin/mobiles/1/delete', {}],
      ['/admin/admins/create', { email: 'denied@test.local', password: 'denied-password', role: 'superadmin' }],
      ['/admin/admins/1/toggle', {}],
      ['/admin/admins/1/reset', {}],
    ];
    const viewerResults = [];
    for (const [route, fields] of viewerMutations) viewerResults.push(await adminPost(base, route, viewer, fields));
    check('viewer cannot call any admin mutation endpoint', viewerResults.every((r) => r.status === 403),
      viewerResults.map((r) => r.status).join(','));

    await adminPost(base, '/admin/mobiles/create', root, { brand: 'DeleteCo', model: 'Delete Me', storage: '64 GB', launchYear: '2024', currentPrice: '7000' });
    const deletedMobile = withDb(dataDir, (db) => db.prepare("SELECT * FROM mobiles WHERE brand = 'DeleteCo' AND model = 'Delete Me'").get());
    await adminPost(base, `/admin/mobiles/${deletedMobile.id}/delete`, root);
    const deletedPrice = await request(base, 'GET', '/api/price?model=DeleteCo%20Delete%20Me&storage=64%20GB');
    check('admin mobile delete persists and removes pricing', deletedPrice.status === 404 &&
      !withDb(dataDir, (db) => db.prepare('SELECT 1 FROM mobiles WHERE id = ?').get(deletedMobile.id)), `status=${deletedPrice.status}`);

    const concurrentWrites = await Promise.all(Array.from({ length: 10 }, (_, index) => adminPost(base, '/admin/mobiles/create', root, {
      brand: 'RaceCo', model: 'One SKU', storage: '64 GB', launchYear: '2024', currentPrice: String(5000 + index),
    })));
    const raceRows = withDb(dataDir, (db) => db.prepare("SELECT COUNT(*) count FROM mobiles WHERE brand = 'RaceCo' AND model = 'One SKU' AND storage = '64 GB'").get().count);
    check('concurrent catalogue upserts preserve uniqueness', concurrentWrites.every((r) => r.status === 303) && raceRows === 1, `rows=${raceRows}`);

    await adminPost(base, '/admin/admins/create', root, { email: 'manager3@test.local', password: 'manager-password-789', role: 'manager' });
    const manager3 = await adminSession(base, 'manager3@test.local', 'manager-password-789');
    const manager3Id = withDb(dataDir, (db) => db.prepare('SELECT id FROM admins WHERE email = ?').get('manager3@test.local').id);
    const pausedBody = new URLSearchParams({ _csrf: manager3.csrf }).toString();
    const splitAt = Math.max(1, Math.floor(pausedBody.length / 2));
    const pausedResponse = new Promise((resolve) => {
      const req = http.request(`${base}/admin/users/${manual.id}/delete`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/x-www-form-urlencoded',
          'Content-Length': Buffer.byteLength(pausedBody),
          Cookie: manager3.cookie,
        },
      }, (res) => { res.resume(); res.on('end', () => resolve(res.statusCode)); });
      req.on('error', () => resolve(0));
      req.write(pausedBody.slice(0, splitAt));
      setTimeout(() => req.end(pausedBody.slice(splitAt)), 500);
    });
    await new Promise((resolve) => setTimeout(resolve, 150));
    await adminPost(base, `/admin/admins/${manager3Id}/toggle`, root);
    const delayedStatus = await pausedResponse;
    const delayedTarget = withDb(dataDir, (db) => db.prepare('SELECT * FROM users WHERE id = ?').get(manual.id));
    check('in-flight privileged mutation is rejected after admin disable', delayedStatus === 303 && !!delayedTarget,
      `status=${delayedStatus} targetExists=${!!delayedTarget}`);

    await adminPost(base, `/admin/users/${manual.id}/delete`, root);
    check('admin user delete persists', !withDb(dataDir, (db) => db.prepare('SELECT 1 FROM users WHERE id = ?').get(manual.id)));
    const auditPage = await request(base, 'GET', '/admin/audit', { cookie: root.cookie });
    check('audit page records administrative mutations', auditPage.status === 200 && auditPage.text.includes('user.delete') && auditPage.text.includes('mobile.delete'));

    const validLogout = await adminPost(base, '/admin/logout', viewer);
    const afterLogout = await request(base, 'GET', '/admin/users', { cookie: viewer.cookie });
    check('valid CSRF logout invalidates the session', validLogout.status === 303 && afterLogout.status === 303,
      `logout=${validLogout.status} after=${afterLogout.status}`);

    const fixedCookieLogin = await request(base, 'POST', '/admin/login', {
      cookie: 'pd_admin=attacker-selected-session',
      form: { email: 'root@test.local', password: 'correct-horse-battery' },
    });
    check('admin login does not adopt supplied session id', !fixedCookieLogin.headers['set-cookie']?.[0]?.includes('attacker-selected-session'));

    const hugeEmail = 'a'.repeat(1024 * 1024) + '@example.com';
    const hugeLogin = await adminLogin(base, hugeEmail, 'wrong-password');
    const auditSizes = withDb(dataDir, (db) => db.prepare('SELECT MAX(LENGTH(admin_email)) email, MAX(LENGTH(detail)) detail FROM admin_audit').get());
    check('oversized admin identifier cannot amplify persistent audit data', hugeLogin.response.status === 401 && auditSizes.email < 500 && auditSizes.detail < 2000,
      `status=${hugeLogin.response.status} maxEmail=${auditSizes.email} maxDetail=${auditSizes.detail}`);

    imei.state.body = { object: { brand: 'Apple', model: '', name: 'iPhone 13' } };
    const imeiExact = await request(base, 'POST', '/api/imei/lookup', { body: { imei: VALID_IMEI, detectedModel: 'iPhone 13', detectedManufacturer: 'Apple' } });
    check('IMEI exact normalized model matches', imeiExact.status === 200 && imeiExact.json?.modelMatch === 'match', imeiExact.text);
    for (const detected of ['iPhone', 'iPhone 13 Pro', 'iPhone 13 mini']) {
      const result = await request(base, 'POST', '/api/imei/lookup', { body: { imei: VALID_IMEI, detectedModel: detected, detectedManufacturer: 'Apple' } });
      check(`IMEI substring is not a false match (${detected})`, result.json?.modelMatch === 'mismatch', result.text);
    }
    imei.state.body = { object: { brand: 'Samsung', model: '', name: 'Galaxy S21 5G' } };
    const brandMismatch = await request(base, 'POST', '/api/imei/lookup', { body: { imei: VALID_IMEI, detectedModel: 'iPhone 13', detectedManufacturer: 'Apple' } });
    check('IMEI brand mismatch is rejected', brandMismatch.json?.modelMatch === 'mismatch', brandMismatch.text);
    imei.state.status = 503;
    const providerFailure = await request(base, 'POST', '/api/imei/lookup', { body: { imei: VALID_IMEI, detectedModel: 'iPhone 13', detectedManufacturer: 'Apple' } });
    check('IMEI provider failure is controlled', providerFailure.status === 502, `status=${providerFailure.status}`);
    imei.state.status = 200;

    await adminPost(base, '/admin/mobiles/create', root, { brand: 'ACME, Inc', model: 'Quoted "Model"', storage: '128 GB', launchYear: '2024', currentPrice: '12345' });
    await adminPost(base, '/admin/mobiles/import', root, { csv: 'brand,model,storage,launchYear,currentPrice\n"Multi\nLine",Multiline Model,64 GB,2024,6000' });
    const beforeRoundTrip = catalogueSnapshot(dataDir);
    const exported = await request(base, 'GET', '/admin/mobiles/export.csv', { cookie: root.cookie });
    check('CSV export quotes commas and quotes', exported.text.includes('"ACME, Inc","Quoted ""Model"""'), exported.text.slice(-500));
    await adminPost(base, '/admin/mobiles/import', root, { csv: exported.text, replace: '1' });
    check('CSV export/import replace round-trips all rows', JSON.stringify(catalogueSnapshot(dataDir)) === JSON.stringify(beforeRoundTrip),
      `before=${beforeRoundTrip.length} after=${catalogueSnapshot(dataDir).length}`);

    const beforeHugePrice = catalogueSnapshot(dataDir);
    await adminPost(base, '/admin/mobiles/create', root, { brand: 'HugePrice', model: 'Overflow', storage: '64 GB', launchYear: '2024', currentPrice: '2147483648' });
    check('catalogue rejects prices beyond the Android Int contract', JSON.stringify(catalogueSnapshot(dataDir)) === JSON.stringify(beforeHugePrice));

    await adminPost(base, '/admin/mobiles/create', root, { brand: '=1+1', model: 'Formula test', storage: '64 GB', launchYear: '2024', currentPrice: '5000' });
    const formulaExport = await request(base, 'GET', '/admin/mobiles/export.csv', { cookie: root.cookie });
    check('CSV export neutralizes spreadsheet formulas', formulaExport.text.includes("'=1+1"), formulaExport.text.slice(-300));

    const beforeBadYear = catalogueSnapshot(dataDir);
    await adminPost(base, '/admin/mobiles/import', root, { csv: 'brand,model,storage,launchYear,currentPrice\nBadYear,Phone,64 GB,1900,5000' });
    check('CSV import enforces launch-year bounds', JSON.stringify(catalogueSnapshot(dataDir)) === JSON.stringify(beforeBadYear));

    const beforeInvalid = catalogueSnapshot(dataDir);
    await adminPost(base, '/admin/mobiles/import', root, {
      csv: 'brand,model,storage,launchYear,currentPrice\nValid,One,64 GB,2024,5000\nBroken,Row,64 GB,not-a-year,5000', replace: '1',
    });
    check('invalid CSV import is atomic and preserves catalogue', JSON.stringify(catalogueSnapshot(dataDir)) === JSON.stringify(beforeInvalid),
      `before=${beforeInvalid.length} after=${catalogueSnapshot(dataDir).length}`);

    await adminPost(base, '/admin/mobiles/import', root, {
      csv: 'brand,model,storage,ram,launchYear,currentPrice\nCsvRam,Phone,256 GB,12 GB,2024,11000',
    });
    const csvRam = await request(base, 'GET', '/api/price?model=CsvRam%20Phone&storage=256%20GB&ram=12%20GB');
    check('six-column CSV imports RAM variants', csvRam.status === 200 && csvRam.json?.currentPrice === 11000 && csvRam.json?.ram === '12 GB', csvRam.text);
  } finally {
    await stopServer(mainServer);
  }

  let rateServer;
  try {
    rateServer = await startServer(path.join(temp, 'rate-limit'), {}, imei.port);
    const emailLimitStatuses = [];
    for (let index = 0; index < 6; index++) {
      if (index) allowResend(rateServer.dataDir, 'limited-email@example.com');
      emailLimitStatuses.push((await request(rateServer.base, 'POST', '/api/auth/request-otp', {
        body: { phone: '9876511001', email: 'limited-email@example.com' },
      })).status);
    }
    check('per-email OTP rate limit cannot be reset by resend cooldown edits', emailLimitStatuses[5] === 429, emailLimitStatuses.join(','));
    const phoneLimitStatuses = [];
    for (let index = 0; index < 6; index++) {
      phoneLimitStatuses.push((await request(rateServer.base, 'POST', '/api/auth/request-otp', {
        body: { phone: '9876511002', email: `limited-phone-${index}@example.com` },
      })).status);
    }
    check('per-phone OTP limit applies across different emails', phoneLimitStatuses[5] === 429, phoneLimitStatuses.join(','));
    imei.state.body = { object: { brand: 'Apple', model: '', name: 'iPhone 13' } };
    const statuses = [];
    for (let index = 0; index < 13; index++) {
      const response = await request(rateServer.base, 'POST', '/api/imei/lookup', {
        headers: { 'X-Forwarded-For': `198.51.100.${index + 1}` },
        body: { imei: VALID_IMEI, detectedModel: 'iPhone 13', detectedManufacturer: 'Apple' },
      });
      statuses.push(response.status);
    }
    check('rotating XFF cannot bypass direct-listener rate limit', statuses[12] === 429, statuses.join(','));
  } finally {
    await stopServer(rateServer);
  }

  let trustedProxy;
  try {
    trustedProxy = await startServer(path.join(temp, 'trusted-proxy'), { TRUST_PROXY: 'true' }, imei.port);
    imei.state.body = { object: { brand: 'Apple', model: '', name: 'iPhone 13' } };
    const statuses = [];
    for (let index = 0; index < 13; index++) {
      const response = await request(trustedProxy.base, 'POST', '/api/imei/lookup', {
        headers: { 'X-Forwarded-For': `203.0.113.${index + 1}, 198.51.100.50` },
        body: { imei: VALID_IMEI, detectedModel: 'iPhone 13', detectedManufacturer: 'Apple' },
      });
      statuses.push(response.status);
    }
    check('trusted proxy uses the proxy-attested right-most address', statuses[12] === 429, statuses.join(','));
  } finally {
    await stopServer(trustedProxy);
  }

  let expiringAdmin;
  try {
    expiringAdmin = await startServer(path.join(temp, 'admin-expiry'), { ADMIN_SESSION_TTL_MS: '1000' });
    const session = await adminSession(expiringAdmin.base, 'root@test.local', 'correct-horse-battery');
    await new Promise((resolve) => setTimeout(resolve, 1200));
    const expiredPage = await request(expiringAdmin.base, 'GET', '/admin/users', { cookie: session.cookie });
    check('expired admin session is rejected', expiredPage.status === 303, `status=${expiredPage.status}`);
  } finally {
    await stopServer(expiringAdmin);
  }

  let production;
  try {
    production = await startServer(path.join(temp, 'production'), { NODE_ENV: 'production', OTP_DEV_MODE: null }, imei.port);
    const health = await request(production.base, 'GET', '/health');
    check('production fails closed by default', health.json?.devMode === false, health.text);
    const otp = await request(production.base, 'POST', '/api/auth/request-otp', { body: { phone: '9876500010', email: 'prod@example.com' } });
    check('production without mail provider returns 503 and no OTP', otp.status === 503 && !('devOtp' in (otp.json || {})), `status=${otp.status} body=${otp.text}`);
    for (const [method, route, body] of [
      ['GET', '/api/models', undefined],
      ['GET', '/api/price?model=iPhone%2013&storage=128%20GB', undefined],
      ['POST', '/api/imei/lookup', { imei: VALID_IMEI, detectedModel: 'iPhone 13', detectedManufacturer: 'Apple' }],
    ]) {
      const protectedResponse = await request(production.base, method, route, { body });
      check(`production protects ${route.split('?')[0]}`, protectedResponse.status === 401, `status=${protectedResponse.status}`);
    }
    const prodAdmin = await adminLogin(production.base, 'root@test.local', 'correct-horse-battery');
    check('production admin cookie is Secure, HttpOnly and SameSite=Lax', /; Secure/i.test(prodAdmin.setCookie) && /HttpOnly/i.test(prodAdmin.setCookie) && /SameSite=Lax/i.test(prodAdmin.setCookie), prodAdmin.setCookie);
  } finally {
    await stopServer(production);
  }

  let mockedMail;
  try {
    mockedMail = await startServer(path.join(temp, 'mock-mail'), {
      NODE_ENV: 'production',
      OTP_DEV_MODE: null,
      RESEND_API_KEY: 'synthetic-resend-key',
      MAIL_FROM: 'test@example.invalid',
      MOCK_MAIL_FILE: mockMailFile,
      NODE_OPTIONS: `--require ${mockMailPreload.replace(/\\/g, '/')}`,
    });
    const otpResponse = await request(mockedMail.base, 'POST', '/api/auth/request-otp', {
      body: { phone: '9876500020', email: 'mocked-mail@example.com' },
    });
    const mails = fs.readFileSync(mockMailFile, 'utf8').trim().split(/\r?\n/).map((line) => JSON.parse(line));
    const messageText = String(mails.at(-1)?.body?.text || '');
    const mockedOtp = messageText.match(/(?:code is |code: )(\d{6})/)?.[1];
    check('mocked provider sends production OTP without disclosure', otpResponse.status === 200 && otpResponse.json?.sent === true &&
      !('devOtp' in (otpResponse.json || {})) && mails.length === 1 && !!mockedOtp, `status=${otpResponse.status} mails=${mails.length}`);
    const verified = await request(mockedMail.base, 'POST', '/api/auth/verify-otp', {
      body: { phone: '9876500020', email: 'mocked-mail@example.com', otp: mockedOtp },
    });
    const mockedMe = await request(mockedMail.base, 'GET', '/api/me', { headers: { Authorization: `Bearer ${verified.json?.token}` } });
    check('mocked-provider OTP yields a usable production token', verified.status === 200 && mockedMe.status === 200,
      `verify=${verified.status} me=${mockedMe.status}`);
  } finally {
    await stopServer(mockedMail);
  }

  let upperFalse;
  try {
    upperFalse = await startServer(path.join(temp, 'upper-false'), { OTP_DEV_MODE: 'FALSE' });
    check('OTP_DEV_MODE=FALSE is parsed as false', (await request(upperFalse.base, 'GET', '/health')).json?.devMode === false);
  } finally {
    await stopServer(upperFalse);
  }

  for (const populated of [false, true]) {
    const legacyDir = path.join(temp, `legacy-${populated ? 'populated' : 'empty'}`);
    fs.mkdirSync(legacyDir, { recursive: true });
    withDb(legacyDir, (db) => {
      db.exec(`CREATE TABLE mobiles (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        brand TEXT NOT NULL,
        model TEXT NOT NULL,
        storage TEXT NOT NULL DEFAULT '',
        launch_year INTEGER NOT NULL,
        current_price INTEGER NOT NULL,
        base_price INTEGER NOT NULL,
        UNIQUE(brand, model, storage)
      )`);
      if (populated) db.prepare('INSERT INTO mobiles (brand, model, storage, launch_year, current_price, base_price) VALUES (?, ?, ?, ?, ?, ?)')
        .run('Legacy', 'Phone', '64 GB', 2020, 8000, 6000);
    });
    let legacyServer;
    try {
      legacyServer = await startServer(legacyDir);
      const health = await request(legacyServer.base, 'GET', '/health');
      check(`legacy ${populated ? 'populated' : 'empty'} schema starts`, health.status === 200);
      if (populated) {
        const price = await request(legacyServer.base, 'GET', '/api/price?model=Legacy%20Phone&storage=64%20GB');
        check('legacy current price survives migration', price.status === 200 && price.json?.currentPrice === 8000, price.text);
        const root = await adminSession(legacyServer.base, 'root@test.local', 'correct-horse-battery');
        const created = await adminPost(legacyServer.base, '/admin/mobiles/create', root, { brand: 'New', model: 'Phone', storage: '64 GB', launchYear: '2024', currentPrice: '9000' });
        check('legacy schema accepts new catalogue writes', created.status === 303, `status=${created.status} body=${created.text}`);
      } else {
        const count = withDb(legacyDir, (db) => db.prepare('SELECT COUNT(*) count FROM mobiles').get().count);
        check('empty legacy schema is migrated before seeding', count > 0, `count=${count}`);
      }
    } catch (error) {
      check(`legacy ${populated ? 'populated' : 'empty'} schema starts`, false, error.message.slice(0, 500));
    } finally {
      await stopServer(legacyServer);
    }
  }

  const noRamDir = path.join(temp, 'legacy-no-ram');
  fs.mkdirSync(noRamDir, { recursive: true });
  withDb(noRamDir, (db) => {
    db.exec(`CREATE TABLE mobiles (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      brand TEXT NOT NULL,
      model TEXT NOT NULL,
      storage TEXT NOT NULL DEFAULT '',
      launch_year INTEGER NOT NULL,
      current_price INTEGER NOT NULL,
      updated_by TEXT,
      updated_at INTEGER,
      UNIQUE(brand, model, storage)
    )`);
    db.prepare('INSERT INTO mobiles (brand, model, storage, launch_year, current_price) VALUES (?, ?, ?, ?, ?)')
      .run('NoRamLegacy', 'Phone', '128 GB', 2023, 7000);
  });
  let noRamServer;
  try {
    noRamServer = await startServer(noRamDir);
    const preserved = await request(noRamServer.base, 'GET', '/api/price?model=NoRamLegacy%20Phone&storage=128%20GB');
    const noRamRoot = await adminSession(noRamServer.base, 'root@test.local', 'correct-horse-battery');
    await adminPost(noRamServer.base, '/admin/mobiles/create', noRamRoot, {
      brand: 'NoRamLegacy', model: 'Phone', storage: '128 GB', ram: '8 GB', launchYear: '2023', currentPrice: '8000',
    });
    const variantRows = withDb(noRamDir, (db) => db.prepare("SELECT COUNT(*) count FROM mobiles WHERE brand = 'NoRamLegacy' AND model = 'Phone'").get().count);
    check('no-RAM legacy catalogue migrates and accepts RAM variants', preserved.status === 200 && variantRows === 2,
      `price=${preserved.status} rows=${variantRows}`);
  } catch (error) {
    check('no-RAM legacy catalogue migrates and accepts RAM variants', false, error.message.slice(0, 500));
  } finally {
    await stopServer(noRamServer);
  }

  let hostServer;
  try {
    hostServer = await startServer(path.join(temp, 'host'));
    const raw = await rawRequest(hostServer.port, 'GET /health HTTP/1.1\r\nHost: [\r\nConnection: close\r\n\r\n');
    await new Promise((resolve) => setTimeout(resolve, 250));
    const alive = await request(hostServer.base, 'GET', '/health');
    check('malformed Host cannot terminate server', alive.status === 200 && hostServer.child.exitCode == null,
      `raw=${raw.error || raw.text.slice(0, 80)} health=${alive.status} exit=${hostServer.child.exitCode}`);
  } finally {
    await stopServer(hostServer);
    await new Promise((resolve) => imei.server.close(resolve));
  }

  console.log(`\n${pass} passed, ${fail} failed`);
  if (failures.length) {
    console.log('Failures:');
    failures.forEach((failure) => console.log(` - ${failure}`));
  }
  process.exitCode = fail ? 1 : 0;
}

main().catch((error) => {
  console.error('suite error', error);
  process.exitCode = 2;
});
