import http from 'node:http';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { DatabaseSync } from 'node:sqlite';
import { registerAdmin } from './admin.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');
const DATA_DIR = process.env.DATA_DIR || path.join(ROOT, 'data');
fs.mkdirSync(DATA_DIR, { recursive: true });

function loadEnvFile(file) {
  if (!fs.existsSync(file)) return;
  for (const raw of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const at = line.indexOf('=');
    if (at < 1) continue;
    const key = line.slice(0, at).trim();
    const value = line.slice(at + 1).trim().replace(/^['"]|['"]$/g, '');
    if (process.env[key] == null) process.env[key] = value;
  }
}

loadEnvFile(path.join(ROOT, '.env'));
loadEnvFile(path.resolve(ROOT, '..', '..', '.env'));
if (!process.env.IMEICHECK_API_KEY && process.env.key) process.env.IMEICHECK_API_KEY = process.env.key;

const PORT = Number(process.env.PORT || 8080);
const HOST = process.env.HOST || '0.0.0.0';
const DEV_MODE = process.env.OTP_DEV_MODE != null
  ? String(process.env.OTP_DEV_MODE).trim().toLowerCase() === 'true'
  : process.env.NODE_ENV !== 'production';

const db = new DatabaseSync(path.join(DATA_DIR, 'app.db'));
db.exec(`
  PRAGMA journal_mode = WAL;
  PRAGMA foreign_keys = ON;
  CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    phone TEXT NOT NULL UNIQUE,
    email TEXT,
    created_at INTEGER NOT NULL,
    last_login INTEGER
  );
  CREATE TABLE IF NOT EXISTS otps (
    email TEXT PRIMARY KEY,
    phone TEXT NOT NULL,
    hash TEXT NOT NULL,
    expires_at INTEGER NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    sent_at INTEGER NOT NULL
  );
  CREATE TABLE IF NOT EXISTS mobiles (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    brand TEXT NOT NULL,
    model TEXT NOT NULL,
    storage TEXT NOT NULL DEFAULT '',
    ram TEXT NOT NULL DEFAULT '',
    launch_year INTEGER NOT NULL,
    current_price INTEGER NOT NULL,
    updated_by TEXT,
    updated_at INTEGER,
    UNIQUE(brand, model, storage, ram)
  );
`);

// Migration for databases created before email login.
db.exec('DROP TABLE IF EXISTS contacts');
db.exec(`
  CREATE TABLE IF NOT EXISTS admins (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    email TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    role TEXT NOT NULL,
    enabled INTEGER NOT NULL DEFAULT 1,
    token_version INTEGER NOT NULL DEFAULT 1,
    created_at INTEGER NOT NULL,
    last_login INTEGER
  );
  CREATE TABLE IF NOT EXISTS admin_audit (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    admin_id INTEGER,
    admin_email TEXT,
    action TEXT NOT NULL,
    target TEXT,
    detail TEXT,
    ip TEXT,
    created_at INTEGER NOT NULL
  );
`);
let mobileCols = db.prepare('PRAGMA table_info(mobiles)').all().map((c) => c.name);
if (mobileCols.includes('base_price')) {
  db.exec('BEGIN');
  try {
    db.exec(`
      ALTER TABLE mobiles RENAME TO mobiles_legacy_base_price;
      CREATE TABLE mobiles (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        brand TEXT NOT NULL,
        model TEXT NOT NULL,
        storage TEXT NOT NULL DEFAULT '',
        ram TEXT NOT NULL DEFAULT '',
        launch_year INTEGER NOT NULL,
        current_price INTEGER NOT NULL,
        updated_by TEXT,
        updated_at INTEGER,
        UNIQUE(brand, model, storage, ram)
      );
      INSERT INTO mobiles (id, brand, model, storage, ram, launch_year, current_price, updated_by, updated_at)
        SELECT id, brand, model, storage, '', launch_year, current_price, NULL, NULL FROM mobiles_legacy_base_price;
      DROP TABLE mobiles_legacy_base_price;
    `);
    db.exec('COMMIT');
  } catch (error) {
    db.exec('ROLLBACK');
    throw error;
  }
  mobileCols = db.prepare('PRAGMA table_info(mobiles)').all().map((c) => c.name);
}
if (mobileCols.length && !mobileCols.includes('updated_by')) db.exec('ALTER TABLE mobiles ADD COLUMN updated_by TEXT');
if (mobileCols.length && !mobileCols.includes('updated_at')) db.exec('ALTER TABLE mobiles ADD COLUMN updated_at INTEGER');
if (mobileCols.length && !mobileCols.includes('ram')) {
  db.exec('BEGIN');
  try {
    db.exec(`
      ALTER TABLE mobiles RENAME TO mobiles_legacy_no_ram;
      CREATE TABLE mobiles (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        brand TEXT NOT NULL,
        model TEXT NOT NULL,
        storage TEXT NOT NULL DEFAULT '',
        ram TEXT NOT NULL DEFAULT '',
        launch_year INTEGER NOT NULL,
        current_price INTEGER NOT NULL,
        updated_by TEXT,
        updated_at INTEGER,
        UNIQUE(brand, model, storage, ram)
      );
      INSERT INTO mobiles (id, brand, model, storage, ram, launch_year, current_price, updated_by, updated_at)
        SELECT id, brand, model, storage, '', launch_year, current_price, updated_by, updated_at FROM mobiles_legacy_no_ram;
      DROP TABLE mobiles_legacy_no_ram;
    `);
    db.exec('COMMIT');
  } catch (error) {
    db.exec('ROLLBACK');
    throw error;
  }
  mobileCols = db.prepare('PRAGMA table_info(mobiles)').all().map((c) => c.name);
}
const userCols = db.prepare('PRAGMA table_info(users)').all().map((c) => c.name);
if (!userCols.includes('email')) db.exec('ALTER TABLE users ADD COLUMN email TEXT');
if (!userCols.includes('blocked')) db.exec('ALTER TABLE users ADD COLUMN blocked INTEGER NOT NULL DEFAULT 0');
if (!userCols.includes('token_version')) db.exec('ALTER TABLE users ADD COLUMN token_version INTEGER NOT NULL DEFAULT 1');
try { db.exec('CREATE UNIQUE INDEX IF NOT EXISTS idx_users_email ON users(email) WHERE email IS NOT NULL'); } catch { /* ignore */ }

function seedMobiles() {
  const file = path.join(__dirname, 'mobiles-seed.json');
  if (!fs.existsSync(file)) return;
  const rows = JSON.parse(fs.readFileSync(file, 'utf8'));
  const exists = db.prepare('SELECT 1 FROM mobiles LIMIT 1').get();
  if (exists) return;
  const insert = db.prepare(`INSERT OR REPLACE INTO mobiles
    (brand, model, storage, ram, launch_year, current_price) VALUES (?, ?, ?, ?, ?, ?)`);
  db.exec('BEGIN');
  try {
    for (const r of rows) {
      const current = Number(r.currentPrice);
      insert.run(r.brand, r.model, r.storage || '', r.ram || '', Number(r.launchYear), Math.max(500, current));
    }
    db.exec('COMMIT');
  } catch (e) {
    db.exec('ROLLBACK');
    throw e;
  }
}
seedMobiles();

const admin = registerAdmin({ app: { on: () => {} }, db, clientIp, rateLimit, json, readJson, ROOT: __dirname });

const secretFile = path.join(DATA_DIR, 'jwt-secret.txt');
if (!fs.existsSync(secretFile)) fs.writeFileSync(secretFile, crypto.randomBytes(48).toString('hex'), { mode: 0o600 });
const JWT_SECRET = process.env.JWT_SECRET || fs.readFileSync(secretFile, 'utf8').trim();
const TOKEN_TTL_MS = 90 * 24 * 60 * 60 * 1000;

function b64url(buf) {
  return Buffer.from(buf).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function signToken(user) {
  const header = b64url(JSON.stringify({ alg: 'HS256', typ: 'JWT' }));
  const payload = b64url(JSON.stringify({
    sub: user.id,
    phone: user.phone,
    email: user.email || null,
    tv: user.token_version ?? 1,
    iat: Date.now(),
    exp: Date.now() + TOKEN_TTL_MS,
  }));
  const sig = b64url(crypto.createHmac('sha256', JWT_SECRET).update(`${header}.${payload}`).digest());
  return `${header}.${payload}.${sig}`;
}

function verifyToken(token) {
  if (!token || token.split('.').length !== 3) return null;
  const [header, payload, sig] = token.split('.');
  const expected = b64url(crypto.createHmac('sha256', JWT_SECRET).update(`${header}.${payload}`).digest());
  const a = Buffer.from(sig);
  const b = Buffer.from(expected);
  if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) return null;
  try {
    const data = JSON.parse(Buffer.from(payload.replace(/-/g, '+').replace(/_/g, '/'), 'base64').toString());
    if (!data.exp || data.exp < Date.now()) return null;
    return data;
  } catch {
    return null;
  }
}

function normalizePhone(input) {
  if (typeof input !== 'string') return null;
  let digits = input.replace(/[^\d]/g, '');
  if (digits.length === 10) digits = '91' + digits;
  if (digits.length === 12 && digits.startsWith('91')) return '+' + digits;
  if (digits.length === 11 && digits.startsWith('0')) return '+91' + digits.slice(1);
  if (digits.length >= 11 && digits.length <= 15) return '+' + digits;
  return null;
}

const DISPOSABLE_DOMAINS = new Set([
  'mailinator.com', 'tempmail.com', '10minutemail.com', 'guerrillamail.com', 'yopmail.com',
  'sharklasers.com', 'trashmail.com', 'getnada.com', 'dispostable.com', 'throwawaymail.com',
]);

function normalizeEmail(input) {
  if (typeof input !== 'string') return null;
  const email = input.trim().toLowerCase();
  if (email.length > 254 || !/^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9-]+(\.[a-z0-9-]+)+$/.test(email)) return null;
  const domain = email.split('@')[1];
  if (DISPOSABLE_DOMAINS.has(domain)) return null;
  return email;
}

const hashOtp = (email, otp) => crypto.createHash('sha256').update(`${email}:${otp}:${JWT_SECRET}`).digest('hex');

// In-memory sliding-window limiter. Kept intentionally small; add Redis if running multiple instances.
const buckets = new Map();
function rateLimit(key, limit, windowMs) {
  const now = Date.now();
  const arr = (buckets.get(key) || []).filter((t) => now - t < windowMs);
  if (arr.length >= limit) return false;
  arr.push(now);
  buckets.set(key, arr);
  if (buckets.size > 5000) {
    for (const [k, v] of buckets) if (!v.some((t) => now - t < windowMs)) buckets.delete(k);
  }
  return true;
}

async function sendEmail(email, otp) {
  const subject = 'Your Phone Doctor verification code';
  const text = `Your Phone Doctor verification code is ${otp}. It is valid for 5 minutes. If you did not request this, ignore this email.`;
  try {
    if (process.env.RESEND_API_KEY) {
      const res = await fetch('https://api.resend.com/emails', {
        method: 'POST',
        headers: { Authorization: `Bearer ${process.env.RESEND_API_KEY}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({
          from: process.env.MAIL_FROM || 'Phone Doctor <onboarding@resend.dev>',
          to: [email],
          subject,
          text,
        }),
        signal: AbortSignal.timeout(15000),
      });
      return res.ok;
    }
    if (process.env.SENDGRID_API_KEY) {
      const res = await fetch('https://api.sendgrid.com/v3/mail/send', {
        method: 'POST',
        headers: { Authorization: `Bearer ${process.env.SENDGRID_API_KEY}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({
          personalizations: [{ to: [{ email }] }],
          from: { email: process.env.MAIL_FROM || 'noreply@example.com' },
          subject,
          content: [{ type: 'text/plain', value: text }],
        }),
        signal: AbortSignal.timeout(15000),
      });
      return res.ok;
    }
  } catch (e) {
    console.error('[email] provider error:', e.message);
  }
  return false;
}

function isProviderConfigured() {
  return Boolean(process.env.RESEND_API_KEY || process.env.SENDGRID_API_KEY);
}

/* ---------------- Mobile catalogue + pricing ---------------- */

function tokens(value) {
  return String(value || '').toLowerCase().replaceAll('+', ' plus ')
    .replace(/([a-z])(\d)/g, '$1 $2').replace(/(\d)([a-z])/g, '$1 $2')
    .replace(/[^a-z0-9]+/g, ' ').trim().split(/\s+/).filter(Boolean);
}

function capacityMegabytes(value) {
  const match = String(value || '').trim().match(/^(\d+(?:\.\d+)?)\s*(kb|mb|gb|tb)?$/i);
  if (!match) return null;
  const amount = Number(match[1]);
  const unit = (match[2] || 'gb').toLowerCase();
  const factor = { kb: 1 / 1024, mb: 1, gb: 1024, tb: 1024 * 1024 }[unit];
  const result = amount * factor;
  return Number.isFinite(result) && result >= 0 ? result : null;
}

function findMobile(model, storage, ram) {
  const q = tokens(model);
  if (!q.length) return null;
  const rawStorage = String(storage || '').trim();
  const requestedStorage = rawStorage ? capacityMegabytes(rawStorage) : null;
  if (rawStorage && requestedStorage == null) return null;
  const rawRam = String(ram || '').trim();
  const requestedRam = rawRam ? capacityMegabytes(rawRam) : null;
  if (rawRam && requestedRam == null) return null;
  const rows = db.prepare('SELECT * FROM mobiles').all();
  let best = null;
  let ambiguous = false;
  for (const row of rows) {
    const nameTokens = tokens(`${row.brand} ${row.model}`);
    const slugTokens = tokens(row.model);
    const haystack = new Set(nameTokens);
    if (!q.every((t) => haystack.has(t) || (t.length > 1 && slugTokens.some((s) => s.includes(t))))) continue;
    const rowStorage = capacityMegabytes(row.storage);
    if (requestedStorage != null && rowStorage !== requestedStorage) continue;
    const rowRam = capacityMegabytes(row.ram);
    // Blank RAM is legacy/unspecified data; an exact RAM variant always outranks it.
    if (requestedRam != null && row.ram && rowRam !== requestedRam) continue;
    const extra = nameTokens.filter((t) => !q.includes(t)).length;
    const storageExact = requestedStorage != null && rowStorage === requestedStorage;
    const ramExact = requestedRam != null && rowRam === requestedRam;
    const score = extra + (storageExact ? -2 : 0) + (ramExact ? -2 : 0);
    if (!best || score < best.score) {
      best = { row, score };
      ambiguous = false;
    } else if (score === best.score) {
      ambiguous = true;
    }
  }
  return best && !ambiguous ? best.row : null;
}

/* ---------------- IMEI lookup ---------------- */

function isValidImei(imei) {
  if (!/^\d{15}$/.test(imei)) return false;
  const sum = [...imei].reverse().reduce((total, char, index) => {
    let digit = Number(char);
    if (index % 2 === 1) { digit *= 2; if (digit > 9) digit -= 9; }
    return total + digit;
  }, 0);
  return sum % 10 === 0;
}

function normalizeModel(value) {
  return String(value || '').toLowerCase().replace(/[^a-z0-9]+/g, '');
}

async function lookupImeiModel(imei, detectedModel, detectedManufacturer) {
  const key = process.env.IMEICHECK_API_KEY || '';
  if (!key) throw new Error('IMEI lookup is not configured on the server');
  const endpoint = process.env.IMEICHECK_ENDPOINT || 'https://alpha.imeicheck.com/api/free_with_key/modelBrandName';
  const url = new URL(endpoint);
  url.searchParams.set('key', key);
  url.searchParams.set('imei', imei);
  url.searchParams.set('format', 'json');
  const response = await fetch(url, { signal: AbortSignal.timeout(15000) });
  if (!response.ok) throw new Error(`IMEI provider HTTP ${response.status}`);
  const data = await response.json();
  const brand = String(data?.object?.brand || data?.brand || '');
  const modelCode = String(data?.object?.model || data?.model || '');
  const modelName = String(data?.object?.name || data?.name || '');
  const device = normalizeModel(detectedModel);
  const providerModels = [modelCode, modelName].map(normalizeModel).filter((value) => value.length >= 4);
  if (!device || !providerModels.length) return 'unknown';
  const modelMatches = providerModels.some((candidate) => candidate === device);
  const detectedBrand = normalizeModel(detectedManufacturer);
  const providerBrand = normalizeModel(brand);
  const brandMatches = !detectedBrand || !providerBrand || detectedBrand === providerBrand ||
    detectedBrand.includes(providerBrand) || providerBrand.includes(detectedBrand);
  return modelMatches && brandMatches ? 'match' : 'mismatch';
}

/* ---------------- HTTP helpers ---------------- */

function json(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Headers': 'content-type, authorization',
    'Access-Control-Allow-Methods': 'GET,POST,OPTIONS',
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
    'Referrer-Policy': 'no-referrer',
  });
  res.end(body);
}

async function readJson(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    let rejected = false;
    const chunks = [];
    req.on('data', (c) => {
      if (rejected) return;
      size += c.length;
      if (size > 32 * 1024) {
        rejected = true;
        chunks.length = 0;
        reject(Object.assign(new Error('Request body too large'), { statusCode: 413 }));
        return;
      }
      chunks.push(c);
    });
    req.on('end', () => {
      if (rejected) return;
      try {
        const parsed = chunks.length ? JSON.parse(Buffer.concat(chunks).toString('utf8')) : {};
        if (parsed == null || typeof parsed !== 'object' || Array.isArray(parsed)) {
          reject(Object.assign(new Error('Expected a JSON object'), { statusCode: 400 }));
          return;
        }
        resolve(parsed);
      } catch {
        reject(Object.assign(new Error('Invalid JSON'), { statusCode: 400 }));
      }
    });
    req.on('error', (error) => { if (!rejected) reject(error); });
  });
}

function clientIp(req) {
  const socketIp = req.socket.remoteAddress || 'unknown';
  if (process.env.TRUST_PROXY !== 'true') return socketIp;
  const forwarded = String(req.headers['x-forwarded-for'] || '')
    .split(',').map((value) => value.trim()).filter(Boolean);
  return forwarded.at(-1) || socketIp;
}

function authUser(req) {
  const h = req.headers['authorization'] || '';
  if (!h.startsWith('Bearer ')) return null;
  const claims = verifyToken(h.slice(7));
  if (!claims) return null;
  const row = db.prepare('SELECT id, phone, email, blocked, token_version, created_at, last_login FROM users WHERE id = ?').get(claims.sub);
  if (!row || row.blocked) return null;
  if ((row.token_version ?? 1) !== (claims.tv ?? 1)) return null;
  return row;
}

function cleanText(value, max) {
  return typeof value === 'string' ? value.replace(/[\u0000-\u001f]/g, '').trim().slice(0, max) : '';
}

const server = http.createServer(async (req, res) => {
  try {
    if (req.method === 'OPTIONS') return json(res, 204, {});

    let url;
    try {
      // Host is untrusted and is not needed to route origin-form requests.
      url = new URL(req.url || '/', 'http://localhost');
    } catch {
      return json(res, 400, { message: 'Invalid request target' });
    }
    const route = `${req.method} ${url.pathname}`;

    if (url.pathname.startsWith('/admin')) {
      const handled = await admin.handle(req, res, url);
      if (handled !== false) return;
    }
    if (route === 'GET /health') {
      return json(res, 200, { ok: true, service: 'phone-doctor', devMode: DEV_MODE, time: Date.now() });
    }

    if (route === 'GET /api/models') {
      const user = authUser(req);
      if (!user && !DEV_MODE) return json(res, 401, { message: 'Unauthorized' });
      const q = cleanText(url.searchParams.get('q') || '', 80).toLowerCase();
      const rows = db.prepare('SELECT brand, model, storage, ram, launch_year, current_price FROM mobiles ORDER BY brand, model').all();
      const filtered = q ? rows.filter((r) => `${r.brand} ${r.model} ${r.storage} ${r.ram}`.toLowerCase().includes(q)) : rows;
      return json(res, 200, { items: filtered.slice(0, 50) });
    }

    if (route === 'GET /api/price') {
      const user = authUser(req);
      if (!user && !DEV_MODE) return json(res, 401, { message: 'Sign in to get a price' });
      const caller = user?.id || clientIp(req);
      if (!rateLimit(`price:${caller}`, 60, 60 * 60 * 1000)) {
        return json(res, 429, { message: 'Too many price requests. Try again later.' });
      }
      const model = cleanText(url.searchParams.get('model'), 120);
      const storage = cleanText(url.searchParams.get('storage'), 20);
      const ram = cleanText(url.searchParams.get('ram'), 20);
      if (!model) return json(res, 400, { message: 'Enter a device model' });
      const mobile = findMobile(model, storage, ram);
      if (!mobile) return json(res, 404, { message: 'Model not found in our catalogue' });
      return json(res, 200, {
        model: mobile.model,
        brand: mobile.brand,
        storage: mobile.storage || null,
        ram: mobile.ram || null,
        launchYear: mobile.launch_year,
        currentPrice: mobile.current_price,
        updatedAt: mobile.updated_at || null,
      });
    }

    if (route === 'POST /api/imei/lookup') {
      const user = authUser(req);
      if (!user && !DEV_MODE) return json(res, 401, { message: 'Unauthorized' });
      const { imei, detectedModel, detectedManufacturer } = await readJson(req);
      if (!isValidImei(String(imei || ''))) return json(res, 400, { message: 'Enter a valid 15-digit IMEI' });
      if (typeof detectedModel !== 'string' || !detectedModel.trim()) {
        return json(res, 400, { message: 'Detected phone model is required for comparison' });
      }
      if (!rateLimit(`imei:${user?.id || clientIp(req)}`, 12, 60 * 60 * 1000)) {
        return json(res, 429, { message: 'Too many IMEI checks. Try again later.' });
      }
      try {
        const modelMatch = await lookupImeiModel(
          String(imei), cleanText(detectedModel, 120), cleanText(detectedManufacturer, 80),
        );
        // Do not store or log the entered IMEI or the provider's raw response.
        return json(res, 200, { modelMatch });
      } catch {
        console.error('[imei] provider lookup failed');
        return json(res, 502, { message: 'IMEI model lookup unavailable' });
      }
    }

    if (route === 'POST /api/auth/request-otp') {
      const body = await readJson(req);
      const phone = normalizePhone(body.phone);
      const email = normalizeEmail(body.email);
      if (!phone) return json(res, 400, { message: 'Enter a valid mobile number' });
      if (!email) return json(res, 400, { message: 'Enter a valid email address (disposable emails are not allowed)' });

      const ip = clientIp(req);
      if (!rateLimit(`otp:email:${email}`, 5, 60 * 60 * 1000)) {
        return json(res, 429, { message: 'Too many OTP requests for this email. Try again later.' });
      }
      if (!rateLimit(`otp:phone:${phone}`, 5, 60 * 60 * 1000)) {
        return json(res, 429, { message: 'Too many OTP requests for this number. Try again later.' });
      }
      if (!rateLimit(`otp:ip:${ip}`, 20, 60 * 60 * 1000)) {
        return json(res, 429, { message: 'Too many requests from this network.' });
      }
      const existing = db.prepare('SELECT sent_at FROM otps WHERE email = ?').get(email);
      if (existing && Date.now() - existing.sent_at < 30 * 1000) {
        return json(res, 429, { message: 'Please wait a few seconds before requesting another OTP.' });
      }
      if (!DEV_MODE && !isProviderConfigured()) {
        return json(res, 503, { message: 'Email delivery is not configured on the server' });
      }

      const otp = String(crypto.randomInt(100000, 1000000));
      const now = Date.now();
      db.prepare('DELETE FROM otps WHERE expires_at < ?').run(now);
      db.prepare(`INSERT INTO otps (email, phone, hash, expires_at, attempts, sent_at)
        VALUES (?, ?, ?, ?, 0, ?)
        ON CONFLICT(email) DO UPDATE SET phone=excluded.phone, hash=excluded.hash,
          expires_at=excluded.expires_at, attempts=0, sent_at=excluded.sent_at`)
        .run(email, phone, hashOtp(email, otp), now + 5 * 60 * 1000, now);
      const sent = await sendEmail(email, otp);
      if (!isProviderConfigured()) console.log(`[otp] ${email} -> ${otp} (dev mode)`);
      return json(res, 200, {
        sent: isProviderConfigured() ? sent : true,
        devOtp: DEV_MODE && !isProviderConfigured() ? otp : undefined,
        message: isProviderConfigured() && !sent ? 'Could not send email. Try again.' : 'OTP sent to email',
      });
    }

    if (route === 'POST /api/auth/verify-otp') {
      const body = await readJson(req);
      const phone = normalizePhone(body.phone);
      const email = normalizeEmail(body.email);
      const otp = typeof body.otp === 'string' ? body.otp.trim() : '';
      if (!phone) return json(res, 400, { message: 'Enter a valid mobile number' });
      if (!email) return json(res, 400, { message: 'Enter a valid email address' });
      if (!/^\d{6}$/.test(otp)) return json(res, 400, { message: 'Enter the 6-digit code' });
      if (!rateLimit(`verify:email:${email}`, 10, 15 * 60 * 1000) || !rateLimit(`verify:ip:${clientIp(req)}`, 40, 15 * 60 * 1000)) {
        return json(res, 429, { message: 'Too many attempts. Try again later.' });
      }
      const row = db.prepare('SELECT * FROM otps WHERE email = ?').get(email);
      if (!row || row.phone !== phone) return json(res, 400, { message: 'Request a new OTP' });
      if (row.expires_at < Date.now()) {
        db.prepare('DELETE FROM otps WHERE email = ?').run(email);
        return json(res, 400, { message: 'OTP expired. Request a new one.' });
      }
      if (row.attempts >= 5) {
        db.prepare('DELETE FROM otps WHERE email = ?').run(email);
        return json(res, 429, { message: 'Too many wrong attempts. Request a new OTP.' });
      }
      const given = hashOtp(email, otp);
      const ok = crypto.timingSafeEqual(Buffer.from(given), Buffer.from(row.hash));
      if (!ok) {
        db.prepare('UPDATE otps SET attempts = attempts + 1 WHERE email = ?').run(email);
        return json(res, 400, { message: 'Incorrect OTP' });
      }
      db.prepare('DELETE FROM otps WHERE email = ?').run(email);
      const now = Date.now();
      const byEmail = db.prepare('SELECT * FROM users WHERE email = ?').get(email);
      const byPhone = db.prepare('SELECT * FROM users WHERE phone = ?').get(phone);
      if (byEmail && byPhone && byEmail.id !== byPhone.id) {
        return json(res, 409, { message: 'This email and mobile number belong to different accounts' });
      }
      if (byEmail && byEmail.phone !== phone && byEmail.phone) {
        return json(res, 409, { message: 'This email is already registered with a different mobile number' });
      }
      if (byPhone && byPhone.email !== email) {
        return json(res, 409, { message: 'This mobile number requires account recovery before a new email can be attached' });
      }
      let user = byEmail || byPhone;
      if (user?.blocked) return json(res, 403, { message: 'This account is blocked' });
      if (!user) {
        db.prepare('INSERT INTO users (phone, email, created_at) VALUES (?, ?, ?)').run(phone, email, now);
        user = db.prepare('SELECT * FROM users WHERE email = ?').get(email);
      } else {
        db.prepare('UPDATE users SET phone = ?, email = ?, last_login = ? WHERE id = ?').run(phone, email, now, user.id);
        user = db.prepare('SELECT * FROM users WHERE id = ?').get(user.id);
      }
      return json(res, 200, {
        token: signToken(user),
        user: { id: user.id, phone: user.phone, email: user.email },
      });
    }

    if (route === 'GET /api/me') {
      const user = authUser(req);
      if (!user) return json(res, 401, { message: 'Unauthorized' });
      return json(res, 200, { id: user.id, phone: user.phone, email: user.email, createdAt: user.created_at });
    }

    return json(res, 404, { message: 'Not found' });
  } catch (e) {
    const status = Number(e.statusCode) || 500;
    if (status >= 500) console.error('[error]', e.message);
    if (res.headersSent) return res.end();
    return json(res, status, { message: status >= 500 ? 'Server error' : e.message });
  }
});

server.on('clientError', (_error, socket) => {
  if (socket.writable) socket.end('HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n');
});

server.listen(PORT, HOST, () => {
  console.log(`Phone Doctor server on http://${HOST}:${PORT}`);
  console.log(`OTP dev mode: ${DEV_MODE ? 'ON' : 'OFF'} · email provider: ${isProviderConfigured() ? 'configured' : 'not configured'}`);
});
