// A stand-in for the account server and the Worker, for development only: invented people, everything in memory.
// Start: /usr/local/bin/node tools/fake-server.cjs   (port 9777, this Mac only)
// The debug app uses it after: adb reverse tcp:9777 tcp:9777  and  deutschklinik://debug-server/on
// Lessons, films and dictionary data are read from the live site (GET only, without any account).
'use strict';
const http = require('http'), crypto = require('crypto');
const PORT = +process.env.PORT || 9777, LIVE = 'https://vnnhyhicppkexdibuqyu.supabase.co', WORKER = 'https://woerterbuch-bilder.edwin1kitaka.workers.dev';
const KEY = 'sb_publishable_sNNNyEu6D9_Sjy0O0MaS5Q_VyReD7Tj', CLIENT = { 'X-Deutschklinik-Client': 'android/dev' };
const id = n => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`, now = () => new Date().toISOString();
const PASSWORD = 'test-1234';
const users = [['lena', 'learner'], ['ben', 'learner'], ['tom', 'teacher'], ['schule', 'school'], ['chef', 'founder']].map(([n], i) => ({ id: id(i + 1), email: n + '@example.test', password: PASSWORD, user_metadata: {} }));
const T = {
  profiles: [
    { user_id: id(1), role: 'learner', level: 'A2', unlocked: ['A1', 'A2'], org_id: null, display_name: 'Lena Muster', ui_lang: 'auto', requested_role: null, request_info: null },
    { user_id: id(2), role: 'learner', level: 'B1', unlocked: ['A1', 'A2'], org_id: id(101), display_name: 'Ben Beispiel', ui_lang: 'de', requested_role: null, request_info: null },
    { user_id: id(3), role: 'teacher', level: null, unlocked: [], org_id: null, display_name: 'Tom Tafel', ui_lang: 'en', requested_role: null, request_info: null },
    { user_id: id(4), role: 'school', level: null, unlocked: [], org_id: null, display_name: 'Sara Schule', ui_lang: 'en', requested_role: null, request_info: null },
    { user_id: id(5), role: 'founder', level: null, unlocked: [], org_id: null, display_name: 'Chef', ui_lang: 'en', requested_role: null, request_info: null },
  ],
  orgs: [{ id: id(101), owner: id(4), kind: 'school', name: 'Schule Blau', theme: '#0e7490', cover: 'waves', logo_url: null, tagline: 'German for work and life', about: 'An invented school for testing.', city: 'Kampala', country: 'Uganda', website: 'https://blau.example', contact_email: 'info@blau.example', pass_mark: 60, public: true, created_at: now() },
    { id: id(102), owner: id(3), kind: 'teacher', name: 'Tom Tafel', theme: '#7e22ce', cover: 'dots', logo_url: null, tagline: 'German teacher', about: '', city: 'Entebbe', country: 'Uganda', website: null, contact_email: null, pass_mark: 70, public: true, created_at: now() }],
  org_members: [{ org_id: id(101), user_id: id(2), member_role: 'learner', class_id: id(201), joined_at: now() }],
  assignments: [{ id: id(301), org_id: id(101), class_id: id(201), title: 'Woche 1: Alltag', due_at: '2027-01-20T18:00:00Z', pass_mark: 65, items: [{ ch: 201 }, { ch: 1 }], created_at: now() }],
  user_data: [], grammar_results: [], learner_places: [], site_settings: [{ id: 1, features: {}, welcome: {} }],
};
const RPC = {
  my_org: u => { const p = T.profiles.find(p => p.user_id === u?.id), o = T.orgs.find(o => o.id === p?.org_id); return o ? { ...o, owner: o.owner === u.id, class: { id: id(201), name: 'Klasse A2 Abend', level: 'A2', pass_mark: 65, term_name: 'Winterkurs 2026', starts_on: '2026-11-01', ends_on: '2027-02-15', schedule: 'Di & Do · 18:30', meeting_details: 'Raum 3 / Online-Link im Kurs' } } : null; },
  email_verification_status: u => ({ required: u.unconfirmed === true, verified: !u.unconfirmed, email: u.email, initial_pending: false }),
  request_email_verification: () => ({ queued: true }),
  confirm_email_token: (u, b) => { const w = users.find(x => x.id === b.p_user); if (!w || !/^f+$/.test(b.p_token)) return [400, { code: 'P0001', message: 'invalid or expired' }]; w.unconfirmed = false; return { ok: true }; },
  complete_teacher_onboarding: u => { const p = T.profiles.find(p => p.user_id === u.id); if (u.unconfirmed) return [400, { code: 'P0001', message: 'Confirm your email first' }]; if (p.requested_role) { p.role = p.requested_role; T.orgs.push({ id: crypto.randomUUID(), owner: u.id, kind: p.role, name: p.request_info?.name || p.display_name, theme: '#1f6feb', cover: 'waves', created_at: now(), ...p.request_info }); p.requested_role = null; } return true; },
  register_teaching_account: (u, b) => { const p = T.profiles.find(p => p.user_id === u.id); p.requested_role = b.p_kind; p.request_info = b.p_info; return RPC.complete_teacher_onboarding(u); },
  invite_preview: (u, b) => b.p_code === 'ab12' ? { type: 'org', org_id: id(101), org: 'Schule Blau', kind: 'school', role: 'learner', class: 'Klasse A2 Abend', level: 'A2', theme: '#0e7490' } : null,
  join_with_code: (u, b) => { if (b.p_code !== 'ab12') return [400, { code: 'P0001', message: 'invalid code' }]; const p = T.profiles.find(p => p.user_id === u.id); p.org_id = id(101); T.org_members.push({ org_id: id(101), user_id: u.id, member_role: 'learner', class_id: id(201) }); return { org: 'Schule Blau' }; },
  redeem_invite: (u, b) => [400, { code: 'P0001', message: 'invalid code' }],
};
const tokens = new Map(), refresh = new Map(), codes = new Map();
const log = (...a) => console.log(now().slice(11, 19), ...a);
const session = u => { const a = 'fake.' + crypto.randomUUID(), r = crypto.randomUUID(); tokens.set(a, u); refresh.set(r, u); return { access_token: a, refresh_token: r, expires_in: +process.env.TTL || 3600, user: { id: u.id, email: u.email, user_metadata: u.user_metadata } }; };
const rowFilter = q => { const tests = []; for (const [k, v] of q) { if (['select', 'order', 'limit', 'offset', 'on_conflict'].includes(k)) continue; const m = /^(not\.)?(eq|neq|gt|gte|lt|lte|in|is)\.(.*)$/.exec(v); if (!m) continue; const [, not, op, x] = m;
  const f = { eq: a => String(a) === x, neq: a => String(a) !== x, gt: a => +a > +x || a > x, gte: a => a >= x, lt: a => a < x, lte: a => a <= x, is: a => String(a ?? null) === x, in: a => x.slice(1, -1).split(',').map(s => s.replace(/^"|"$/g, '')).includes(String(a)) }[op]; tests.push(r => !!f(r[k]) !== !!not); } return r => tests.every(t => t(r)); };
function rest(table, q, req, body, u) {
  const rows = T[table]; if (!rows) return [404, { code: 'PGRST205', message: 'no table ' + table }];
  const keep = rowFilter(q), prefer = req.headers.prefer || '', back = r => prefer.includes('return=representation') ? r : null;
  if (req.method === 'GET') { let out = rows.filter(keep); const ord = q.get('order') || '', o = ord.split('.')[0]; if (o) { const desc = ord.includes('.desc'); out = out.slice().sort((a, b) => { if (a[o] == null && b[o] == null) return 0; if (a[o] == null) return 1; if (b[o] == null) return -1; return (a[o] > b[o] ? 1 : a[o] < b[o] ? -1 : 0) * (desc ? -1 : 1); }); } return [200, out.slice(0, +q.get('limit') || 1000)]; }
  if (req.method === 'PATCH') { const hit = rows.filter(keep); hit.forEach(r => { Object.assign(r, body); if (table === 'user_data') r.revision++; }); return [200, back(hit)]; }
  if (req.method === 'DELETE') { const gone = rows.filter(keep); T[table] = rows.filter(r => !gone.includes(r)); if (table === 'org_members') gone.forEach(g => { const p = T.profiles.find(p => p.user_id === g.user_id); if (p) p.org_id = null; }); return [200, back(gone)]; }
  const list = [].concat(body), conflict = (q.get('on_conflict') || '').split(',').filter(Boolean), made = [];
  for (const b of list) {
    const same = conflict.length && rows.find(r => conflict.every(c => r[c] === b[c]));
    if (same) { if (prefer.includes('merge')) { Object.assign(same, b); made.push(same); } continue; }
    if (table === 'user_data' && rows.some(r => r.user_id === b.user_id)) return [409, { code: '23505', message: 'duplicate key' }];
    const r = { id: rows.length + 1, created_at: now(), ...(table === 'user_data' ? { revision: 0 } : {}), ...b }; rows.push(r); made.push(r);
  }
  return [201, back(made)];
}
async function live(url, req) { const r = await fetch(url, { headers: { ...CLIENT, ...(url.startsWith(LIVE) ? { apikey: KEY } : {}) } }); return [r.status, Buffer.from(await r.arrayBuffer()), r.headers.get('content-type')]; }
async function handle(req, body) {
  const url = new URL(req.url, 'http://x'), p = url.pathname, q = url.searchParams, u = tokens.get((req.headers.authorization || '').replace(/^Bearer /, ''));
  if (p.startsWith('/worker')) {
    const w = p.slice(7);
    if (req.method === 'GET') return live(WORKER + w + url.search, req);
    if (w === '/welcome' || w === '/email-verification/send') return [200, { ok: true }];
    return [404, { error: 'not simulated' }];
  }
  if (p === '/auth/v1/token') {
    const g = q.get('grant_type');
    if (g === 'password') { const x = users.find(x => x.email === body.email.toLowerCase() && x.password === body.password); return x ? [200, session(x)] : [400, { error_code: 'invalid_credentials', msg: 'Invalid login credentials' }]; }
    if (g === 'refresh_token') { const x = refresh.get(body.refresh_token); refresh.delete(body.refresh_token); return x ? [200, session(x)] : [400, { error_code: 'refresh_token_not_found', msg: 'Invalid Refresh Token' }]; }
    if (g === 'pkce') { const c = codes.get(body.auth_code); if (!c || crypto.createHash('sha256').update(body.code_verifier).digest('base64url') !== c.challenge) return [400, { error_code: 'bad_code_verifier', msg: 'code challenge does not match' }]; codes.delete(body.auth_code); c.user.unconfirmed = false; return [200, session(c.user)]; }
  }
  if (p === '/auth/v1/signup') {
    if (users.some(x => x.email === body.email.toLowerCase())) return [200, { id: crypto.randomUUID(), email: body.email, identities: [] }];
    const x = { id: crypto.randomUUID(), email: body.email.toLowerCase(), password: body.password, user_metadata: body.data || {}, unconfirmed: true }; users.push(x);
    const d = body.data || {}; T.profiles.push({ user_id: x.id, role: 'learner', level: d.level || null, unlocked: d.level && !d.join ? [d.level] : [], org_id: null, display_name: d.name || null, ui_lang: d.lang || 'auto', requested_role: ['teacher', 'school'].includes(d.role) ? d.role : null, request_info: d.info || null });
    if (process.env.CONFIRM) { const code = 'code-' + crypto.randomUUID(); codes.set(code, { user: x, challenge: body.code_challenge }); log('LINK', 'deutschklinik://auth-callback?code=' + code); return [200, { id: x.id, email: x.email, identities: [{}] }]; }
    return [200, session(x)];
  }
  if (p === '/auth/v1/recover') { const x = users.find(x => x.email === body.email.toLowerCase()); if (x) { const code = 'code-' + crypto.randomUUID(); codes.set(code, { user: x, challenge: body.code_challenge }); log('LINK', 'deutschklinik://auth-callback?code=' + code); } return [200, {}]; }
  if (p === '/rest/v1/rpc/invite_preview') return [200, RPC.invite_preview(u, body)];
  if (p === '/functions/v1/lessons') return live(LIVE + p + url.search, req);
  if (p === '/rest/v1/site_settings' && req.method === 'GET') return rest('site_settings', new URLSearchParams(), req, body, u);
  if (!u) return [401, { code: 'PGRST301', message: 'JWT expired' }];
  if (p === '/auth/v1/logout') return [204, null];
  if (p === '/auth/v1/user') { if (body?.password) u.password = body.password; if (body?.data) Object.assign(u.user_metadata, body.data); return [200, { id: u.id, email: u.email, user_metadata: u.user_metadata }]; }
  if (p === '/functions/v1/delete-account') { if (body.email.toLowerCase() !== u.email) return [400, { error: 'Type your account’s email address to confirm.' }]; users.splice(users.indexOf(u), 1); for (const [k, v] of tokens) if (v === u) tokens.delete(k); return [200, { deleted: true }]; }
  if (p.startsWith('/rest/v1/rpc/')) { const f = RPC[p.slice(13)]; if (!f) return [404, { code: 'PGRST202', message: 'no function ' + p }]; const r = f(u, body || {}); return Array.isArray(r) && typeof r[0] === 'number' && r.length === 2 ? r : [200, r ?? null]; }
  if (p.startsWith('/rest/v1/')) return rest(p.slice(9), q, req, body, u);
  if (p.startsWith('/storage/')) return [200, { Key: p }];
  return [404, { message: 'not simulated: ' + p }];
}
module.exports = { T, RPC, users, id, now };
for (const extra of ['./fake-schools.cjs', './fake-games.cjs']) { try { require(extra)(module.exports); } catch (e) { if (e.code !== 'MODULE_NOT_FOUND') throw e; } }
http.createServer(async (req, res) => {
  const cors = { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Headers': '*', 'Access-Control-Allow-Methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS' };
  if (req.method === 'OPTIONS') { res.writeHead(204, cors); res.end(); return; }
  const chunks = []; for await (const c of req) chunks.push(c);
  const raw = Buffer.concat(chunks); let body = null; try { body = JSON.parse(raw.toString() || 'null'); } catch { body = raw; }
  if (req.headers.origin && req.headers['x-deutschklinik-client']) log('!! ORIGIN SENT', req.headers.origin);
  let out; try { out = await handle(req, body); } catch (e) { log('ERROR', e.message); out = [500, { message: 'fake server: ' + e.message }]; }
  const [status, data, type] = out; log(status, req.method, req.url.slice(0, 150));
  const buf = Buffer.isBuffer(data) ? data : data == null && status === 204 ? Buffer.alloc(0) : Buffer.from(JSON.stringify(data ?? null));
  res.writeHead(status, { ...cors, 'Content-Type': type || 'application/json', 'Content-Length': buf.length }); res.end(buf);
}).listen(PORT, '127.0.0.1', () => log('ready on', PORT));
