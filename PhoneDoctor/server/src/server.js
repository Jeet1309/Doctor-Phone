import http from 'node:http';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { DatabaseSync } from 'node:sqlite';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');
const DATA_DIR = process.env.DATA_DIR || path.join(ROOT, 'data');
fs.mkdirSync(DATA_DIR, { recursive: true });

const PORT = Number(process.env.PORT || 8080);
const HOST = process.env.HOST || '0.0.0.0';

const db = new DatabaseSync(path.join(DATA_DIR, 'app.db'));
db.exec(`
  PRAGMA journal_mode = WAL;
  CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    phone TEXT NOT NULL UNIQUE,
    created_at INTEGER NOT NULL,
    last_login INTEGER
  );
  CREATE TABLE IF NOT EXISTS otps (
    phone TEXT PRIMARY KEY,
    hash TEXT NOT NULL,
    expires_at INTEGER NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    sent_at INTEGER NOT NULL
  );
`);

const secretFile = path.join(DATA_DIR, 'jwt-secret.txt');
if (!fs.existsSync(secretFile)) {
  fs.writeFileSync(secretFile, crypto.randomBytes(48).toString('hex'), { mode: 0o600 });
}
const JWT_SECRET = process.env.JWT_SECRET || fs.readFileSync(secretFile, 'utf8').trim();
const TOKEN_TTL_MS = 30 * 24 * 60 * 60 * 1000;

const DEV_MODE = String(process.env.OTP_DEV_MODE || 'true') !== 'false';

function b64url(buf) {
  return Buffer.from(buf).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function signToken(user) {
  const header = b64url(JSON.stringify({ alg: 'HS256', typ: 'JWT' }));
  const payload = b64url(JSON.stringify({
    sub: user.id,
    phone: user.phone,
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

const hashOtp = (phone, otp) => crypto.createHash('sha256').update(`${phone}:${otp}:${JWT_SECRET}`).digest('hex');

const buckets = new Map();
function rateLimit(key, limit, windowMs) {
  const now = Date.now();
  const arr = (buckets.get(key) || []).filter((t) => now - t < windowMs);
  if (arr.length >= limit) return false;
  arr.push(now);
  buckets.set(key, arr);
  return true;
}

async function sendSms(phone, otp) {
  const msg = `Your Phone Doctor verification code is ${otp}. Valid for 5 minutes.`;
  try {
    if (process.env.MSG91_AUTHKEY && process.env.MSG91_SENDER) {
      const res = await fetch('https://control.msg91.com/api/v5/flow/', {
        method: 'POST',
        headers: {
          authkey: process.env.MSG91_AUTHKEY,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          template_id: process.env.MSG91_TEMPLATE_ID,
          recipients: [{ mobiles: phone.replace('+', ''), otp }],
        }),
      });
      return res.ok;
    }
    if (process.env.FAST2SMS_KEY) {
      const digits = phone.replace('+', '');
      const url = `https://www.fast2sms.com/dev/bulkV2?authorization=${encodeURIComponent(process.env.FAST2SMS_KEY)}&route=otp&variables_values=${otp}&flash=0&numbers=${encodeURIComponent(digits.slice(-10))}`;
      const res = await fetch(url);
      return res.ok;
    }
    if (process.env.TWILIO_ACCOUNT_SID && process.env.TWILIO_AUTH_TOKEN && process.env.TWILIO_FROM) {
      const body = new URLSearchParams({ To: phone, From: process.env.TWILIO_FROM, Body: msg });
      const res = await fetch(`https://api.twilio.com/2010-04-01/Accounts/${process.env.TWILIO_ACCOUNT_SID}/Messages.json`, {
        method: 'POST',
        headers: {
          Authorization: 'Basic ' + Buffer.from(`${process.env.TWILIO_ACCOUNT_SID}:${process.env.TWILIO_AUTH_TOKEN}`).toString('base64'),
          'Content-Type': 'application/x-www-form-urlencoded',
        },
        body,
      });
      return res.ok;
    }
  } catch (e) {
    console.error('[sms] provider error:', e.message);
  }
  return false;
}

function json(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Headers': 'content-type, authorization',
    'Access-Control-Allow-Methods': 'GET,POST,OPTIONS',
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

async function readJson(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', (c) => {
      size += c.length;
      if (size > 64 * 1024) {
        reject(new Error('body too large'));
        req.destroy();
        return;
      }
      chunks.push(c);
    });
    req.on('end', () => {
      try {
        resolve(chunks.length ? JSON.parse(Buffer.concat(chunks).toString('utf8')) : {});
      } catch {
        reject(new Error('invalid json'));
      }
    });
    req.on('error', reject);
  });
}

function clientIp(req) {
  return (req.headers['x-forwarded-for'] || '').split(',')[0].trim() || req.socket.remoteAddress || 'unknown';
}

function authUser(req) {
  const h = req.headers['authorization'] || '';
  if (!h.startsWith('Bearer ')) return null;
  const claims = verifyToken(h.slice(7));
  if (!claims) return null;
  return db.prepare('SELECT id, phone, created_at, last_login FROM users WHERE id = ?').get(claims.sub) || null;
}

const server = http.createServer(async (req, res) => {
  if (req.method === 'OPTIONS') return json(res, 204, {});

  const url = new URL(req.url, `http://${req.headers.host || 'localhost'}`);
  const route = `${req.method} ${url.pathname}`;

  try {
    if (route === 'GET /health') {
      return json(res, 200, { ok: true, service: 'phone-doctor-auth', devMode: DEV_MODE, time: Date.now() });
    }

    if (route === 'POST /api/auth/request-otp') {
      const { phone } = await readJson(req);
      const normalized = normalizePhone(phone);
      if (!normalized) return json(res, 400, { message: 'Enter a valid mobile number' });

      if (!rateLimit(`phone:${normalized}`, 5, 60 * 60 * 1000)) {
        return json(res, 429, { message: 'Too many OTP requests. Try again later.' });
      }
      if (!rateLimit(`ip:${clientIp(req)}`, 25, 60 * 60 * 1000)) {
        return json(res, 429, { message: 'Too many requests from this network.' });
      }

      const existing = db.prepare('SELECT sent_at FROM otps WHERE phone = ?').get(normalized);
      if (existing && Date.now() - existing.sent_at < 25 * 1000) {
        return json(res, 429, { message: 'Please wait a few seconds before requesting another OTP.' });
      }

      const otp = String(crypto.randomInt(100000, 1000000));
      const now = Date.now();
      db.prepare(`
        INSERT INTO otps (phone, hash, expires_at, attempts, sent_at)
        VALUES (?, ?, ?, 0, ?)
        ON CONFLICT(phone) DO UPDATE SET hash=excluded.hash, expires_at=excluded.expires_at, attempts=0, sent_at=excluded.sent_at
      `).run(normalized, hashOtp(normalized, otp), now + 5 * 60 * 1000, now);

      const sent = await sendSms(normalized, otp);
      const providerConfigured = Boolean(
        (process.env.MSG91_AUTHKEY && process.env.MSG91_SENDER) ||
        process.env.FAST2SMS_KEY ||
        (process.env.TWILIO_ACCOUNT_SID && process.env.TWILIO_AUTH_TOKEN && process.env.TWILIO_FROM)
      );

      if (!providerConfigured) {
        console.log(`[otp] ${normalized} -> ${otp} (dev mode, no SMS provider configured)`);
      }

      return json(res, 200, {
        sent: providerConfigured ? sent : true,
        devOtp: DEV_MODE && !providerConfigured ? otp : undefined,
        message: providerConfigured && !sent ? 'Could not send SMS. Try again.' : 'OTP sent',
      });
    }

    if (route === 'POST /api/auth/verify-otp') {
      const { phone, otp } = await readJson(req);
      const normalized = normalizePhone(phone);
      if (!normalized) return json(res, 400, { message: 'Enter a valid mobile number' });
      if (typeof otp !== 'string' || !/^\d{6}$/.test(otp.trim())) {
        return json(res, 400, { message: 'Enter the 6-digit code' });
      }

      if (!rateLimit(`verify:${normalized}`, 10, 15 * 60 * 1000)) {
        return json(res, 429, { message: 'Too many attempts. Try again later.' });
      }

      const row = db.prepare('SELECT * FROM otps WHERE phone = ?').get(normalized);
      if (!row) return json(res, 400, { message: 'Request a new OTP' });
      if (row.expires_at < Date.now()) {
        db.prepare('DELETE FROM otps WHERE phone = ?').run(normalized);
        return json(res, 400, { message: 'OTP expired. Request a new one.' });
      }
      if (row.attempts >= 5) {
        db.prepare('DELETE FROM otps WHERE phone = ?').run(normalized);
        return json(res, 429, { message: 'Too many wrong attempts. Request a new OTP.' });
      }

      const given = hashOtp(normalized, otp.trim());
      const ok = crypto.timingSafeEqual(Buffer.from(given), Buffer.from(row.hash));
      if (!ok) {
        db.prepare('UPDATE otps SET attempts = attempts + 1 WHERE phone = ?').run(normalized);
        return json(res, 400, { message: 'Incorrect OTP' });
      }

      db.prepare('DELETE FROM otps WHERE phone = ?').run(normalized);
      const now = Date.now();
      let user = db.prepare('SELECT id, phone, created_at, last_login FROM users WHERE phone = ?').get(normalized);
      if (!user) {
        db.prepare('INSERT INTO users (phone, created_at) VALUES (?, ?)').run(normalized, now);
        user = db.prepare('SELECT id, phone, created_at, last_login FROM users WHERE phone = ?').get(normalized);
      } else {
        db.prepare('UPDATE users SET last_login = ? WHERE id = ?').run(now, user.id);
      }

      return json(res, 200, {
        token: signToken(user),
        user: { id: user.id, phone: user.phone },
      });
    }

    if (route === 'GET /api/me') {
      const user = authUser(req);
      if (!user) return json(res, 401, { message: 'Unauthorized' });
      return json(res, 200, { id: user.id, phone: user.phone, createdAt: user.created_at });
    }

    return json(res, 404, { message: 'Not found' });
  } catch (e) {
    console.error('[error]', e);
    return json(res, 500, { message: 'Server error' });
  }
});

server.listen(PORT, HOST, () => {
  console.log(`Phone Doctor auth server on http://${HOST}:${PORT}`);
  console.log(`Dev OTP mode: ${DEV_MODE ? 'ON (OTP printed in console / returned when no SMS provider)' : 'OFF'}`);
});
