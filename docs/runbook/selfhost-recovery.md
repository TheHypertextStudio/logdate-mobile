# Recovering LogDate Cloud on a new machine

People trust LogDate Cloud with memories they cannot recreate. Three things decide whether
their data survives losing a machine, a cloud account or a billing account: the secrets, the
database, and the stored media. This runbook keeps a copy of each that no single vendor or
machine can take away, and rehearses bringing them back.

The tools are in [`infra/selfhost`](../../infra/selfhost) and
[`infra/monitor`](../../infra/monitor).

## What must survive

| Secret                     | What it protects                                                                 | If it is lost                                                                                         |
| -------------------------- | -------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------- |
| `SERVER_ENCRYPTION_KEY`    | Media and backups the server sealed (`LDSM1`, `LDBK1` blobs)                      | Those files are unreadable for good                                                                    |
| `SERVER_ENCRYPTION_KEY_ID` | Names the key in each sealed file's header                                       | The server looks up the wrong key; recoverable only if the old value is known                          |
| `ATPROTO_SIGNING_KEY_KEK`  | Every hosted AT Protocol signing key and the OAuth signing key, in the database  | Hosted identities can no longer sign commits or PLC operations; third-party app sessions break         |
| `JWT_SECRET`               | App session tokens                                                               | Everyone signs in again; no data is lost                                                               |
| `ATPROTO_SESSION_SECRET`   | AT Protocol client session tokens                                                | AT Protocol clients sign in again                                                                      |
| `HEALTH_INTERNAL_TOKEN`    | The detailed `/health` payload                                                   | Generate a new one and give it to the monitor                                                          |
| `DATABASE_PASSWORD`        | The database                                                                     | Reset it at the database provider                                                                     |

Keep every superseded version of `ATPROTO_SIGNING_KEY_KEK` and `SERVER_ENCRYPTION_KEY` while
any backup still holds data sealed with it.

## The escrow

`escrow.sh` seals the secrets into one file encrypted with [age](https://age-encryption.org), an
open format with several independent implementations, so opening it never depends on a vendor
or on this repository. It is encrypted to the public keys in
`infra/selfhost/escrow-recipients.txt`; any one matching private key opens it. Sealing needs no
passphrase, so it can run whenever a secret changes.

### Set it up once

1. Create two private keys on a trusted machine, never the server:

   ```bash
   ./escrow.sh keygen ~/escrow-identity-paper.txt
   ./escrow.sh keygen ~/escrow-identity-vault.txt
   ```

2. Print the first and store the paper somewhere safe away from the server. Save the second in
   a password manager. Delete both files from the machine.
3. Put both printed public keys (`age1…`) in `escrow-recipients.txt`, one per line, and commit
   it. Public keys are safe to publish.
4. On the server, choose where copies go. Ciphertext is safe anywhere, so use places that fail
   independently of the server and of each other:

   ```bash
   export ESCROW_DESTS="$HOME/Library/Mobile Documents/com~apple~CloudDocs/LogDate Escrow:/Volumes/Backup/logdate-escrow"
   ```

5. Seal:

   ```bash
   ./escrow.sh seal        # secrets.env, logdate.env, tunnel.env
   ```

   After `rescue-from-gcp.sh`, also seal every recovered version (secrets only; the media
   belongs in backups, not the escrow):

   ```bash
   ./escrow.sh seal ~/logdate-recovery/production-secrets.env ~/logdate-recovery/selfhost-secrets.env ~/logdate-recovery/secrets
   ```

   It refuses to seal if a required secret is missing or empty.

Seal again after every secret change. Once a month, open the newest copy from somewhere other
than the server to prove the key and the copy both still work:

```bash
./escrow.sh verify latest.tar.age ~/escrow-identity-vault.txt
```

## Restore onto a new machine

1. Install Docker with Compose v2, `git`, `age`, and `uv` (or Python 3 with `cryptography`).
2. Clone the repository and open the escrow:

   ```bash
   git clone https://github.com/TheHypertextStudio/logdate-mobile.git ~/logdate-mobile
   cd ~/logdate-mobile/infra/selfhost
   ./escrow.sh open /path/to/latest.tar.age ~/escrow-identity-vault.txt ~/restore
   cp ~/restore/escrow/secrets.env ~/restore/escrow/logdate.env ~/restore/escrow/tunnel.env .
   ```

3. Check the key against the media before anything else touches it:

   ```bash
   uv run --with cryptography ./verify-server-key.py /path/to/media secrets.env
   ```

   Every sealed file must report `ok`. If any says `WRONG KEY OR DAMAGED`, stop: this is the
   wrong key, and starting a server with it seals new uploads with a key that does not match
   the old ones.

4. Start PostgreSQL alone, restore the newest database dump, and copy the media in:

   ```bash
   echo "RELEASE_VERSION=logdate-server@$(git rev-parse HEAD)" > .env
   docker compose up -d --wait postgres
   docker compose exec -T postgres pg_restore -U logdate -d logdate --no-owner --no-privileges < /path/to/db.dump
   # Media rescued from Cloud Storage: keeps object names and private blobs' owner/state.
   ./import-gcs-media.sh ~/logdate-recovery
   # Or a backup.sh media archive, extracted. /path/to/media is the blob root: the folder holding
   # users/ and media/, not a folder holding blobs/.
   docker compose run --rm --no-deps -T -v /path/to/media:/restore:ro blob-permissions \
       sh -c 'mkdir -p /var/lib/logdate/blobs && cp -a /restore/. /var/lib/logdate/blobs/ && chown -R 65532:65532 /var/lib/logdate'
   ```

5. `./deploy.sh`. It waits for `db_connected: true`.
6. Fifteen minutes after start, the server checks every stored signing key. Confirm it logged
   `SERVER_SIGNING_KEYS_CURRENT` or `SERVER_SIGNING_KEYS_REWRAPPED`, never
   `SERVER_SIGNING_KEYS_UNREADABLE`:

   ```bash
   docker compose logs server | grep SERVER_SIGNING_KEYS_
   ```

7. Point traffic at the new machine. With the same `tunnel.env`, the tunnel follows the machine;
   stop `cloudflared` on the old one if it still runs. With Caddy, change the DNS record.
8. Run `infra/monitor/install-heartbeat.sh` on the new machine and seal a fresh escrow.

## Rehearse it

`restore-drill.sh` runs every step above in a throwaway worktree, under its own Compose project,
on a network with no internet access, so a restored server cannot publish identity operations or
answer the public. Run it on a spare machine, or beside production, at least every three months
and after any change to secrets or storage:

```bash
./restore-drill.sh --escrow latest.tar.age --identity ~/escrow-identity-vault.txt \
    --db backups/db-<newest>.dump --media /path/to/media
```

It passes only when the escrow opens and is complete, every sealed blob authenticates, the
server reaches the restored database, and the signing-key check finds every key readable. It
takes about 20 minutes, most of it waiting for that check.

## Getting data out of Google Cloud

The `logdate` project's Secret Manager and the `logdate-media-logdate` bucket hold the
production secrets and media from before self-hosting. Google refuses every read while the
project has no open billing account, and deletes a shut-down project 30 days after it shuts
down.

1. In the Cloud console, link an open billing account to `logdate`: reopen the old one, or
   create a new one.
2. On the machine that will host the server, signed in to `gcloud` as a project owner:

   ```bash
   infra/selfhost/rescue-from-gcp.sh
   ```

   It waits for Secret Manager, copies every enabled secret version to
   `~/logdate-recovery/secrets/<id>/v<n>`, writes the versions production ran with to
   `~/logdate-recovery/production-secrets.env`, mirrors every bucket (noncurrent generations
   too), checks the counts, saves the Cloud Run specs, and unlinks billing once every pinned
   secret is present. It also writes `selfhost-secrets.env`, the same values shaped for
   `infra/selfhost/secrets.env` (no Neon URL or user, `POSTGRES_PASSWORD` added). It prints
   sizes and SHA-256 prefixes, never values.

3. Check the key against the copied media, then seal the secrets into the escrow:

   ```bash
   uv run --with cryptography infra/selfhost/verify-server-key.py ~/logdate-recovery/gcs/logdate-media-logdate ~/logdate-recovery/production-secrets.env
   infra/selfhost/escrow.sh seal ~/logdate-recovery/production-secrets.env ~/logdate-recovery/selfhost-secrets.env ~/logdate-recovery/secrets
   ```

4. When the server moves to the new machine, `import-gcs-media.sh` copies the bucket into the
   blob volume under the same object names (the database records them) and writes private
   identity-adoption blobs' owner and state, which Cloud Storage kept as object metadata, as
   extended attributes. It verifies every listed object landed with its size.

The media came to about 4.6 GB in December 2026. Copying it out fits inside Google's free
100 GB of monthly transfer, so the window costs well under a dollar.

## Know when something stops

`infra/monitor` is a Cloudflare Worker that runs every five minutes outside every machine it
watches. It probes `https://cloud.logdate.app/health`, which proves the server answers through
the tunnel, and `https://logdate.app`. It expects a heartbeat from each machine with free disk
space, whether the server and tunnel containers run, whether PostgreSQL accepts connections, and
whether each GitHub runner is online. (`/health` reports the database state the server saw at
startup, so the database check comes from the heartbeat.) It pushes alerts, six-hourly
reminders and recoveries to an [ntfy](https://ntfy.sh) topic, and retries any it could not
deliver on the next run.

```bash
cd infra/monitor
pnpm install && pnpm exec cf auth login   # once per machine
./setup.sh   # deploy, create the heartbeat token and topic
# On the Studio: write heartbeat.env (see heartbeat.sh), then
./install-heartbeat.sh
```

Subscribe to the topic in the ntfy app on your phone, then send a test with `/test-alert`.
