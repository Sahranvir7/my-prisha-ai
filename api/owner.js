// Owner login (server-side). Passphrase sirf Vercel env var (OWNER_PASSPHRASE) mein; session HttpOnly signed cookie.
const crypto = require('crypto');
const j = (s, o, h) => ({ statusCode: s, headers: Object.assign({ 'content-type': 'application/json', 'cache-control': 'no-store' }, h || {}), body: JSON.stringify(o) });
const sha = s => crypto.createHash('sha256').update(String(s)).digest();
const sign = (v, sec) => crypto.createHmac('sha256', sec).update(v).digest('hex');
const tries = new Map();
function valid(ev, sec) {
  const m = String((ev.headers || {}).cookie || '').match(/(?:^|;\s*)prisha_owner=([^;]+)/); if (!m) return false;
  const p = decodeURIComponent(m[1]).split('.'); if (p.length !== 3 || p[0] !== 'o') return false;
  const a = Buffer.from(sign(p[0] + '.' + p[1], sec)), b = Buffer.from(p[2]);
  return a.length === b.length && crypto.timingSafeEqual(a, b) && Date.now() < +p[1];
}
exports.handler = async (ev) => {
  const sec = process.env.SESSION_SECRET || '', pass = process.env.OWNER_PASSPHRASE || '';
  const configured = sec.length >= 24 && pass.length >= 8;
  if (ev.httpMethod === 'GET') return j(200, { owner: configured && valid(ev, sec), configured });
  if (ev.httpMethod !== 'POST') return j(405, { error: 'method' });
  let b; try { b = JSON.parse(ev.body || '{}'); } catch (e) { return j(400, { error: 'bad_request' }); }
  if (b.logout) return j(200, { owner: false }, { 'set-cookie': 'prisha_owner=; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=0' });
  if (!configured) return j(503, { error: 'not_configured', detail: 'Vercel mein OWNER_PASSPHRASE (8+) aur SESSION_SECRET (24+ characters) set karo' });
  const hd = ev.headers || {}, ip = hd['x-nf-client-connection-ip'] || hd['x-forwarded-for'] || '?', now = Date.now();
  const t = (tries.get(ip) || []).filter(x => now - x < 600000); if (t.length >= 5) return j(429, { error: 'slow_down', detail: 'Bahut try ho gaye, 10 minute baad aana' });
  t.push(now); tries.set(ip, t); if (tries.size > 300) tries.clear();
  if (!crypto.timingSafeEqual(sha(b.passphrase || ''), sha(pass))) return j(401, { error: 'wrong_passphrase' });
  const exp = now + 7 * 864e5, v = 'o.' + exp;
  return j(200, { owner: true }, { 'set-cookie': 'prisha_owner=' + v + '.' + sign(v, sec) + '; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=604800' });
};


module.exports = async (req, res) => {
  try {
    const body = typeof req.body === 'string'
      ? req.body
      : (req.body && Object.keys(req.body).length ? JSON.stringify(req.body) : '');
    const r = await exports.handler({
      httpMethod: req.method,
      headers: req.headers || {},
      body
    });
    if (r.headers) {
      for (const [k, v] of Object.entries(r.headers)) res.setHeader(k, v);
    }
    res.status(r.statusCode || 200).send(r.body || '');
  } catch (e) {
    res.status(500).json({ error: 'server_error', detail: String(e && e.message || e) });
  }
};
