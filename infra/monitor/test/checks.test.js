import assert from 'node:assert/strict';
import { test } from 'node:test';
import { REMIND_AFTER_MS, evaluate, parseHeartbeat, plan, undeliver } from '../src/checks.js';

const now = Date.UTC(2026, 11, 5, 12, 0, 0);
const minutes = (n) => n * 60000;
const base = {
  now,
  probes: [],
  heartbeats: {},
  expectedSources: ['studio'],
  staleMinutes: 15,
  minFreePct: 10,
};

test('a machine that never reported is down', () => {
  const [condition] = evaluate(base);
  assert.equal(condition.id, 'heartbeat:studio');
  assert.equal(condition.firing, true);
  assert.match(condition.summary, /never reported/);
});

test('a stale heartbeat fires and hides its old disk and service readings', () => {
  const conditions = evaluate({
    ...base,
    heartbeats: {
      studio: {
        at: now - minutes(16),
        disks: [{ mount: '/', free_pct: 1 }],
        services: { server: false },
      },
    },
  });
  assert.deepEqual(
    conditions.map((c) => [c.id, c.firing]),
    [['heartbeat:studio', true]],
  );
  assert.match(conditions[0].summary, /16 minutes/);
});

test('a fresh heartbeat reports low disks and stopped services', () => {
  const conditions = evaluate({
    ...base,
    heartbeats: {
      studio: {
        at: now - minutes(4),
        disks: [
          { mount: '/', free_pct: 9 },
          { mount: '/Volumes/DevStorage', free_pct: 40 },
        ],
        services: { server: true, 'runner.studio-macos-1': false },
      },
    },
  });
  const firing = Object.fromEntries(conditions.map((c) => [c.id, c.firing]));
  assert.deepEqual(firing, {
    'heartbeat:studio': false,
    'disk:studio:/': true,
    'disk:studio:/Volumes/DevStorage': false,
    'service:studio:server': false,
    'service:studio:runner.studio-macos-1': true,
  });
});

test('a probe must fail twice in a row before it alerts', () => {
  const down = [
    { id: 'probe:LogDate Cloud', firing: true, summary: 'LogDate Cloud is down: HTTP 502' },
  ];
  const first = plan(down, {}, now);
  assert.deepEqual(first.notify, []);
  const second = plan(down, first.next, now + minutes(5));
  assert.deepEqual(
    second.notify.map((n) => n.kind),
    ['firing'],
  );
});

test('a one-off probe failure followed by success stays quiet', () => {
  const first = plan([{ id: 'probe:x', firing: true, summary: 'x is down' }], {}, now);
  const second = plan(
    [{ id: 'probe:x', firing: false, summary: 'x is answering again' }],
    first.next,
    now + minutes(5),
  );
  assert.deepEqual(second.notify, []);
  assert.equal(second.next['probe:x'].strikes, 0);
});

test('heartbeat and disk alerts fire on the first observation', () => {
  const { notify } = plan(
    [{ id: 'heartbeat:studio', firing: true, summary: 'studio has never reported' }],
    {},
    now,
  );
  assert.deepEqual(
    notify.map((n) => n.kind),
    ['firing'],
  );
});

test('a firing alert repeats every six hours and resolves once', () => {
  const firing = [{ id: 'disk:studio:/', firing: true, summary: 'low' }];
  let { next } = plan(firing, {}, now);
  assert.deepEqual(plan(firing, next, now + REMIND_AFTER_MS - 1).notify, []);
  const reminder = plan(firing, next, now + REMIND_AFTER_MS);
  assert.deepEqual(
    reminder.notify.map((n) => n.kind),
    ['reminder'],
  );
  next = reminder.next;
  const resolved = plan(
    [{ id: 'disk:studio:/', firing: false, summary: 'ok' }],
    next,
    now + REMIND_AFTER_MS + 1,
  );
  assert.deepEqual(
    resolved.notify.map((n) => n.kind),
    ['resolved'],
  );
  assert.deepEqual(
    plan(
      [{ id: 'disk:studio:/', firing: false, summary: 'ok' }],
      resolved.next,
      now + REMIND_AFTER_MS + 2,
    ).notify,
    [],
  );
});

test('heartbeat bodies are validated', () => {
  assert.deepEqual(
    parseHeartbeat({ disks: [{ mount: '/', free_pct: 12.6 }], services: { server: true } }),
    {
      disks: [{ mount: '/', free_pct: 13 }],
      services: { server: true },
    },
  );
  assert.equal(parseHeartbeat(null), null);
  assert.equal(parseHeartbeat({ disks: [{ mount: '/', free_pct: 'low' }] }), null);
  assert.equal(parseHeartbeat({ services: { 'bad name!': true } }), null);
  assert.equal(parseHeartbeat({ services: { server: 'yes' } }), null);
});

test('a stale machine keeps its service alert, which resolves once it reports again', () => {
  const down = [
    { id: 'service:studio:server', firing: true, summary: 'studio server is not running' },
  ];
  const fired = plan(down, {}, now);
  // Machine goes quiet: only its heartbeat condition is evaluated.
  const quiet = plan(
    [{ id: 'heartbeat:studio', firing: true, summary: 'stale' }],
    fired.next,
    now + minutes(20),
  );
  assert.equal(quiet.next['service:studio:server'].firing, true);
  const back = plan(
    [
      { id: 'heartbeat:studio', firing: false, summary: 'back' },
      { id: 'service:studio:server', firing: false, summary: 'studio server is running again' },
    ],
    quiet.next,
    now + minutes(25),
  );
  assert.deepEqual(
    back.notify.map((n) => [n.id, n.kind]),
    [
      ['heartbeat:studio', 'resolved'],
      ['service:studio:server', 'resolved'],
    ],
  );
});

test('an undelivered alert is retried on the next round', () => {
  const low = [{ id: 'disk:studio:/', firing: true, summary: 'low' }];
  const first = plan(low, {}, now);
  undeliver(first.notify[0], {}, first.next);
  const retry = plan(low, first.next, now + minutes(5));
  assert.deepEqual(
    retry.notify.map((n) => n.kind),
    ['firing'],
  );
});

test('an undelivered recovery is retried on the next round', () => {
  const fired = plan([{ id: 'disk:studio:/', firing: true, summary: 'low' }], {}, now).next;
  const ok = [{ id: 'disk:studio:/', firing: false, summary: 'ok' }];
  const first = plan(ok, fired, now + minutes(5));
  undeliver(first.notify[0], fired, first.next);
  assert.deepEqual(
    plan(ok, first.next, now + minutes(10)).notify.map((n) => n.kind),
    ['resolved'],
  );
});
