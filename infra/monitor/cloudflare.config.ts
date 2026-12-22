import { bindings, defineConfig, triggers } from 'cf/config';

/** The LogDate monitor. setup.sh deploys it; there is one copy and no staging. */
export default defineConfig({
  accountId: '2500680a3b2b0fe6a011c1c25fed5008',
  worker: {
    name: 'logdate-monitor',
    entrypoint: 'src/index.js',
    compatibilityDate: '2026-11-01',
    workersDev: true,
    triggers: [triggers.scheduled({ schedule: '*/5 * * * *' })],
    env: {
      // No id: the first deploy creates the namespace, and later deploys keep the one already bound.
      STATE: bindings.kv(),
      // Machines that must post /heartbeat/<name> at least every STALE_MINUTES, separated by commas.
      HEARTBEAT_SOURCES: bindings.text('studio'),
      STALE_MINUTES: bindings.text('15'),
      DISK_MIN_FREE_PCT: bindings.text('10'),
      // Probed from Cloudflare's network every run; two failures in a row alert. /health proves the
      // server answers through the tunnel; database health comes from the machine's heartbeat,
      // because /health reports the database state the server saw at startup.
      PROBES: bindings.text(
        JSON.stringify([
          { name: 'LogDate Cloud', url: 'https://cloud.logdate.app/health' },
          { name: 'logdate.app', url: 'https://logdate.app/' },
        ]),
      ),
      // setup.sh creates both in monitor.local.env and sends them with each deploy.
      HEARTBEAT_TOKEN: bindings.secret(),
      NTFY_TOPIC: bindings.secret(),
    },
  },
});
