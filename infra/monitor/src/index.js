// LogDate monitor: a Cloudflare Worker that runs every five minutes, outside every machine it
// watches. It probes LogDate Cloud over the internet, expects a heartbeat from each machine
// (disk space and service status), and pushes an alert through ntfy when something stops.
import { evaluate, parseHeartbeat, plan } from './checks.js';

const STATE_KEY = 'alert-state';

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const beat = url.pathname.match(/^\/heartbeat\/([\w.-]{1,64})$/);
    if (beat && request.method === 'POST') {
      if (!authorized(request, env)) return new Response('unauthorized\n', { status: 401 });
      if (!expectedSources(env).includes(beat[1])) return new Response('unknown source\n', { status: 404 });
      const parsed = parseHeartbeat(await request.json().catch(() => null));
      if (!parsed) return new Response('malformed heartbeat\n', { status: 400 });
      await env.STATE.put(`heartbeat:${beat[1]}`, JSON.stringify({ at: Date.now(), ...parsed }));
      return new Response('ok\n');
    }
    if (url.pathname === '/status' && request.method === 'GET') {
      if (!authorized(request, env)) return new Response('unauthorized\n', { status: 401 });
      const state = JSON.parse((await env.STATE.get(STATE_KEY)) ?? '{}');
      const firing = Object.entries(state)
        .filter(([, value]) => value.firing)
        .map(([id, value]) => ({ id, since: new Date(value.since).toISOString() }));
      return Response.json({ firing });
    }
    if (url.pathname === '/test-alert' && request.method === 'POST') {
      if (!authorized(request, env)) return new Response('unauthorized\n', { status: 401 });
      await send(env, { id: 'test', kind: 'firing', summary: 'Test alert from the LogDate monitor' });
      return new Response('sent\n');
    }
    return new Response('not found\n', { status: 404 });
  },

  async scheduled(_controller, env, ctx) {
    ctx.waitUntil(runChecks(env));
  },
};

async function runChecks(env) {
  const now = Date.now();
  const probes = await Promise.all(probeTargets(env).map((target) => probe(target, env)));
  const heartbeats = {};
  for (const source of expectedSources(env)) {
    const raw = await env.STATE.get(`heartbeat:${source}`);
    if (raw) heartbeats[source] = JSON.parse(raw);
  }
  const conditions = evaluate({
    now,
    probes,
    heartbeats,
    expectedSources: expectedSources(env),
    staleMinutes: Number(env.STALE_MINUTES ?? 15),
    minFreePct: Number(env.DISK_MIN_FREE_PCT ?? 10),
  });
  const state = JSON.parse((await env.STATE.get(STATE_KEY)) ?? '{}');
  const { notify, next } = plan(conditions, state, now);
  for (const message of notify) await send(env, message);
  await env.STATE.put(STATE_KEY, JSON.stringify(next));
}

async function probe(target, env) {
  const headers = { 'user-agent': 'logdate-monitor' };
  // The server reports db_connected only to callers holding its internal health token.
  if (target.health_token && env.HEALTH_INTERNAL_TOKEN) headers['X-LogDate-Health-Token'] = env.HEALTH_INTERNAL_TOKEN;
  try {
    const response = await fetch(target.url, {
      headers,
      signal: AbortSignal.timeout(15000),
      cf: { cacheTtl: 0 },
    });
    if (!response.ok) return { name: target.name, ok: false, detail: `HTTP ${response.status}` };
    if (target.expect && !(await response.text()).includes(target.expect)) {
      return { name: target.name, ok: false, detail: `response lacks ${target.expect}` };
    }
    return { name: target.name, ok: true, detail: '' };
  } catch (error) {
    return { name: target.name, ok: false, detail: error.name === 'TimeoutError' ? 'no answer in 15 s' : String(error.message ?? error) };
  }
}

async function send(env, message) {
  const title = { firing: 'LogDate alert', reminder: 'LogDate still down', resolved: 'LogDate recovered' }[message.kind];
  const response = await fetch(`${env.NTFY_SERVER ?? 'https://ntfy.sh'}/${env.NTFY_TOPIC}`, {
    method: 'POST',
    headers: {
      Title: title,
      Priority: message.kind === 'resolved' ? '3' : '5',
      Tags: message.kind === 'resolved' ? 'white_check_mark' : 'rotating_light',
    },
    body: message.summary,
  });
  if (!response.ok) console.error(`ntfy refused ${message.id}: HTTP ${response.status}`);
}

function authorized(request, env) {
  const header = request.headers.get('authorization') ?? '';
  const expected = `Bearer ${env.HEARTBEAT_TOKEN}`;
  if (!env.HEARTBEAT_TOKEN || header.length !== expected.length) return false;
  let diff = 0;
  for (let i = 0; i < header.length; i++) diff |= header.charCodeAt(i) ^ expected.charCodeAt(i);
  return diff === 0;
}

function expectedSources(env) {
  return String(env.HEARTBEAT_SOURCES ?? '')
    .split(',')
    .map((source) => source.trim())
    .filter(Boolean);
}

function probeTargets(env) {
  return JSON.parse(env.PROBES ?? '[]');
}
