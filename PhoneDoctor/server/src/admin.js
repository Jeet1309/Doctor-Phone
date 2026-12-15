import crypto from 'node:crypto';

/**
 * Admin portal (server-rendered HTML, no frameworks).
 * Security: scrypt password hashes, expiring in-memory sessions, CSRF tokens,
 * RBAC roles (superadmin/manager/viewer), audit log, rate-limited login.
 */

const ROLES = ['superadmin', 'manager', 'viewer'];
const MAX_CATALOGUE_PRICE = 2_147_483_647;
const SESSION_TTL_MS = Number(process.env.ADMIN_SESSION_TTL_MS || 12 * 60 * 60 * 1000);

function scryptHash(password) {
  const salt = crypto.randomBytes(16);
  const hash = crypto.scryptSync(password, salt, 64, { N: 16384, r: 8, p: 1 });
  return `scrypt$${salt.toString('hex')}$${hash.toString('hex')}`;
}

function verifyPassword(password, stored) {
  const parts = String(stored || '').split('$');
  if (parts.length !== 3 || parts[0] !== 'scrypt') return false;
  const salt = Buffer.from(parts[1], 'hex');
  const hash = Buffer.from(parts[2], 'hex');
  const candidate = crypto.scryptSync(password, salt, 64, { N: 16384, r: 8, p: 1 });
  return candidate.length === hash.length && crypto.timingSafeEqual(candidate, hash);
}

function escapeHtml(value) {
  return String(value ?? '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
  }[c]));
}

function money(value) {
  return Number(value || 0).toLocaleString('en-IN');
}

function parseCookies(header) {
  const out = {};
  for (const part of String(header || '').split(';')) {
    const at = part.indexOf('=');
    if (at < 0) continue;
    try {
      out[part.slice(0, at).trim()] = decodeURIComponent(part.slice(at + 1).trim());
    } catch {
      // Malformed cookies are unauthenticated input, not a server error.
    }
  }
  return out;
}

function sha256(value) {
  return crypto.createHash('sha256').update(String(value)).digest('hex');
}

export function registerAdmin({ app, db, clientIp, rateLimit, json, readJson, ROOT }) {
  const state = {
    sessions: new Map(), // sid -> {adminId, tokenVersion, expiresAt, csrf, ip}
  };
  const secureCookies = process.env.NODE_ENV === 'production' || process.env.FORCE_SECURE_COOKIES === 'true';
  const cookieFlags = `HttpOnly; Path=/; SameSite=Lax${secureCookies ? '; Secure' : ''}`;

  function bounded(value, max) {
    const text = String(value ?? '');
    return text ? text.slice(0, max) : null;
  }

  function audit(adminRow, action, target, detail, ip) {
    const safeDetail = JSON.stringify(detail ?? {}).slice(0, 4096);
    db.prepare(`INSERT INTO admin_audit (admin_id, admin_email, action, target, detail, ip, created_at)
      VALUES (?, ?, ?, ?, ?, ?, ?)`)
      .run(adminRow?.id ?? null, bounded(adminRow?.email, 254), bounded(action, 100), bounded(target, 200),
        safeDetail, bounded(ip, 100), Date.now());
  }

  function ensureBootstrapAdmin() {
    const any = db.prepare('SELECT id FROM admins LIMIT 1').get();
    if (any) return;
    const email = (process.env.ADMIN_BOOTSTRAP_EMAIL || '').trim().toLowerCase();
    const password = process.env.ADMIN_BOOTSTRAP_PASSWORD || '';
    if (!email || !password) {
      console.error('[admin] No admins exist. Set ADMIN_BOOTSTRAP_EMAIL and ADMIN_BOOTSTRAP_PASSWORD to create the first superadmin.');
      return;
    }
    db.prepare('INSERT INTO admins (email, password_hash, role, enabled, token_version, created_at) VALUES (?, ?, ?, 1, 1, ?)')
      .run(email, scryptHash(password), 'superadmin', Date.now());
    console.log(`[admin] Bootstrap superadmin created: ${email}`);
  }

  function createSession(admin, ip) {
    const sid = crypto.randomBytes(24).toString('hex');
    const csrf = crypto.randomBytes(16).toString('hex');
    state.sessions.set(sid, {
      adminId: admin.id,
      tokenVersion: admin.token_version,
      expiresAt: Date.now() + SESSION_TTL_MS,
      csrf,
      ip,
    });
    return { sid, csrf };
  }

  function currentAdmin(req) {
    const sid = parseCookies(req.headers.cookie).pd_admin;
    if (!sid) return null;
    const session = state.sessions.get(sid);
    if (!session || session.expiresAt < Date.now()) { state.sessions.delete(sid); return null; }
    const admin = db.prepare('SELECT id, email, role, enabled, token_version FROM admins WHERE id = ?').get(session.adminId);
    if (!admin || !admin.enabled || admin.token_version !== session.tokenVersion) {
      state.sessions.delete(sid);
      return null;
    }
    session.expiresAt = Date.now() + SESSION_TTL_MS;
    return { admin, sid, csrf: session.csrf };
  }

  function sendHtml(res, status, html, headers = {}) {
    res.writeHead(status, {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
      'Referrer-Policy': 'no-referrer',
      'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; base-uri 'none'",
      ...headers,
    });
    res.end(html);
  }

  function redirect(res, location, headers = {}) {
    res.writeHead(303, { Location: location, ...headers });
    res.end();
  }

  function layout(title, body, notice = null, error = null) {
    return `<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${escapeHtml(title)} · Phone Doctor Admin</title>
<style>
:root{--bg:#f2f4f6;--card:#fff;--ink:#171d22;--sub:#5c7a8a;--blue:#537f94;--green:#329a73;--red:#d85c62;--line:#d9e0e5}
*{box-sizing:border-box}body{margin:0;font:15px/1.5 system-ui,Segoe UI,sans-serif;background:var(--bg);color:var(--ink)}
header{display:flex;gap:16px;align-items:center;padding:12px 20px;background:var(--card);border-bottom:1px solid var(--line)}
header a{color:var(--blue);text-decoration:none;margin-right:12px}
main{max-width:1080px;margin:20px auto;padding:0 16px}
.card{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:16px;margin-bottom:14px}
table{width:100%;border-collapse:collapse}th,td{text-align:left;padding:8px;border-bottom:1px solid var(--line);font-size:14px;vertical-align:top}
input,select,textarea{padding:8px;border:1px solid var(--line);border-radius:8px;font:inherit;width:100%}
button,.btn{padding:8px 14px;border-radius:10px;border:1px solid var(--blue);background:var(--blue);color:#fff;cursor:pointer;text-decoration:none;display:inline-block;font:inherit}
.btn.secondary{background:#fff;color:var(--blue)}
.btn.danger{background:var(--red);border-color:var(--red)}
.inline{display:inline}
.notice{background:#e5f2ed;border:1px solid var(--green);border-radius:10px;padding:10px;margin-bottom:12px}
.error{background:#fbe9ea;border:1px solid var(--red);border-radius:10px;padding:10px;margin-bottom:12px}
.badge{display:inline-block;padding:2px 10px;border-radius:50px;font-size:12px;background:#e9edf0;color:var(--sub)}
.badge.ok{background:#e5f2ed;color:var(--green)}.badge.bad{background:#fbe9ea;color:var(--red)}
form.rowform{display:flex;gap:8px;flex-wrap:wrap;align-items:end}
form.rowform label{display:block;font-size:12px;color:var(--sub)}
form.rowform .field{min-width:140px}
</style></head><body>
<header><strong>Phone Doctor Admin</strong>
<a href="/admin">Dashboard</a><a href="/admin/users">Users</a><a href="/admin/mobiles">Mobiles</a>
<a href="/admin/audit">Audit</a><a href="/admin/admins">Admins</a>
<form method="post" action="/admin/logout" class="inline"><input type="hidden" name="_csrf" value="__CSRF__"><button class="btn secondary" type="submit">Logout</button></form>
</header><main>
${notice ? `<div class="notice">${escapeHtml(notice)}</div>` : ''}
${error ? `<div class="error">${escapeHtml(error)}</div>` : ''}
${body}
</main></body></html>`;
  }

  function withCsrf(html, csrf) {
    return html.replace('__CSRF__', csrf);
  }

  function requireRole(ctx, roles) {
    return roles.includes(ctx.admin.role);
  }

  function deny(res, message) {
    return sendHtml(res, 403, layout('Forbidden', `<div class="error">${escapeHtml(message)}</div>`));
  }

  async function readForm(req) {
    return new Promise((resolve, reject) => {
      let size = 0;
      let rejected = false;
      const chunks = [];
      req.on('data', (c) => {
        if (rejected) return;
        size += c.length;
        if (size > 4 * 1024 * 1024) {
          rejected = true;
          chunks.length = 0;
          reject(Object.assign(new Error('Request body too large'), { statusCode: 413 }));
          return;
        }
        chunks.push(c);
      });
      req.on('end', () => {
        if (!rejected) resolve(new URLSearchParams(Buffer.concat(chunks).toString('utf8')));
      });
      req.on('error', (error) => { if (!rejected) reject(error); });
    });
  }

  function csvEscape(value) {
    const raw = String(value ?? '');
    const v = /^[\t\r]/.test(raw) || /^\s*[=+\-@]/.test(raw) ? `'${raw}` : raw;
    return /[",\r\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v;
  }

  function parseCsv(text) {
    const rows = [];
    let row = [];
    let field = '';
    let quoted = false;
    let closedQuote = false;
    const endField = () => { row.push(field); field = ''; closedQuote = false; };
    const endRow = () => { endField(); rows.push(row); row = []; };
    for (let index = 0; index < text.length; index++) {
      const char = text[index];
      if (quoted) {
        if (char === '"') {
          if (text[index + 1] === '"') { field += '"'; index++; }
          else { quoted = false; closedQuote = true; }
        } else field += char;
        continue;
      }
      if (closedQuote && char !== ',' && char !== '\r' && char !== '\n') {
        throw new Error('Unexpected character after quoted CSV field');
      }
      if (char === ',' ) endField();
      else if (char === '\r' || char === '\n') {
        if (char === '\r' && text[index + 1] === '\n') index++;
        endRow();
      } else if (char === '"') {
        if (field) throw new Error('Unexpected quote in CSV field');
        quoted = true;
      } else field += char;
    }
    if (quoted) throw new Error('Unclosed quoted CSV field');
    if (field || closedQuote || row.length) endRow();
    return rows.filter((cells) => cells.some((cell) => cell.trim()));
  }

  function normalizeAdminEmail(v) {
    const email = String(v || '').trim().toLowerCase();
    return email.length <= 254 && /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email) ? email : '';
  }

  /* ---------------- routes ---------------- */

  app.on('route', () => {}); // placeholder to keep linters happy

  async function handle(req, res, url) {
    const path = url.pathname;
    if (!path.startsWith('/admin')) return false;

    if (path === '/admin/login' && req.method === 'GET') {
      return sendHtml(res, 200, layout('Login', `
        <div class="card" style="max-width:420px">
          <h2>Admin login</h2>
          <form method="post" action="/admin/login">
            <label>Email</label><input name="email" type="email" required autocomplete="username">
            <label style="display:block;margin-top:8px">Password</label><input name="password" type="password" required autocomplete="current-password">
            <div style="margin-top:12px"><button type="submit">Sign in</button></div>
          </form>
        </div>`));
    }

    if (path === '/admin/login' && req.method === 'POST') {
      const form = await readForm(req);
      const email = normalizeAdminEmail(form.get('email'));
      const password = String(form.get('password') || '');
      const ip = clientIp(req);
      if (!rateLimit(`adminlogin:${ip}`, 10, 15 * 60 * 1000) || !rateLimit(`adminlogin:email:${email}`, 8, 15 * 60 * 1000)) {
        return sendHtml(res, 429, layout('Login', `<div class="error">Too many attempts. Try again later.</div>`));
      }
      if (!email || password.length > 1024) {
        return sendHtml(res, 401, layout('Login', `<div class="error">Invalid email or password</div>`));
      }
      const admin = db.prepare('SELECT * FROM admins WHERE email = ?').get(email);
      if (!admin || !admin.enabled || !verifyPassword(password, admin.password_hash)) {
        audit({ id: admin?.id ?? null, email }, 'admin.login.failed', 'admins', { email }, ip);
        return sendHtml(res, 401, layout('Login', `<div class="error">Invalid email or password</div>`));
      }
      const { sid } = createSession(admin, ip);
      db.prepare('UPDATE admins SET last_login = ? WHERE id = ?').run(Date.now(), admin.id);
      audit(admin, 'admin.login', 'admins', {}, ip);
      return redirect(res, '/admin', {
        'Set-Cookie': `pd_admin=${sid}; ${cookieFlags}; Max-Age=${SESSION_TTL_MS / 1000}`,
      });
    }

    const ctx = currentAdmin(req);
    if (!ctx) return redirect(res, '/admin/login');

    const ip = clientIp(req);
    const page = (title, body, flags = {}) => sendHtml(res, 200, withCsrf(layout(title, body, flags.notice, flags.error), ctx.csrf));
    const csrfField = `<input type="hidden" name="_csrf" value="${escapeHtml(ctx.csrf)}">`;

    if (req.method === 'POST') {
      const form = await readForm(req);
      // Re-check revocation after the asynchronous body read (TOCTOU guard).
      const refreshed = currentAdmin(req);
      if (!refreshed || refreshed.admin.role !== ctx.admin.role) return redirect(res, '/admin/login');
      if (form.get('_csrf') !== ctx.csrf) {
        return sendHtml(res, 403, layout('Forbidden', `<div class="error">Invalid CSRF token</div>`));
      }
      req._form = form;
    }

    if (path === '/admin/logout' && req.method === 'POST') {
      state.sessions.delete(ctx.sid);
      audit(ctx.admin, 'admin.logout', 'admins', {}, clientIp(req));
      return redirect(res, '/admin/login', { 'Set-Cookie': `pd_admin=; ${cookieFlags}; Max-Age=0` });
    }

    if (path === '/admin' && req.method === 'GET') {
      const counts = {
        users: db.prepare('SELECT COUNT(*) c FROM users').get().c,
        mobiles: db.prepare('SELECT COUNT(*) c FROM mobiles').get().c,
        admins: db.prepare('SELECT COUNT(*) c FROM admins WHERE enabled = 1').get().c,
        todayLogins: db.prepare(`SELECT COUNT(*) c FROM admin_audit WHERE action = 'admin.login' AND created_at > ?`).get(Date.now() - 24 * 3600 * 1000).c,
      };
      return page('Dashboard', `
        <div class="card"><h2>Overview</h2>
          <table><tr><th>Users</th><th>Mobiles</th><th>Active admins</th><th>Admin logins (24h)</th></tr>
          <tr><td>${counts.users}</td><td>${counts.mobiles}</td><td>${counts.admins}</td><td>${counts.todayLogins}</td></tr></table>
        </div>`);
    }

    /* ---- users ---- */
    if (path === '/admin/users' && req.method === 'GET') {
      if (!requireRole(ctx, ['superadmin', 'manager', 'viewer'])) return deny(res, 'Not allowed');
      const q = (url.searchParams.get('q') || '').trim().toLowerCase();
      const rows = db.prepare('SELECT id, phone, email, created_at, last_login, blocked FROM users ORDER BY created_at DESC LIMIT 500').all();
      const filtered = q ? rows.filter((r) => `${r.phone} ${r.email}`.toLowerCase().includes(q)) : rows;
      const body = `
        <div class="card">
          <h2>Users</h2>
          <form method="get" action="/admin/users" class="rowform">
            <div class="field"><label>Search phone/email</label><input name="q" value="${escapeHtml(q)}"></div>
            <button type="submit">Search</button>
          </form>
          ${requireRole(ctx, ['superadmin', 'manager']) ? `
          <details style="margin-top:10px"><summary>Add account manually</summary>
            <form method="post" action="/admin/users/create" class="rowform" style="margin-top:8px">
              ${csrfField}
              <div class="field"><label>Phone (+91…)</label><input name="phone" required></div>
              <div class="field"><label>Email</label><input name="email" type="email" required></div>
              <button type="submit">Create</button>
            </form>
          </details>` : ''}
          <table style="margin-top:10px">
            <tr><th>ID</th><th>Phone</th><th>Email</th><th>Status</th><th>Actions</th></tr>
            ${filtered.map((r) => `
              <tr>
                <td>${r.id}</td>
                <td>${escapeHtml(r.phone)}</td>
                <td>${escapeHtml(r.email || '—')}</td>
                <td>${r.blocked ? '<span class="badge bad">Blocked</span>' : '<span class="badge ok">Active</span>'}</td>
                <td>
                  <form method="post" action="/admin/users/${r.id}/update" class="inline rowform">
                    ${csrfField}
                    <input name="phone" value="${escapeHtml(r.phone)}" style="min-width:130px">
                    <input name="email" value="${escapeHtml(r.email || '')}" style="min-width:170px" type="email">
                    <button type="submit">Save</button>
                  </form>
                  ${requireRole(ctx, ['superadmin', 'manager']) ? `
                  <form method="post" action="/admin/users/${r.id}/block" class="inline">
                    ${csrfField}<input type="hidden" name="blocked" value="${r.blocked ? '0' : '1'}">
                    <button class="btn ${r.blocked ? 'secondary' : 'danger'}" type="submit">${r.blocked ? 'Unblock' : 'Block'}</button>
                  </form>
                  <form method="post" action="/admin/users/${r.id}/logout" class="inline">
                    ${csrfField}<button class="btn secondary" type="submit">Force logout</button>
                  </form>
                  <form method="post" action="/admin/users/${r.id}/delete" class="inline" onsubmit="return confirm('Delete this user?')">
                    ${csrfField}<button class="btn danger" type="submit">Delete</button>
                  </form>` : ''}
                </td>
              </tr>`).join('')}
          </table>
        </div>`;
      return page('Users', body);
    }

    if (path === '/admin/users/create' && req.method === 'POST') {
      if (!requireRole(ctx, ['superadmin', 'manager'])) return deny(res, 'Not allowed');
      const phone = String(req._form.get('phone') || '').trim();
      const email = String(req._form.get('email') || '').trim().toLowerCase();
      if (!/^\+\d{11,15}$/.test(phone) || email.length > 254 || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) {
        audit(ctx.admin, 'user.create.failed', 'users', { phone, email, reason: 'invalid' }, ip);
        return redirect(res, '/admin/users');
      }
      const dupPhone = db.prepare('SELECT id FROM users WHERE phone = ?').get(phone);
      const dupEmail = db.prepare('SELECT id FROM users WHERE email = ?').get(email);
      if (dupPhone || dupEmail) {
        audit(ctx.admin, 'user.create.failed', 'users', { phone, email, reason: 'duplicate' }, ip);
        return redirect(res, '/admin/users');
      }
      db.prepare('INSERT INTO users (phone, email, created_at) VALUES (?, ?, ?)').run(phone, email, Date.now());
      audit(ctx.admin, 'user.create', 'users', { phone, email }, ip);
      return redirect(res, '/admin/users');
    }

    const userMatch = path.match(/^\/admin\/users\/(\d+)\/(update|block|delete|logout)$/);
    if (userMatch && req.method === 'POST') {
      if (!requireRole(ctx, ['superadmin', 'manager'])) return deny(res, 'Not allowed');
      const id = Number(userMatch[1]);
      const action = userMatch[2];
      const user = db.prepare('SELECT * FROM users WHERE id = ?').get(id);
      if (!user) return redirect(res, '/admin/users');
      if (action === 'update') {
        const phone = String(req._form.get('phone') || '').trim();
        const email = String(req._form.get('email') || '').trim().toLowerCase();
        if (!/^\+\d{11,15}$/.test(phone) || email.length > 254 || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) return redirect(res, '/admin/users');
        const dup = db.prepare('SELECT id FROM users WHERE (phone = ? OR email = ?) AND id != ?').get(phone, email, id);
        if (dup) {
          audit(ctx.admin, 'user.update.failed', `users/${id}`, { phone, email, reason: 'duplicate' }, ip);
          return redirect(res, '/admin/users');
        }
        db.prepare('UPDATE users SET phone = ?, email = ? WHERE id = ?').run(phone, email, id);
        audit(ctx.admin, 'user.update', `users/${id}`, { before: { phone: user.phone, email: user.email }, after: { phone, email } }, ip);
      } else if (action === 'block') {
        const blocked = req._form.get('blocked') === '1' ? 1 : 0;
        db.prepare('UPDATE users SET blocked = ?, token_version = token_version + 1 WHERE id = ?').run(blocked, id);
        audit(ctx.admin, 'user.block', `users/${id}`, { blocked }, ip);
      } else if (action === 'logout') {
        db.prepare('UPDATE users SET token_version = token_version + 1 WHERE id = ?').run(id);
        audit(ctx.admin, 'user.force_logout', `users/${id}`, {}, ip);
      } else if (action === 'delete') {
        db.prepare('DELETE FROM users WHERE id = ?').run(id);
        audit(ctx.admin, 'user.delete', `users/${id}`, { before: { phone: user.phone, email: user.email } }, ip);
      }
      return redirect(res, '/admin/users');
    }

    /* ---- mobiles ---- */
    if (path === '/admin/mobiles' && req.method === 'GET') {
      if (!requireRole(ctx, ['superadmin', 'manager', 'viewer'])) return deny(res, 'Not allowed');
      const q = (url.searchParams.get('q') || '').trim().toLowerCase();
      const rows = db.prepare('SELECT * FROM mobiles ORDER BY brand, model LIMIT 1000').all();
      const filtered = q ? rows.filter((r) => `${r.brand} ${r.model} ${r.storage} ${r.ram}`.toLowerCase().includes(q)) : rows;
      const editable = requireRole(ctx, ['superadmin', 'manager']);
      const body = `
        <div class="card">
          <h2>Mobile catalogue</h2>
          <form method="get" action="/admin/mobiles" class="rowform">
            <div class="field"><label>Search</label><input name="q" value="${escapeHtml(q)}"></div>
            <button type="submit">Search</button>
            <a class="btn secondary" href="/admin/mobiles/export.csv">Export CSV</a>
          </form>
          ${editable ? `
          <details style="margin-top:10px"><summary>Add model</summary>
            <form method="post" action="/admin/mobiles/create" class="rowform" style="margin-top:8px">
              ${csrfField}
              <div class="field"><label>Brand</label><input name="brand" required></div>
              <div class="field"><label>Model</label><input name="model" required></div>
              <div class="field"><label>Storage</label><input name="storage" placeholder="128 GB"></div>
              <div class="field"><label>RAM</label><input name="ram" placeholder="8 GB"></div>
              <div class="field"><label>Launch year</label><input name="launchYear" type="number" min="2010" max="2030" required></div>
              <div class="field"><label>Current price ₹</label><input name="currentPrice" type="number" min="1000" required></div>
              <button type="submit">Add</button>
            </form>
          </details>
          <details style="margin-top:6px"><summary>Import CSV (brand,model,storage,ram,launchYear,currentPrice)</summary>
            <form method="post" action="/admin/mobiles/import" style="margin-top:8px">
              ${csrfField}
              <textarea name="csv" rows="6" placeholder="Apple,iPhone 13,128 GB,8 GB,2021,31000"></textarea>
              <div><label><input type="checkbox" name="replace" value="1" style="width:auto"> Replace entire catalogue</label></div>
              <div style="margin-top:8px"><button type="submit">Import</button></div>
            </form>
          </details>` : ''}
          <table style="margin-top:10px">
            <tr><th>Brand</th><th>Model</th><th>Storage</th><th>RAM</th><th>Year</th><th>Current ₹</th><th>Updated</th>${editable ? '<th>Actions</th>' : ''}</tr>
            ${filtered.map((r) => `
              <tr>
                <td>${escapeHtml(r.brand)}</td><td>${escapeHtml(r.model)}</td><td>${escapeHtml(r.storage)}</td><td>${escapeHtml(r.ram)}</td>
                <td>${r.launch_year}</td><td>${money(r.current_price)}</td>
                <td>${r.updated_by ? `${escapeHtml(r.updated_by)}<br>${new Date(r.updated_at).toISOString().slice(0, 16).replace('T', ' ')}` : 'seed'}</td>
                ${editable ? `
                <td>
                  <form method="post" action="/admin/mobiles/${r.id}/update" class="inline rowform">
                    ${csrfField}
                    <input name="currentPrice" type="number" min="500" value="${r.current_price}" style="min-width:110px">
                    <button type="submit">Save price</button>
                  </form>
                  <form method="post" action="/admin/mobiles/${r.id}/delete" class="inline" onsubmit="return confirm('Delete this model?')">
                    ${csrfField}<button class="btn danger" type="submit">Delete</button>
                  </form>
                </td>` : ''}
              </tr>`).join('')}
          </table>
        </div>`;
      return page('Mobiles', body);
    }

    if (path === '/admin/mobiles/export.csv' && req.method === 'GET') {
      if (!requireRole(ctx, ['superadmin', 'manager', 'viewer'])) return deny(res, 'Not allowed');
      const rows = db.prepare('SELECT * FROM mobiles ORDER BY brand, model').all();
      const csv = ['brand,model,storage,ram,launchYear,currentPrice']
        .concat(rows.map((r) => [r.brand, r.model, r.storage, r.ram, r.launch_year, r.current_price].map(csvEscape).join(',')))
        .join('\n');
      res.writeHead(200, {
        'Content-Type': 'text/csv; charset=utf-8',
        'Content-Disposition': 'attachment; filename="mobiles.csv"',
        'Cache-Control': 'no-store',
      });
      return res.end(csv);
    }

    if (path === '/admin/mobiles/create' && req.method === 'POST') {
      if (!requireRole(ctx, ['superadmin', 'manager'])) return deny(res, 'Not allowed');
      const brand = String(req._form.get('brand') || '').trim().slice(0, 60);
      const model = String(req._form.get('model') || '').trim().slice(0, 100);
      const storage = String(req._form.get('storage') || '').trim().slice(0, 20);
      const ram = String(req._form.get('ram') || '').trim().slice(0, 20);
      const launchYear = Number(req._form.get('launchYear'));
      const currentPrice = Number(req._form.get('currentPrice'));
      if (!brand || !model || !Number.isInteger(launchYear) || !Number.isSafeInteger(currentPrice) || currentPrice < 500 || currentPrice > MAX_CATALOGUE_PRICE || launchYear < 2010 || launchYear > 2030) {
        audit(ctx.admin, 'mobile.create.failed', 'mobiles', { brand, model, reason: 'invalid' }, ip);
        return redirect(res, '/admin/mobiles');
      }
      db.prepare(`INSERT INTO mobiles (brand, model, storage, ram, launch_year, current_price, updated_by, updated_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(brand, model, storage, ram) DO UPDATE SET
        current_price=excluded.current_price, updated_by=excluded.updated_by, updated_at=excluded.updated_at`)
        .run(brand, model, storage, ram, launchYear, currentPrice, ctx.admin.email, Date.now());
      audit(ctx.admin, 'mobile.create', 'mobiles', { brand, model, storage, ram, launchYear, currentPrice }, ip);
      return redirect(res, '/admin/mobiles');
    }

    if (path === '/admin/mobiles/import' && req.method === 'POST') {
      if (!requireRole(ctx, ['superadmin', 'manager'])) return deny(res, 'Not allowed');
      const raw = String(req._form.get('csv') || '');
      const replace = req._form.get('replace') === '1';
      const parsed = [];
      let rows;
      try {
        rows = parseCsv(raw);
        const header = rows.length ? rows[0].map((v) => v.trim().toLowerCase()).join(',') : '';
        if (header === 'brand,model,storage,ram,launchyear,currentprice' || header === 'brand,model,storage,launchyear,currentprice') rows.shift();
        for (const cells of rows) {
          if (cells.length !== 5 && cells.length !== 6) throw new Error('Each CSV row must have five or six fields');
          const values = cells.map((v) => v.trim());
          const [brand, model, storage, ram, launchYear, currentPrice] = values.length === 6
            ? values
            : [values[0], values[1], values[2], '', values[3], values[4]];
          const year = Number(launchYear);
          const price = Number(currentPrice);
          if (!brand || brand.length > 60 || !model || model.length > 100 || storage.length > 20 || ram.length > 20 ||
            !Number.isInteger(year) || year < 2010 || year > 2030 ||
            !Number.isSafeInteger(price) || price < 500 || price > MAX_CATALOGUE_PRICE) {
            throw new Error('Invalid catalogue row');
          }
          parsed.push({ brand, model, storage, ram, launchYear: year, currentPrice: price });
        }
      } catch (error) {
        audit(ctx.admin, 'mobile.import.failed', 'mobiles', { reason: error.message.slice(0, 200) }, ip);
        return redirect(res, '/admin/mobiles');
      }
      if (!parsed.length) {
        audit(ctx.admin, 'mobile.import.failed', 'mobiles', { reason: 'no valid rows' }, ip);
        return redirect(res, '/admin/mobiles');
      }
      db.exec('BEGIN');
      try {
        if (replace) db.exec('DELETE FROM mobiles');
        const up = db.prepare(`INSERT INTO mobiles (brand, model, storage, ram, launch_year, current_price, updated_by, updated_at)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(brand, model, storage, ram) DO UPDATE SET
          current_price=excluded.current_price, launch_year=excluded.launch_year,
          updated_by=excluded.updated_by, updated_at=excluded.updated_at`);
        parsed.forEach((r) => up.run(r.brand, r.model, r.storage, r.ram, r.launchYear, r.currentPrice, ctx.admin.email, Date.now()));
        db.exec('COMMIT');
      } catch (e) {
        db.exec('ROLLBACK');
        audit(ctx.admin, 'mobile.import.failed', 'mobiles', { reason: e.message }, ip);
        return redirect(res, '/admin/mobiles');
      }
      audit(ctx.admin, 'mobile.import', 'mobiles', { count: parsed.length, replace }, ip);
      return redirect(res, '/admin/mobiles');
    }

    const mobileMatch = path.match(/^\/admin\/mobiles\/(\d+)\/(update|delete)$/);
    if (mobileMatch && req.method === 'POST') {
      if (!requireRole(ctx, ['superadmin', 'manager'])) return deny(res, 'Not allowed');
      const id = Number(mobileMatch[1]);
      const action = mobileMatch[2];
      const mobile = db.prepare('SELECT * FROM mobiles WHERE id = ?').get(id);
      if (!mobile) return redirect(res, '/admin/mobiles');
      if (action === 'update') {
        const currentPrice = Number(req._form.get('currentPrice'));
        if (!Number.isSafeInteger(currentPrice) || currentPrice < 500 || currentPrice > MAX_CATALOGUE_PRICE) return redirect(res, '/admin/mobiles');
        db.prepare('UPDATE mobiles SET current_price = ?, updated_by = ?, updated_at = ? WHERE id = ?')
          .run(currentPrice, ctx.admin.email, Date.now(), id);
        audit(ctx.admin, 'mobile.price_update', `mobiles/${id}`, { before: mobile.current_price, after: currentPrice, model: `${mobile.brand} ${mobile.model}` }, ip);
      } else {
        db.prepare('DELETE FROM mobiles WHERE id = ?').run(id);
        audit(ctx.admin, 'mobile.delete', `mobiles/${id}`, { model: `${mobile.brand} ${mobile.model}` }, ip);
      }
      return redirect(res, '/admin/mobiles');
    }

    /* ---- admins (superadmin only) ---- */
    if (path === '/admin/admins' && req.method === 'GET') {
      if (!requireRole(ctx, ['superadmin'])) return deny(res, 'Superadmin only');
      const rows = db.prepare('SELECT id, email, role, enabled, last_login, created_at FROM admins ORDER BY created_at').all();
      const body = `
        <div class="card"><h2>Admins</h2>
          <form method="post" action="/admin/admins/create" class="rowform">
            ${csrfField}
            <div class="field"><label>Email</label><input name="email" type="email" required></div>
            <div class="field"><label>Password</label><input name="password" type="password" minlength="10" required></div>
            <div class="field"><label>Role</label><select name="role">${ROLES.map((r) => `<option>${r}</option>`).join('')}</select></div>
            <button type="submit">Create</button>
          </form>
          <table style="margin-top:10px">
            <tr><th>ID</th><th>Email</th><th>Role</th><th>Status</th><th>Last login</th><th>Actions</th></tr>
            ${rows.map((r) => `
              <tr><td>${r.id}</td><td>${escapeHtml(r.email)}</td><td>${r.role}</td>
              <td>${r.enabled ? '<span class="badge ok">Enabled</span>' : '<span class="badge bad">Disabled</span>'}</td>
              <td>${r.last_login ? new Date(r.last_login).toISOString().slice(0, 16).replace('T', ' ') : '—'}</td>
              <td>
                <form method="post" action="/admin/admins/${r.id}/toggle" class="inline">${csrfField}
                  <button class="btn ${r.enabled ? 'danger' : 'secondary'}" type="submit" ${r.id === ctx.admin.id ? 'disabled title="You cannot disable yourself"' : ''}>${r.enabled ? 'Disable' : 'Enable'}</button>
                </form>
                <form method="post" action="/admin/admins/${r.id}/reset" class="inline" onsubmit="return confirm('Reset password? A temporary password will be shown once.')">${csrfField}
                  <button class="btn secondary" type="submit" ${r.id === ctx.admin.id ? 'disabled' : ''}>Reset password</button>
                </form>
              </td></tr>`).join('')}
          </table>
        </div>`;
      return page('Admins', body);
    }

    if (path === '/admin/admins/create' && req.method === 'POST') {
      if (!requireRole(ctx, ['superadmin'])) return deny(res, 'Superadmin only');
      const email = normalizeAdminEmail(req._form.get('email'));
      const password = String(req._form.get('password') || '');
      const role = String(req._form.get('role') || 'viewer');
      if (!email || password.length < 10 || password.length > 1024 || !ROLES.includes(role)) {
        audit(ctx.admin, 'admin.create.failed', 'admins', { email, role, reason: 'invalid' }, ip);
        return redirect(res, '/admin/admins');
      }
      const dup = db.prepare('SELECT id FROM admins WHERE email = ?').get(email);
      if (dup) {
        audit(ctx.admin, 'admin.create.failed', 'admins', { email, reason: 'duplicate' }, ip);
        return redirect(res, '/admin/admins');
      }
      db.prepare('INSERT INTO admins (email, password_hash, role, enabled, token_version, created_at) VALUES (?, ?, ?, 1, 1, ?)')
        .run(email, scryptHash(password), role, Date.now());
      audit(ctx.admin, 'admin.create', 'admins', { email, role }, ip);
      return redirect(res, '/admin/admins');
    }

    const adminMatch = path.match(/^\/admin\/admins\/(\d+)\/(toggle|reset)$/);
    if (adminMatch && req.method === 'POST') {
      if (!requireRole(ctx, ['superadmin'])) return deny(res, 'Superadmin only');
      const id = Number(adminMatch[1]);
      const action = adminMatch[2];
      const target = db.prepare('SELECT * FROM admins WHERE id = ?').get(id);
      if (!target) return redirect(res, '/admin/admins');
      if (action === 'toggle') {
        if (id === ctx.admin.id) return redirect(res, '/admin/admins');
        const enabled = target.enabled ? 0 : 1;
        const superCount = db.prepare("SELECT COUNT(*) c FROM admins WHERE role = 'superadmin' AND enabled = 1").get().c;
        if (target.role === 'superadmin' && target.enabled && superCount <= 1) {
          audit(ctx.admin, 'admin.toggle.failed', `admins/${id}`, { reason: 'last superadmin' }, ip);
          return redirect(res, '/admin/admins');
        }
        db.prepare('UPDATE admins SET enabled = ?, token_version = token_version + 1 WHERE id = ?').run(enabled, id);
        audit(ctx.admin, 'admin.toggle', `admins/${id}`, { enabled }, ip);
      } else {
        const temp = crypto.randomBytes(9).toString('base64url');
        db.prepare('UPDATE admins SET password_hash = ?, token_version = token_version + 1 WHERE id = ?')
          .run(scryptHash(temp), id);
        audit(ctx.admin, 'admin.password_reset', `admins/${id}`, {}, ip);
        return page('Password reset', `
          <div class="card"><h2>Temporary password for ${escapeHtml(target.email)}</h2>
          <p>Share it securely; the admin must change it after next login (change flow to be added).</p>
          <code style="font-size:18px">${escapeHtml(temp)}</code>
          <div style="margin-top:12px"><a class="btn" href="/admin/admins">Back</a></div></div>`);
      }
      return redirect(res, '/admin/admins');
    }

    /* ---- audit ---- */
    if (path === '/admin/audit' && req.method === 'GET') {
      if (!requireRole(ctx, ['superadmin', 'manager', 'viewer'])) return deny(res, 'Not allowed');
      const rows = db.prepare('SELECT * FROM admin_audit ORDER BY created_at DESC LIMIT 200').all();
      return page('Audit', `
        <div class="card"><h2>Audit log (latest 200)</h2>
          <table><tr><th>When</th><th>Admin</th><th>Action</th><th>Target</th><th>Detail</th><th>IP</th></tr>
          ${rows.map((r) => `
            <tr><td>${new Date(r.created_at).toISOString().slice(0, 19).replace('T', ' ')}</td>
            <td>${escapeHtml(r.admin_email || '—')}</td><td>${escapeHtml(r.action)}</td>
            <td>${escapeHtml(r.target || '')}</td>
            <td style="max-width:380px;overflow-wrap:anywhere">${escapeHtml(r.detail || '')}</td>
            <td>${escapeHtml(r.ip || '')}</td></tr>`).join('')}
          </table></div>`);
    }

    return sendHtml(res, 404, layout('Not found', '<div class="error">Page not found</div>'));
  }

  ensureBootstrapAdmin();
  return { handle };
}
