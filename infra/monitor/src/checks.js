// Pure alert logic for the LogDate monitor, kept free of Worker APIs so `node --test` covers it.

/** How often a firing alert is repeated while it stays unresolved. */
export const REMIND_AFTER_MS = 6 * 60 * 60 * 1000;

/**
 * Turns one round of observations into alert conditions.
 *
 * @param {object} input
 * @param {number} input.now Milliseconds since the epoch.
 * @param {{name: string, ok: boolean, detail: string}[]} input.probes HTTP checks made this round.
 * @param {Record<string, {at: number, disks?: {mount: string, free_pct: number}[],
 *   services?: Record<string, boolean>}>} input.heartbeats Latest report per expected machine;
 *   a missing entry means the machine never reported.
 * @param {string[]} input.expectedSources Machines that must report.
 * @param {number} input.staleMinutes A report older than this counts as the machine being down.
 * @param {number} input.minFreePct Alert when a disk has less free space than this percentage.
 * @returns {{id: string, firing: boolean, summary: string}[]}
 */
export function evaluate({ now, probes, heartbeats, expectedSources, staleMinutes, minFreePct }) {
  const conditions = [];
  for (const probe of probes) {
    conditions.push({
      id: `probe:${probe.name}`,
      firing: !probe.ok,
      summary: probe.ok
        ? `${probe.name} is answering again`
        : `${probe.name} is down: ${probe.detail}`,
    });
  }
  for (const source of expectedSources) {
    const beat = heartbeats[source];
    const ageMinutes = beat ? Math.floor((now - beat.at) / 60000) : Infinity;
    const stale = ageMinutes > staleMinutes;
    conditions.push({
      id: `heartbeat:${source}`,
      firing: stale,
      summary: stale
        ? beat
          ? `${source} has not reported for ${ageMinutes} minutes (offline, asleep, or its network is down)`
          : `${source} has never reported`
        : `${source} is reporting again`,
    });
    // A stale report says nothing current about disks or services, so only judge fresh ones.
    if (!beat || stale) continue;
    for (const disk of beat.disks ?? []) {
      const low = disk.free_pct < minFreePct;
      conditions.push({
        id: `disk:${source}:${disk.mount}`,
        firing: low,
        summary: low
          ? `${source} ${disk.mount} has ${disk.free_pct}% free (below ${minFreePct}%)`
          : `${source} ${disk.mount} has ${disk.free_pct}% free again`,
      });
    }
    for (const [service, ok] of Object.entries(beat.services ?? {})) {
      conditions.push({
        id: `service:${source}:${service}`,
        firing: !ok,
        summary: ok
          ? `${source} ${service} is running again`
          : `${source} ${service} is not running`,
      });
    }
  }
  return conditions;
}

/**
 * Decides which notifications to send, given each condition's stored state.
 * A probe has to fail twice in a row before it alerts, so one dropped request stays quiet.
 * Call {@link undeliver} for any notification that could not be delivered.
 *
 * @param {{id: string, firing: boolean, summary: string}[]} conditions
 * @param {Record<string, {firing: boolean, since: number, lastSent: number, strikes: number}>} state
 * @param {number} now
 * @returns {{notify: {id: string, kind: 'firing'|'resolved'|'reminder', summary: string}[],
 *   next: Record<string, {firing: boolean, since: number, lastSent: number, strikes: number}>}}
 */
export function plan(conditions, state, now) {
  const notify = [];
  // Conditions not evaluated this round (a stale machine's disks and services) keep their
  // state, so they resolve or stay quiet correctly once the machine reports again.
  const next = { ...state };
  for (const condition of conditions) {
    const previous = state[condition.id] ?? { firing: false, since: now, lastSent: 0, strikes: 0 };
    const needed = condition.id.startsWith('probe:') ? 2 : 1;
    if (condition.firing) {
      const strikes = previous.strikes + 1;
      if (!previous.firing && strikes >= needed) {
        notify.push({ id: condition.id, kind: 'firing', summary: condition.summary });
        next[condition.id] = { firing: true, since: now, lastSent: now, strikes };
      } else if (previous.firing && now - previous.lastSent >= REMIND_AFTER_MS) {
        notify.push({ id: condition.id, kind: 'reminder', summary: condition.summary });
        next[condition.id] = { ...previous, lastSent: now, strikes };
      } else {
        next[condition.id] = { ...previous, strikes };
      }
    } else {
      if (previous.firing)
        notify.push({ id: condition.id, kind: 'resolved', summary: condition.summary });
      next[condition.id] = {
        firing: false,
        since: previous.firing ? now : previous.since,
        lastSent: previous.lastSent,
        strikes: 0,
      };
    }
  }
  return { notify, next };
}

/**
 * Validates a heartbeat body from a machine. Returns null when it is malformed.
 *
 * @param {unknown} body
 */
export function parseHeartbeat(body) {
  if (!body || typeof body !== 'object') return null;
  const disks = Array.isArray(body.disks) ? body.disks : [];
  const services = body.services && typeof body.services === 'object' ? body.services : {};
  const cleanDisks = [];
  for (const disk of disks) {
    if (!disk || typeof disk.mount !== 'string' || typeof disk.free_pct !== 'number') return null;
    cleanDisks.push({ mount: disk.mount.slice(0, 200), free_pct: Math.round(disk.free_pct) });
  }
  const cleanServices = {};
  for (const [name, ok] of Object.entries(services)) {
    if (typeof ok !== 'boolean' || !/^[\w.-]{1,64}$/.test(name)) return null;
    cleanServices[name] = ok;
  }
  return { disks: cleanDisks.slice(0, 20), services: cleanServices };
}

/**
 * Rolls a condition's state back after its notification failed to send, so the next round
 * tries again instead of waiting six hours or never resolving.
 *
 * @param {{id: string, kind: 'firing'|'resolved'|'reminder'}} message
 * @param {Record<string, object>} previous State before {@link plan} ran.
 * @param {Record<string, object>} next State {@link plan} returned; updated in place.
 */
export function undeliver(message, previous, next) {
  if (message.kind === 'firing') next[message.id] = { ...next[message.id], firing: false };
  else if (message.kind === 'reminder')
    next[message.id] = { ...next[message.id], lastSent: previous[message.id].lastSent };
  else next[message.id] = previous[message.id];
}
