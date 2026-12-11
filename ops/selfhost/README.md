# Net Plus self-hosting: actual status, 2026-12-09

## Compact runtime activated on the shared server

The six-service profile is now running in **synthetic staging**, not merely
prepared. `activate_compact_staging.py` requires a fresh verified cold snapshot,
the three known disposable synthetic Auth accounts, preserved database/Auth/
Storage/RLS/RPC fingerprints, unchanged environment keys and nine active customer
services. Configuration rollback is automatic if activation checks fail. It does
not import Cloud records, modify customer systems or enable commercial sales.

All six containers run in `netplus-staging.slice` using systemd cgroup v2.
The verified aggregate CPU quota is `75000 100000` (0.75 of one CPU, at most
18.75% of four CPUs). CPU/IO weights are 25. MemoryHigh is 768 MiB; MemoryMax is
1408 MiB including group overhead. Per-container no-swap caps sum to 1344 MiB;
aggregate MemorySwapMax is zero. At 18:31 UTC `memory.current` was 476,323,840
bytes (about 454 MiB), aggregate swap was zero and OOM counters were zero. This
is a point-in-time synthetic measurement, not a promise of zero resource use or
customer-load capacity. The policy is copied into the staging root so encrypted
backups retain it; install that unit on a replacement host before recovery.

Seventeen real HTTP/WebSocket checks passed after applying the aggregate cap:
password login, customer RLS, manager AAL1 denial, private receipt upload/download
without imgproxy, cross-customer denial, bad-quote rejection without wallet
mutation and authenticated Realtime subscription to orders. The test only rotates
the three disposable fixture passwords and leaves enrolled MFA factors intact.
It neither bootstraps a schema nor reruns migrations. Fresh encrypted backups
were taken before changes and after the compact runtime checks.

The final compact cold snapshot was restored to the isolated recovery project
on loopback port 18183. Database/Auth/RLS/RPC fingerprints, keys and Storage bytes
matched; recovery containers were then removed and the original six-service
staging stack restarted healthy. Its encrypted off-server copy on the authorized
Windows computer was verified against the same final snapshot ID. Four existing
customer website HTTPS endpoints responded 200, and all nine monitored customer
services remained active. Final sanitized evidence is in
[compact live](evidence/2026-12-09-compact-live.json). The final measured cgroup
memory was about 470 MiB; swap and OOM counters were zero. There was no load test
with real customers or production traffic.

Production remains on Supabase Cloud. DNS for `netplus-staging.novatechsoft.com`
and `netplus.novatechsoft.com` did not resolve during this execution. Existing
Google OAuth and Cloudflare access fields are still absent from the private
access file. Public HTTPS, real Google sign-in, filtered Cloud import with
reconciliation, imported manager MFA and Android device acceptance remain
necessary before a customer cutover. Compact staging success is not that cutover.

## Measured compact staging candidate

The earlier 20 GiB/4096 MiB threshold belongs to the conservative full-stack
deployment procedure in `preflight.py`; it is not the size of the application
database or a proven universal Supabase minimum. It remains unchanged for that
procedure. It must not be used to claim a compact deployment is impossible.

A read-only measurement at 18:15 UTC found the synthetic database at 13,899,443
bytes, the staging tree at 73,162,752 bytes, and all `/opt/netplus` data/tools/lab
artifacts at 311,812,096 bytes. Eight running staging services reported about
533.4 MiB combined Docker memory usage at idle; their configured memory caps sum
to 1728 MiB. Image sizes are separate from data: the sum of the eight uncompressed
image sizes is approximately 3.45 GiB, an upper bound because layers can be shared.
Root free space was then about 7.44 GiB; its increase was observed, not caused by
this sizing check. Evidence: [lightweight sizing](evidence/2026-12-09-lightweight-sizing.json).

`compact_staging.py` prepares, but does not deploy, a six-service candidate from
an existing isolated staging YAML. It keeps PostgreSQL 17.12, Auth/TOTP, PostgREST,
the private gateway, Storage and Realtime. It omits Studio/meta, Edge Runtime and
image transformation. The app uses object upload/download and client-supplied
JPEG artwork without transformations; it also uses Realtime, so Realtime is
retained. The legacy account-assistance Edge route is unavailable in this profile.
It must not be used by a client that requires that route or image transforms.

The candidate retains existing memory/no-swap caps (1344 MiB total), database
image, JWT settings, mounts and private port. No SQL, RLS or financial functions
are changed. It refuses Production, public ports, changed MFA settings and
unresolved service dependencies. It cannot replace an existing file. Generated
YAML must remain private and outside this source tree.

Removing the two optional running services reduces the logical image-size sum
to approximately 2.54 GiB and the measured idle memory estimate to about 445 MiB.
This is a candidate estimate, not a measured six-service runtime. The files of
already installed images remain on disk until a separately reviewed cleanup;
this renderer neither stops containers nor deletes images. A 5 GiB initial
application allocation is worth testing with explicit data/log/backup budgets;
1-2 GiB for this unchanged stack is not established. Host free reserve, encrypted
backup/restore space, database WAL and future receipts must be counted separately.

Nine local preparation/compact-safety tests passed. Real-data import, imported
MFA, OAuth/HTTPS, device acceptance and runtime/storage/Realtime tests of this
candidate remain separate requirements. Existing `start_staging.py` supports the
eight-service profile only and deliberately refuses this candidate. No production
deployment or reduction of the full-stack gate is authorized by this profile.

## Live dashboard and capacity follow-up, 17:10 UTC

Owner dashboard access is now verified in the in-app browser for ArianaGame,
organization Novatic, project `wplwkxppjsiddwkjwlot` (Healthy). Chrome's Ali
profile remained a separate account without project access. Google and Email
providers are enabled; Google client ID and masked secret fields are populated.
No credentials were revealed, exported or copied. Nonce skipping and email-less
Google accounts are disabled. TOTP and the AAL1 duration limit are enabled.
The sole allowed redirect is the existing Android production callback; Site URL
is `http://localhost:3000`. The dashboard lists no Auth Hooks or deployed Edge
Functions. These observations do not verify existing Google login or imported MFA.

A fresh read-only full-stack preflight failed: 2762 MiB available RAM and
5.78 GiB free disk, against requirements of 4096 MiB and 20 GiB. Real-data API
staging import and production cutover remain blocked on capacity. No production
settings, accounts, credentials or migrations changed. Six preparation/isolation
tests passed locally using PyYAML installed outside source; Android tests remain
unverified because Java was unavailable. Sanitized evidence is in
[dashboard-preflight](evidence/2026-12-09-dashboard-preflight.json).

Production has **not** been migrated. Supabase Cloud is retained. The API staging
stack still contains synthetic fixtures. A separate disposable offline SQL lab
has now restored and reconciled the real Cloud database; this is not a production
cutover or proof that imported accounts can log in through self-hosted Auth.

## Real Cloud backup and recovery update

Database access now works using the private credential file, verified Supabase CA
and an SSH tunnel through Contabo. Direct access from Windows disconnected before
authentication, so that route was not treated as an incorrect-password result.
The source is PostgreSQL **17.12**, with 55 Auth/public/Storage tables, 38 public
RLS policies and 39 public functions. Source inventory transactions are explicitly
read-only and repeatable-read; no production account or financial mutation ran.

The initial PG17.6 archive tool exposed a `pg_attver` compatibility failure on the
older target. The reviewed official replacement image is
`supabase/postgres:17.12.0.006@sha256:1fe65f6411963e7aee04b9bbf4dbec784879cf179e447ca54b040454bb01e6a7`.
It was pulled and verified to report PostgreSQL 17.12. `prepare.py` now pins this
patch image as an explicit override to the otherwise pinned upstream stack.
The synthetic API staging stack was also upgraded to this image after a verified
cold backup. All eight services became healthy and the before/after fingerprint
covering database/Auth rows, RLS and RPC stayed identical. Rollback uses the full
pre-upgrade cold snapshot, never an old binary against upgraded data files.
Source and target use different collation settings, so reconciliation hashes now
sort row JSON with explicit `COLLATE "C"`; locale-dependent hash ordering caused
a false difference in `storage.migrations` and was corrected.

`backup_cloud.py` made a full custom logical archive using an exported read-only
snapshot held by `inventory_cloud.py`. The offline lab restored it with PG17.12:
**all 55 table content fingerprints matched**, and the 38 policies/39 functions
were restored. This lab creates reserved role names as NOLOGIN placeholders and
has no network/ports; it tests archive recovery, not live API role permissions.
Its tmpfs container is removed by exact ID and label in `finally`.

The matching archive SHA256 is
`ab0b8c1a39a4eaaeaa9649be07f1464d949ecb5c9305b2711e8995e28448fc87`.
The encrypted repository was copied to `F:\NetPlusBackups\snapshots-cloud`, checked
with restic, then decrypted in a private temporary Windows recovery drill. Its
recovered archive hash matched; temporary plaintext was removed, ciphertext kept.
Evidence is recorded in `F:\NetPlusBackups\cloud-recovery-evidence.json`.

Cloud-source backup is separate from staging backup. The installed
`netplus-cloud-backup.timer` runs at 01:45 Kabul plus up to 15 minutes jitter;
`NetPlus-Cloud-Encrypted-Offsite-Pull` runs at 03:15 local time and user logon.
The Windows task was actually run with exit 0. Status is in
`F:\NetPlusBackups\latest-status-cloud.json`. The source repository and private
diagnostics are under `/opt/netplus/lab-private/cloud-source-encrypted` and
`/opt/netplus/cloud-source-private`. No secret is embedded in task arguments.
The same computer-online/user-signed-in and disk-growth limitations below apply.

The full archival dump includes platform internals. Do **not** load it directly
into a running self-hosted API database: the production migration still requires
the documented Supabase filtering, Auth/Storage compatibility and runtime tests.
Google OAuth and Cloudflare credentials remain absent from the private file.
No privileged Storage key is requested now because source inventory found no
Storage objects; that conclusion must be refreshed before final cutover.

## Existing application

The existing Android 1.2.0/versionCode 6 application remains intact:
`com.aistudio.arianagame.k7m2px`. All 142 files in the original SHA256SUMS
still match. No APK, signer, branding, package ID or release guard was changed.

Kotlin/Jetpack Compose screens call ArianaViewModel and ArianaRepository.
Room caches backend data; its live cache filename is derived from the backend
URL. Supabase Kotlin clients provide Auth/PKCE, PostgREST, Storage and Realtime.
Google customers and password/TOTP managers have distinct authentication flows.
Sixteen SQL migrations implement application tables, RLS, manager authorization,
catalog visibility/availability, quote-bound checkout and financial RPCs.
Authoritative wallet mutations happen in server transactions, with idempotent
deposit approval, purchase and cancellation. The account-assistance Edge function
is supplementary and must not be assumed to be the active production ingress.
Only public API configuration belongs in Android; private backend keys do not.

## Installed staging

- Location: `/opt/netplus/staging`, private directory and environment file.
- Compose project: `netplus_staging`; gateway **127.0.0.1:18181** only.
- Pinned upstream: Supabase `self-hosted/v0.8.6`, commit
  `d65dacdb74d173f73839c98c09d74ddcc88a6502`.
- Eight services: PostgreSQL 17.12, GoTrue, PostgREST, Envoy, Storage, imgproxy,
  Realtime and Edge Runtime. Studio/meta optional admin profile is not started.
- Independent mounts/network; no published database port, no public Studio.
  Staging aggregate memory limits total 1728 MiB, with no container swap.
- Scoped Compose binary `/opt/netplus/tools/docker-compose`; existing Docker,
  native PostgreSQL, MariaDB and customer application services were not upgraded.
- All sixteen source migrations applied only to new synthetic staging.
  Google provider remains disabled pending existing OAuth credentials and HTTPS.
  TOTP, JWT validation and RLS are enabled.

This is a capped lab, not a production capacity certification. Cleanup recovered
approximately 3.6 GB. Free space peaked near 11.27 GiB before image pulls;
approximately 6.96 GiB remained after installation/restore drills. Four CPU cores,
7941 MiB total RAM and approximately 3.3–3.8 GiB available RAM were observed.
Swap is heavily occupied. The full-profile preflight requires 20 GiB disk and
4 GiB available RAM; current resources do not pass that production gate.

Cleanup removed reproducible package caches, disabled Snap revisions, and only
generated node_modules/.next trees from four verified inactive website releases.
Current releases, referenced dependency symlinks, designated rollback releases,
all customer databases and necessary backups were preserved. Approximately
2.5 GB in another site's trash remains untouched because uniqueness/necessity
could not be disproved. Root audit records are under
`/var/backups/netplus-migration-20261209/cleanup-phase{1,2}.json`.

## Evidence and limits

Sanitized evidence is in [2026-12-09-staging.json](evidence/2026-12-09-staging.json).
Private diagnostics remain under `/opt/netplus/staging-operations`.

- Six preparation/isolation unit tests passed.
- Five existing backend suites passed against real isolated PostgreSQL 16,
  followed by logical dump/restore and a matching financial/RLS/RPC fingerprint.
- Thirty-five actual Supabase HTTP checks passed: password sessions, manager
  AAL1 denial, real TOTP enrollment/challenge/AAL2, customer RLS, preview purchase
  denial, private receipt upload/download and cross-customer denial, deposit
  retry without double credit, order replay without double debit, stale quote
  rejection, and refund using the original price exactly once.
- Full cold staging backup restored to a different Compose project on private
  port 18183. All eight restored services became healthy. Application/Auth/Storage
  records, RLS and RPC fingerprint matched; config/keys/Storage file bytes matched.
  Restored services were then removed and original staging restarted successfully.
- Nine monitored existing services remained active.

Not verified: real Cloud data completeness, existing customer Google login,
existing manager MFA factor portability, SMTP, public DNS/HTTPS, Android device
acceptance, Realtime client subscriptions, or production performance. JVM/Android
tests could not run with the required JDK 21/Android SDK absent. Three supplied
test scripts also reference tools absent from the source bundle; this is not a
claim that the entire original test suite passed.

## Free automatic encrypted off-server backup

Server restic repository: `/opt/netplus/lab-private/full-staging-encrypted`.
Password is outside source, mode 600. Every persistent staging bind mount,
including PostgreSQL physical data and encryption configuration, Storage, Edge
functions and environment configuration, is included in a consistent cold backup.
Only staging briefly stops; `finally` restarts it. Repository read checks run.
Shared locking prevents export during mutation. Production is not targeted.

Installed systemd timer `netplus-staging-backup.timer` runs daily at 02:15 Kabul
plus up to 15 minutes jitter. Its service was executed successfully (exit 0).
The server repository alone is **not** off-server protection.

Authorized computer destination: `F:\NetPlusBackups`, ACL restricted to current
Windows user and SYSTEM. `NetPlus-Staging-Encrypted-Offsite-Pull` runs at 03:00
local time and at that user's logon, with missed-run/retry settings. The installed
worker uses existing SSH host verification, copies only an encrypted archive,
checks transport SHA256 and every restic data pack, and rejects snapshots older
than 48 hours. The private decryption password is stored separately from archives
inside that restricted directory. No password is embedded in the task or source.

The task was actually launched and exited 0; `latest-status.json` records its
snapshot and verification time. An earlier synthetic SQL/receipt off-server
restore on this computer also passed file hashes. Full Linux stack recovery was
tested on the server from the same encrypted repository whose copy was verified
on Windows; the Linux stack was not executed on Windows.

The computer must be powered on, online and the configured user signed in.
This does not provide an always-online backup destination or an independent
second computer. There is no automatic backup deletion/pruning yet; disk reserve
guards stop work before low space. Keep the password in an owner-controlled
recovery location; losing all copies prevents decryption. Review
`latest-status.json`, `last-error.json`, Task Scheduler and server timer failures.

## Access needed and remaining migration gates

Initially no usable management credential was found in the provided project,
relevant environment variables or conventional Supabase/Cloudflare CLI settings.
The owner has since supplied the database password privately; database access and
real backup/recovery now work. OAuth and Cloudflare access remain missing. Browser
inventory failed because its native/browser access hosts are unavailable; existing
signed-in accounts therefore could not be inspected. This does not prove those
accounts do not exist on the user's computer.

A restricted empty template is prepared OUTSIDE SOURCE:
`C:\Users\PARSA COMPUTER\.netplus-private\migration-access.env`.
Fill existing credentials there, never in chat or source:

1. Supabase Dashboard > Connect: Session pooler connection string and existing
   database password, in separate fields. Settings > API Keys: an existing secret
   server API key or legacy service_role key for Storage export. An account-wide
   management token is not requested initially. If deployed function/config
   inventory later requires a separate access grant, request it with its scope.
2. Cloudflare > My Profile > API Tokens: DNS edit access scoped to the existing
   `novatechsoft.com` zone, and its zone ID. Authoritative DNS is Cloudflare;
   changing local server DNS would not create the required public record.
3. Google Cloud > Google Auth Platform > Clients (or APIs & Services > Credentials):
   existing web OAuth client ID and its saved secret, or existing saved client JSON
   placed in the private folder. Current Google clients generally do not reveal or
   redownload existing secrets after creation. If unavailable, report the missing
   secret; do not reset/delete an active client or its existing secret.

Next execution must inventory live schema/extensions/version, exact row counts,
financial totals and object hashes; take a verified source backup; restore to a
new isolated migration staging root; transfer Storage via supported APIs; preserve
Auth identities and validate MFA encryption compatibility. A synthetic new TOTP
test does not establish that imported factors can be decrypted. Do not remove
factors, weaken MFA, or overwrite current staging blindly to hide incompatibility.

Configure new DNS/HTTPS and provider callback URLs while retaining the existing
production OAuth redirect. Test real intended Google flows and imported manager
MFA, RLS, all financial invariants and recovery, then build/test a staging Android
app with the supported SDK and no production signer. Resolve disk/RAM capacity
before production data import. Keep staging and production roots, projects,
keys, ports and backup policies separate. Production backup needs a separate
reviewed worker; current automation targets staging only.

## Cutover and rollback boundary

Before owner approval: produce import reconciliation, exact app/device acceptance,
off-server production backup/restore proof, public HTTPS/security checks and a
resource assessment. Prepare a release using the permanent production signer and
an explicitly reviewed update to backend release allowlists; never bypass gates.

Only after explicit approval: stop financial writes for final consistent source
export, reconcile final deltas and Storage, switch the approved app/API routing,
and test. Retain Supabase Cloud and pre-switch configuration.

Rollback before any new-server financial writes can restore old routing/app
configuration. If the new server has accepted writes, stop both write paths and
reconcile/export those transactions before rollback; simply pointing clients to
the older Cloud database would lose money/order history. Keep one financial write
authority at a time. Never allow old APK clients to keep writing to stale Cloud
while new clients write independently to the new database.

Official procedures:
[Docker self-hosting](https://supabase.com/docs/guides/self-hosting/docker),
[Platform restore](https://supabase.com/docs/guides/self-hosting/restore-from-platform),
[Storage transfer](https://supabase.com/docs/guides/self-hosting/copy-from-platform-s3).
