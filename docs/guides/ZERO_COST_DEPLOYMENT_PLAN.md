# Zero-cost local deployment ? Phase 13.10.B

## Final checkpoint - Phase 13.11

Final consolidation is complete: local synthetic deployment PASS; security/supply
chain BLOCKED; remote CI NOT VERIFIED; public production NOT DEPLOYED/BLOCKED.
See [final acceptance](../../backend/docs/TASK13_FINAL_ACCEPTANCE_REPORT.md) and
[local manifest](../../backend/docs/TASK13_RELEASE_MANIFEST.md). Operating commands and
Phase13.10 evidence below remain valid historical checkpoints; their stop-before-
13.11 wording was superseded by explicit final-acceptance approval. The demo stays
operational; Task14 was not started. No new budget, provisioning or publication.


## Current acceptance ? Phase 13.10.B

Date: 2026-12-10 (Asia/Saigon). **Local production-style synthetic demo PASS;
public/release gate remains BLOCKED.** Owner explicitly authorized local deployment
only. Cost **0 VND**. No cloud resources, tunnel, non-loopback published ports,
paid service, account/payment entry, commit/tag/push or image publication.
**Stopped before Phase13.11.** Phase13.10.A research below is inherited evidence;
its stop-before-B instruction was superseded only by this explicit local approval.

### Local access and exact commands

Demo URL: **https://localhost:18443** (login at `/login`). The verified demo is left running.
From the repository root in PowerShell:

```powershell
python deployment/demo.py start
python deployment/demo.py status
python deployment/demo.py stop
```

`start` reuses the exact pinned local images without building or pulling, validates
files/images/TLS/topology, starts the dedicated project and installs only its
recorded new CA in CurrentUser Root. `stop` gracefully stops only that project,
removes only demo-added CA trust and retains its volume, secrets and backups.
`status` prints the URL/ports and protected viewer-password path without values.
The stop/start launcher sequence and exact CA removal/reinstallation were tested.
Do not use owner launchers or `down -v`, volume pruning or root `.env`.

Sign in as **demo.viewer** using the generated password read privately from the
protected file identified by `status`. Do not paste it into chat or documentation.
This read-only, warehouse-assigned account has product/unit/inventory access;
reporting and administration are intentionally unavailable to that role. The
separate synthetic operator password remains in protected external custody for
private walkthroughs of purchasing, sales and reports. No administrator credential
is published. All sessions created by verification were revoked via accepted
HTTPS logout/logout-all; active owner sessions were never touched.

Local project: `stockflow-prod-demo-cb279e7475ac`. Nonsecret file-only configuration is the ignored
`deployment/.env.demo.local`. Fresh generated DB/JWT/TLS/backup keys, passphrases,
synthetic archives and portability kit live outside the repository under
`%LOCALAPPDATA%/StockFlowDemo-<instance>`. None is a release artifact.
Database URLs always point at the private `postgres` service in the dedicated
Compose network; the owner development database is never an application target.

TLS leaf expires **2026-12-13 12:35:47 Asia/Saigon** (the generated certificate's
recorded expiry is `Dec 13 05:35:47 2026 GMT`). The local CA lasts7 days.
Renew/reissue through the existing controlled TLS procedure before leaf expiry;
normal startup refuses invalid/expired TLS. Do not bypass browser validation or
weaken Secure cookies/CSRF. This short-lived local trust is not public TLS.

### Executed focused checks and measurements

Reused all four hardened Phase13.9 exact image IDs in `deployment/images.lock.json`;
proxy reuses the frontend image. No unrelated rebuild, application/lockfile change,
unsupported upgrade or repeated full regression suite. New reproducible tools:
`deployment/demo.py`, `deployment/verify-local-demo.py`, `deployment/demo-browser.cjs`.

- Clean PostgreSQL volume/init roles,42 successful Flyway migrations and exit0
  migrator; healthy four-service runtime; only proxy binds127.0.0.1 ports18088/18443.
  Backend/PG/management stay unpublished; read-only roots and no-new-privileges.
- Trusted HTTPS login, initial password change through API, bootstrap disabled and
  bootstrap mount/file removed; anonymous/CSRF failures and viewer write/admin denial.
- API-created synthetic unit/product/warehouse/location/supplier/customer,
  purchase/approval/receipt/posting, sale/reservation/issue/posting. Independently
  reconciled20 received at10 VND,5 issued,3 reserved: **15 physical,3 reserved,
  12 available,150 VND value**. Quantity, valuation, dashboard and fulfillment
  reports agree; exact receipt/issue replay has no duplicate economic effect.
- Healthy monitor sample and deliberate stopped-backend detection. No persistent
  service/task, sender or scheduler was activated.
- Graceful shutdown with lifecycle log evidence, no OOM/exit137; restart preserves
  business fingerprints. Applied a temporary pool-size4 configuration using the
  same image/schema, verified authentication, then rolled back to exact image and
  original pool-size5. This is a verified compatible configuration rollback;
  arbitrary binary downgrades/schema reversals remain unverified and prohibited.
- Signed AES256-GCM encrypted backup, authenticated decryption while source DB/API
  stopped, fresh-cluster restore quarantined until validation. Compared business
  tables, Flyway, sequence state, constraints/indexes; refresh sessions revoked;
  fresh DB/JWT/TLS identities and trusted HTTPS login; receipt/issue replays agree.
  Auth session/user security state is intentionally invalidated, not byte-identical.
- Copied public deployment inputs/migrations to an external portable tree, ran its
  copied preflight/Compose with independent secrets/new project/volume, recovered
  into a fresh database, verified login/business behavior, then removed that exact
  disposable project's containers/networks/volume. **Same Docker engine**, not
  independent-host recovery. Primary demo remains intact.
- Local Docker image save/load roundtrip verified all four exact IDs. Archive
  `287,596,032` bytes; SHA256
  `1c5092c22e03d9ed24ef55777e81fcf3f64d3b269ab89c2322a777799e091b15`. No registry was contacted or image published.
- Real Edge browser with TLS errors rejected: viewer login, permitted SPA routes,
  reload/refresh, Secure/HttpOnly/SameSite Strict cookies, CSRF denial and logout.
  No mocked backend, certificate-ignore flag, screenshot, trace or video.

| Measurement | Observed local result |
|---|---:|
| Fresh-volume startup to all healthy |56.523s|
| Graceful whole-demo stop |3.816s|
| Restart to all healthy |51.621s|
| Compatible configuration rollback |33.439s|
| Aggregate RAM,3 post-request samples |470.584?473.007 MiB|
| Aggregate Docker CPU, same samples |0.20?3.32% (100%=one logical core)|
| PG data directory allocated / logical DB size |54,345,728 / 13,589,527 bytes|
| Container writable layers, all demo services |81,920 bytes|
| Sum of4 image logical sizes, shared layers not deduplicated |1,421,100,444 bytes (existing images reused)|
| Transactional dump |0.486s / 399,542 bytes|
| Signed encryption |2.097s / 405,577 bytes|
| Decrypt/authenticate |2.854s|
| Fresh database import |3.734s|
| Restore start to authenticated HTTPS on staged target |60.064s|
| Local image save/load roundtrip |30.243s|

| Trusted loopback HTTPS request | Median | Nearest-rank p95 |
|---|---:|---:|
|`/products?page=0&size=20`|30.609ms|67.157ms|
|`/reports/inventory/quantities`|42.240ms|49.337ms|
|`/reports/inventory/valuations`|37.871ms|72.346ms|
|`/reports/dashboard?includeFinancial=true`|59.651ms|77.338ms|

Latency uses10 sequential authenticated requests per endpoint after one warm-up;
new TLS connection each time. With n10, nearest-rank p95 is the maximum. These
short local warm-image samples include client/network/TLS overhead and are not
concurrent load capacity, production peak RAM, SLA, independent-host RTO or a
comparison against the earlier424?426 MiB trial. Keep the >=2 GiB recommendation;
backup/migration/scanner/OS peaks are outside these steady samples. Shared image
sizes, allocated PG blocks and Windows file lengths measure different things.

### Reproducible provisioning, portability and rollback

For the existing initialized demo, use only `demo.py start/stop/status` above.
`verify-local-demo.py` refuses an existing demo configuration to prevent reseeding.
On a fresh, approved isolated host/tree, load the verified portable images first,
check IDs against `images.lock.json`, retain Docker Compose, existing Python and
the public deployment/migration inputs, then run:

```powershell
python deployment/verify-local-demo.py
```

The focused provisioner chooses free loopback ports/private subnet, creates NEW
external secrets, fresh volume and synthetic accounts, and executes the local
acceptance procedure. Windows CurrentUser trust is supported; another OS requires
its separately reviewed dedicated CA trust process before browser acceptance.
The portable image archive and independent hash are in the private instance kit;
`docker image load --input <portable-images.tar>` was tested locally. No development
volume/dump/env/key belongs in that kit. The public deployment tree is not a second
repository and contains no `.env` secret configuration. Same-engine path relocation
and image import/export do not close the independent-host failure boundary.

Before any upgrade, quiesce demo writers, take/verify/seal a new snapshot and retain
exact prior image/config/migration inventories. A known-compatible configuration
rollback uses its prior file-only settings and guarded recreation of affected
services. For incompatible schema/distro changes follow the new-cluster logical
restore runbook; never downgrade PG on an existing directory, repair migration
checksums, disable constraints or restore over the owner database. Divergent writes
must be reconciled before cutover. The current hardened image set is not rolled
back to vulnerable historical runtime images.

### Operational backup scheduling ? prepared, not activated

The successful synthetic backup/encrypted copy, key/passphrase and authenticated
restore staging remain in protected separate directories on this same host. The
copied portable target's new secrets are retained privately for evidence; its DB
volume is removed. These are **local copies**, not physically disconnected media
or independently held key custody. The protected plaintext backup/staging also
requires verified disk encryption before operational acceptance. No owner backup,
secret or original evidence was modified or exported.

Use the Phase13.10.A schedule specification below and existing guarded backup/
crypto commands. Configure no host task without separate approval. Proposed daily
02:00 local job: verify selected production container/database identity -> acquire
exclusive job lock -> dump -> archive verify -> sign/seal -> authenticate copied
envelope -> retain at least2 known-good encrypted generations (target7) -> bounded
sanitized completion/failure record. A reviewed wrapper, encrypted-retention policy,
independent media handling and observed unattended executions remain open.
`backup-scheduled.py` alone produces plaintext and cannot satisfy this chain.
Monitor backup age<24h, failed/missed/overlapping runs, free disk and certificate
expiry; exercise restart/catch-up and operator acknowledgment before acceptance.
Provisional RPO24h/RTO2h includes media/key retrieval, host preparation and operator
response; the measured same-engine60s recovery excludes those steps.

### Remaining blockers and final owner actions

Public release remains BLOCKED by21 High build-tool CVEs and5 Medium findings,
missing historical-secret provenance, independent-host recovery, physical offline
media, disk encryption, installed/observed operational schedules, actual remote
GitHub Actions and release approval. Phase13.10.A's individual CVE ledger and
official-registry investigation remain unchanged; no supported fixed npm consumer
upgrade has been established and no scan/gate was weakened. Current runtime scan
cleanliness and full regressions are inherited Phase13.9 evidence, not rescanned.

Read the private viewer password locally, run the launcher as needed and stop the
demo when finished. Identify existing independent recovery hardware/media/key
custodian; provide sanitized original secret-scan provenance; arrange supported
build-tool remediation; separately approve persistent scheduling and remote Git
publication/CI when ready. No cloud action is needed. **Do not begin Phase13.11
without a new explicit owner instruction.** Final preservation PASS:47 owner fingerprints,111 release artifacts, accepted
images, existing secrets/dev files, original container/Java identities and328
prior evidence files unchanged; new-source secret scan0 findings. Evidence is
recorded in the implementation report and ignored `backend/logs/phase1310b/`.

## Historical readiness plan ? Phase 13.10.A


Date: 2026-12-10 (Asia/Saigon). **Readiness preparation complete; release BLOCKED.**
Budget: **0 VND**. Stop before Phase 13.10.B; explicit owner approval is required
for that phase. No account, payment entry, resource provisioning, public listener,
registry publication, commit, tag or push was performed. Public hosting is optional.
The A/B subdivision follows this request; task13.md defines the broader 13.10 phase.

## Hosting comparison (official documentation checked today)

Numbers are provider allocations, not StockFlow capacity guarantees. Account,
regional capacity and eligibility have not been verified by signing in. No trial
credits are treated as sustainable funding. Recheck these terms before any later
owner-approved action.

| Option | RAM / CPU | Storage and PostgreSQL persistence | Docker / HTTPS | Assessment |
|---|---|---|---|---|
| Existing local hardware | Reserve at least 2 GiB and 2 logical CPUs for this deployment, separate from development; actual capacity must be checked | Existing disk; dedicate >=20 GiB free for images/data plus separately sized backups; named PG16 volume | Existing Docker Compose; trusted local TLS | **Primary**, controllable zero incremental infrastructure spend; no public exposure |
| Oracle Always Free A1 | Current docs: tenancy total 2 OCPU / 12 GB, 1,500 OCPU-hours / 9,000 GB-hours monthly; proposed single VM 1 OCPU / 4 GB | Up to 200 GB combined boot/block allowance in home region; self-managed PG16 on persistent block storage | Linux ARM64 Docker possible; operate TLS yourself | Conditional future cloud candidate; ARM images and regional capacity unverified |
| Google Compute Engine e2-micro | 1 GiB, 2 visible vCPUs sharing 0.25 sustained CPU | 30 GB-month standard persistent disk; self-managed PG16; no included managed PostgreSQL | Linux amd64 Docker; operate TLS yourself | Reject for strict public zero-spend plan: billing/IPv4/egress exposure, little headroom |
| Render Free | 512 MB / 0.1 CPU per web service | Ephemeral app disk, no free persistent disk; free PG 1 GB, expires after 30 days | Docker supported; managed HTTPS | Reject: memory/CPU, DB expiration, topology adaptation required |
| Koyeb Free | 512 MB / 0.1 vCPU; one instance | 2 GB local SSD, no volume attachment; free PG 1 GB with only 5 active hours | Docker supported; provider HTTPS | Reject: resources, persistence/runtime allowance and billing onboarding |

Oracle resource facts: [Always Free resources](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm).
Older 4 OCPU/24 GB claims are not used. Home-region capacity can be unavailable;
no account/region availability is certified. Oracle's database product is not a
PostgreSQL replacement. Google allocations/regions: [Free Program](https://docs.cloud.google.com/free/docs/free-cloud-features),
[shared CPU specifications](https://docs.cloud.google.com/compute/docs/general-purpose-machines).
Render: [compute plans](https://render.com/docs/compute-plans), [free limits](https://render.com/docs/free),
[Docker](https://render.com/docs/docker). Koyeb: [instances](https://www.koyeb.com/docs/reference/instances),
[Docker capabilities](https://www.koyeb.com/docs), [domains/TLS](https://www.koyeb.com/docs/run-and-scale/domains).

| Option | Bandwidth | Sleep / expiration / reclamation | Card and unexpected billing risk |
|---|---|---|---|
| Local | Existing LAN/internet conditions; no public traffic planned | Owner-managed availability, disk health and certificate expiration | No new card/account; existing hardware/electricity/internet excluded by task budget |
| Oracle | 10 TB/month outbound allowance | No fixed Always Free expiry; idle resources reclaimable after a 7-day utilization window; abandoned accounts may terminate | Card required for identity checks, temporary holds; do not upgrade or use trial-only resources; excess/paid SKUs unacceptable |
| Google | 1 GB/month outbound from eligible US regions, destination exclusions apply | Free allowance has no fixed end but trial stops after 90 days unless upgraded; no inactivity sleep requirement for VM | Payment method required; paid account bills overages; standard public IPv4 currently $0.005/hour beyond one free hour/month; DNS/NAT/LB can add cost |
| Render | Hobby 5 GB/month included; 750 free instance-hours/workspace | Sleeps after 15 min idle; free PG expires day 30; filesystem lost on restart/redeploy | Free service can operate without payment method; excess bandwidth/builds suspend without one, can bill with one; card verification may be requested, then stop |
| Koyeb | 100 GB/month included; excess $0.04/GB | Web scales to zero after 1 hour idle; no durable free app volume; PG active-time cap | Pricing FAQ requires card/$29 hold and describes default Pro prorated charge; reject onboarding under 0 VND |

Billing/policy sources: [Oracle FAQ](https://www.oracle.com/cloud/free/faq/),
[Oracle Free Tier](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier.htm),
[Google Free Program](https://docs.cloud.google.com/free/docs/free-cloud-features),
[Google networking prices](https://cloud.google.com/vpc/network-pricing),
[Render free limits](https://render.com/docs/free), [Render bandwidth](https://render.com/docs/outbound-bandwidth),
[Koyeb pricing FAQ](https://www.koyeb.com/docs/faqs/pricing).
Budgets/alerts do not by themselves cap cloud bills. No suitable public host has
been accepted as an unconditional zero-cost deployment. Static-only hosting cannot
run the JVM and durable PG stack; splitting origins would require a separately
reviewed same-origin proxy design, not relaxed cookies/CORS/CSRF.

## Selected architectures and capacity

**Primary:** existing local single-host Compose, loopback-only HTTPS, isolated
synthetic PostgreSQL volume, dedicated file secrets and private operator account.
**Fallback:** portable recovery onto another already-owned amd64 Linux/Windows
Docker host, same topology and trusted local HTTPS. It requires no cloud account
or domain. That replacement host is not currently available to this session.
**Future optional public candidate:** Oracle A1 1 OCPU/4 GB, only after all security
and recovery gates close and separate account/payment/provisioning authorization.
It is not the accepted fallback. No public DNS/TLS path has been accepted; do not
substitute self-signed public TLS or expose the owner's PC/tunnels.

```mermaid
flowchart LR
  Browser[Local browser] -->|Trusted HTTPS / same origin| Edge[Nginx ingress]
  Edge --> Frontend[Static frontend / web network]
  Edge --> Backend[Spring Boot / application network]
  Backend --> PG[PG16 / private database network / dedicated volume]
  PG --> Backup[Protected backup / signed encrypted envelope]
  Backup --> Offline[Existing disconnected media / separate key custody]
```

Inherited Phase13.9 working-set samples were 423.726?426.336 MiB (one earlier
434.469 MiB sample), not a loaded peak. At 426 MiB, a 512 MiB envelope has only
86 MiB before accounting for host/daemon/native memory, connection growth, queries,
monitoring, TLS, backup and migration peaks. A 0.1 CPU offer is also below the
observed short-run 0.122?0.215 core aggregate, with no startup headroom guarantee.

The current configured simultaneous steady-service limits total 1,152 MiB
(backend768 + PG256 + frontend64 + ingress64); the 512 MiB migrator is additional
during migration. These limits exclude the OS, Docker and monitoring. Thus even
1 GiB is an experimental minimum requiring a measured, reviewed tuning exercise;
**prefer >=2 GiB, ideally 4 GiB for operational headroom**. Do not lower limits to
fit free hosting without startup, auth/business concurrency, slow-query/report,
backup/monitor overlap and OOM/restart verification. Build elsewhere with existing
hardware; Maven/npm/scanners need more than the observed application working set.
ARM64 deployment requires native rebuilds/new image IDs, all-stage scans and the
affected regression/recovery checks. Existing amd64 acceptance does not transfer.

## Security investigation and unresolved findings

Reused exact Phase13.9 scan/SBOM/image evidence; no fresh vulnerability scan or
rebuild is claimed. New read-only registry investigation and a network-disabled,
read-only disposable Node inspection verified actual consumer contracts. Private
records: `backend/logs/phase1310a/{registry-investigation.json,supported-lines.json,actual-consumer-contracts.jsonl}`.

Installed build npm is **11.21.3**; latest official npm is **12.2.3**. Both constrain
tar to `^7.5.22`, glob to `^13.0.6`, minimatch to `^10.2.5`. Installed pacote21.5.2
and node-gyp12.4.0 also require tar7. Current newest tar7 is7.5.24 and glob13 is13.0.7,
already patched in Phase13.9. Newest minimatch10 is10.2.6, but the recorded fixes
require11.x. No supported fixed backport was found. Latest tar8.1.6/glob15.0.3/
minimatch11.0.12 do not satisfy those contracts. Forcing majors or deleting scanners'
package metadata would not establish a secure npm implementation. No production
input was changed because no supported applicable fix was established.
Sources: official [npm metadata](https://registry.npmjs.org/npm/latest),
[tar registry](https://registry.npmjs.org/tar), [glob registry](https://registry.npmjs.org/glob),
[minimatch registry](https://registry.npmjs.org/minimatch).

All **21 High** tar CVEs remain individually OPEN in
[readiness review ledger](../../deployment/phase1310a-security-review.csv) and
[Phase13.9 detailed report](../security/SECURITY_HARDENING_REPORT.md). Recorded fixed version is
8.0.0 except CVE-2026-140240 requiring8.0.2. Build-tool exploitation can compromise
produced assets; runtime absence is not a waiver. Next remediation is a vendor
release/backport satisfying the complete consumer tree, followed by pinned source,
integrity/contract review, clean candidate build, all-stage scans and affected
frontend tests. An alternative package-manager/build redesign needs separate
compatibility evidence; it is not silently substituted here.

| Medium finding | Installed component | Recorded fixed version | Status / risk |
|---|---|---|---|
| CVE-2026-137196 | glob13.0.7 |14.0.6| OPEN; build dependency pattern processing |
| CVE-2026-144291 | glob13.0.7 |14.0.6| OPEN; build dependency pattern processing |
| CVE-2026-118764 | minimatch10.2.5 |11.0.1| OPEN; build pattern matching |
| CVE-2026-140006 | minimatch10.2.5 |11.0.8| OPEN; build pattern matching |
| CVE-2026-140237 | tar7.5.24 |8.0.0| OPEN; build archive processing |

Descriptions above identify affected surfaces, not new exploitability proofs.
No severity was lowered, finding suppressed, lockfile bypassed or gate weakened.
The runtime0 Critical/High result is inherited and point-in-time. Additional risks:

- Original historical-secret report/rule/path and absent commit
  `119c685e4df7080385c41e44f9b5681e31da2d7e` remain unavailable. Current source and23
  reachable commits being clean cannot close that provenance finding. Obtain
  sanitized original evidence; assess scope/revoke real compromised credentials
  through owner-controlled channels if confirmed. Never paste values in chat.
- Genuine replacement-host, disconnected-media and full-disk-encryption evidence
  remains absent. Docker contexts show only local Desktop/default endpoints; WSL
  lists docker-desktop. A second container/cluster on that engine is not host loss.
  No remote credentials or access target was provided; no host was provisioned.
- Installed/observed backups, encryption/offline custody, monitoring, certificate
  renewal and session cleanup schedules remain unverified; remote Actions unrun.
- Realistic loaded resource capacity, ARM compatibility, public abuse resistance,
  demo reset policy and non-admin demo roles require later evidence. Free hosting
  reclamation and DB expiry are availability/data-loss risks, not security waivers.

## Portable synthetic deployment procedure (prepared, not executed)

Follow [production guide](PRODUCTION_DEPLOYMENT_GUIDE.md) for exact provisioning
and bootstrap controls. Execute only in an owner-approved isolated local drill;
these instructions do not authorize release or Phase13.10.B.

1. Verify clean candidate identities in `deployment/images.lock.json`, inventory
   all resources and free disk/RAM, keep accepted tags/artifacts. Transfer only
   reviewed source/config templates and, when needed, `docker image save` archives
   of exact candidate images with independent SHA256. Use local encrypted media;
   no registry push. Check platform/image IDs after `docker image load`. Never
   export Docker volumes, root `.env`, keys or development dumps.
2. Use a NEW project `stockflow-prod-demo-a` and NEW external secret directory:
   `python deployment/secretctl.py provision-local --directory <new-private-directory> --env-file deployment/.env.demo-a.local --project stockflow-prod-demo-a --bootstrap-user initial.operator`.
   Never reuse an existing directory/env file. Review only nonsecret paths, ports,
   subnet, candidate IDs and localhost origin against `deployment/.env.example`.
3. Run `python deployment/preflight.py --env-file deployment/.env.demo-a.local`.
   Establish trust for the dedicated local CA on the demo client; validate chain,
   SAN and expiry without certificate-ignore flags. Provisioner certificates are
   short-lived (CA7 days/leaf3 days), not an unattended certificate solution.
4. Guarded startup: `python deployment/stack.py --env-file deployment/.env.demo-a.local --bootstrap up -d --no-build --wait --wait-timeout 180`.
   Migrations run only through the migration identity on the new dedicated volume.
   No backend/PG/management port is published. No owner data is imported.
5. Privately obtain the generated initial password from its protected file, change
   it through HTTPS, and recreate backend without `--bootstrap` as documented.
   Verify bootstrap false and mount absent, then retire only that new bootstrap
   password file. Keep administrator access private; create separate restricted
   synthetic demonstration users using accepted permission/warehouse controls.
6. Populate through accepted authenticated UI/API, preserving audit/transaction
   behavior, never direct SQL seeding or existing database restore. Use names
   `DEMO-A`, fake contacts and reserved example domains; no real people/addresses.
   Create warehouse/location, unit/category, product `DEMO-SKU-A`, supplier/customer.
   Receive20 units at10 VND/unit; issue5; reserve3 of remaining15. Independently
   expect physical15/reserved3/available12/value150 VND for a simple no-tax/no-fee
   scenario. Verify posting/audit records and same-key receipt/issue replay causes
   no additional movements/value. Use fresh UUID keys for distinct transactions.
   Add a second warehouse and draft transfer/adjustment/stocktake for guided demo;
   run posted variants on separate synthetic stock and reconcile separately.
7. Demonstrate permitted reads/reports and denial of administration/financial or
   other-warehouse actions for the restricted viewer. Do not publish admin login,
   invite credentials, logs, dumps or tokens. Public mutable demo permissions/reset
   and abuse controls need separate review; prepared data is not public acceptance.
8. Record sanitized results/quantities and exact image/config hashes, take/verify
   an encrypted synthetic backup, test `stop`/`start` persistence and health.
   Use `stack.py ... stop`, `start`, `ps`, `logs --tail 100`; logs stay private.
   Routine shutdown uses `down` WITHOUT `-v`; no global prune/volume deletion.
   Reset by a new project/volume and fresh synthetic provisioning; never truncate
   immutable evidence or reuse owner volumes. Prior drill evidence is inherited.

## Encrypted offline backup and operational scheduling acceptance

Reuse Phase13.9 authenticated CMS encryption (RSA3072 signature + AES256-GCM,
OAEP/SHA256),10 crypto guards and encrypted second-cluster restore evidence.
No surviving owner backup is copied or modified in this phase. A plan cannot
certify media custody. Use [backup guide](../operations/BACKUP_AND_RECOVERY_GUIDE.md) and
[recovery runbook](../operations/DISASTER_RECOVERY_RUNBOOK.md) with these prepared steps:

```text
python deployment/backup.py init-storage --storage <new-protected-storage>
python deployment/backup.py provision-reader --container <verified-demo-pg-id>
python deployment/backup.py backup --container <verified-demo-pg-id> --storage <new-protected-storage>
python deployment/backup.py verify --manifest <new-completed-manifest>
python deployment/backup_crypto.py keygen --directory <new-independent-key-directory> --password-file <protected-independent-passphrase-file>
python deployment/backup_crypto.py seal --manifest <new-completed-manifest> --certificate <key-dir>/recovery.crt --key <key-dir>/recovery.key --password-file <protected-independent-passphrase-file>
python deployment/backup_crypto.py unseal --manifest <offline-sealed-manifest> --destination <new-recovery-staging> --certificate <trusted-certificate> --key <recovery-key> --password-file <protected-passphrase-file>
```

Create the passphrase using an existing CSPRNG into protected storage without
terminal output; use32?72 random characters. Ciphertext, encrypted private key,
passphrase and trusted certificate fingerprint require separate custody. Copy
only the new encrypted pair to existing removable media, verify its digest,
disconnect it physically and test retrieval/decryption on the independent host.
Do not remove plaintext before authentication/restore succeeds and retention is
approved. ACLs do not replace full-disk encryption; collect read-only encryption
status for both source and replacement disks. No disk setting is changed here.

Prepared schedule specification (not installed): dedicated least-privilege OS
operator with explicit Docker authority, absolute Python/repository paths,
repository working directory, no interactive secrets, no overlap, bounded logs,
nonzero exit alerts and startup catch-up. Docker authority is itself privileged.

| Job | Proposed cadence (Asia/Saigon) | Required evidence |
|---|---|---|
| Backup + verify + seal | Daily02:00; keep7 valid generations, minimum2 | First unattended completion plus next day's completion, signed/encrypted manifests, exit0, backup age<24h; failure prevents retention |
| Offline copy | After each successful generation when operator/media available | Authenticated copied generation, separately held key/passphrase, disconnection and retrieval record; disclose longer off-host RPO if less frequent |
| Monitoring | Every60s, single instance | `monitor.py --env-file <demo-env>` exit0/2; test service/DB down, threshold2 and operator acknowledgment |
| Backup-age/free-disk watchdog | Every15min | Missing/corrupt/late backup alerts; disk threshold from monitoring config; no automatic data deletion |
| Session retention | Daily03:00, after healthy backup | Preview `session-retention.py --env-file <demo-env>` first; owner-approved `--apply`; bounded eligible-family deletion, never audit/live families |
| TLS expiry / renewal | Daily check; renew before expiry | Trusted chain/hostname plus renewed cert/reload check; short-lived local certs require operator action before3-day leaf expiry |
| Recovery rehearsal | Monthly and after incompatible image/schema changes | Independent-host encrypted restore and signed operator acceptance |

`backup-scheduled.py --container <verified-demo-pg-id> --storage <protected-storage> --keep 7`
provides plaintext dump/verify/retention only; **it does not seal or copy offline**.
For production scheduling, a reviewed OS wrapper must chain backup -> verify ->
seal -> authenticate copied envelope -> retention, checking every exit status
and holding one lock through completion. Do not run plaintext-retention first
and assume encrypted retention happened. Failed encryption/copy must preserve
last known-good generations. The wrapper and installed-job evidence remain open
until the approved demo target/media/operator exist. Test scheduler identity,
restart/missed-run behavior, duplicate lock, bad target, missing key, disk full,
corruption and notification delivery; retain sanitized evidence. Never register
an Actions schedule or unattended job against development infrastructure here.

Use a provisional **RPO24h / RTO2h** target for this readiness plan; earlier guide
60-minute figures are historical planning targets. Neither is measured operational
acceptance. Full elapsed RTO includes finding media/keys, provisioning, decryption,
reconciliation and operator response, not merely the inherited58.750s warm-host
restore-to-login sample. A missed daily backup can exceed24h; alert and disclose it.

## Rollback and replacement-host recovery

Before upgrade: quiesce synthetic writers, record a consistent business baseline,
backup/seal/verify it, save exact previous image IDs/configuration/migration
inventory. Keep old isolated project intact. Compatible app rollback restores
reviewed image/config references and recreates only affected services through
preflight. Never downgrade PG binaries onto a changed distro/locale volume.
If schema compatibility is uncertain, stop and restore the prior generation to a
NEW quarantined cluster; no migration repair, constraint bypass or destructive
volume replacement. Reconcile writes since backup explicitly before cutover.

Replacement-host acceptance requires physically separate existing hardware (or
an independently administered already-available VM/engine with separate failure
and storage boundary), with source host unavailable during restoration. None was
available; do not count the accepted same-engine second cluster as this drill.
On the target: verify media/certificate digest, load reviewed platform-compatible
images, generate fresh DB/JWT/TLS secrets, create NEW project/volume and restore
with `backup.py restore --container <new-pg-id> --manifest <authenticated-manifest> --target sf_recovery_<random-hex>`.
Keep runtime CONNECT denied until Flyway/roles/ACLs/business fingerprints,
sequences/constraints/indexes, old-session revocation and post-snapshot RBAC
reconciliation pass. Use fresh issuer/signing context; explicitly configure the
backend recovery DB overlay only after validation. Verify trusted HTTPS login,
limited-role access, original idempotent replay and expected quantities/value.
Record total outage/loss and reset backup schedule container ID/database lineage.
Retain original encrypted artifacts and old project; reopen only after acceptance.

## Remote GitHub Actions acceptance (instructions only)

After separate publication approval and historical-secret resolution, owner must:

1. Confirm repository visibility and current billing. Use standard public
   `ubuntu-24.04` runners only, no larger/private paid runners; keep
   `CI_ZERO_SPEND_CONFIRMED` unset/false so optional caching/artifact uploads stay
   disabled. [GitHub billing](https://docs.github.com/en/billing/concepts/product-billing/github-actions)
   confirms public standard runners are free; storage/other runners can bill.
2. Review/sanitize the exact candidate diff and existing allowlists. Authorize
   commit/push separately; this phase performs neither. `ci.yml` triggers on a PR
   or main push, not manual workflow_dispatch. Never add production secrets.
3. Observe the run for the exact commit: policy/actionlint, current/reachable-history
   secret scan, full backend447 regressions, frontend52 unit/selected browser cases,
   image builds, trusted-HTTPS isolated smoke, npm audit and actual build/runtime
   Trivy gates. Record run URL/SHA/attempt/tool DB timestamps/counts and cleanup.
   Counts are inherited expectations, not a guarantee of future suite size.
4. Expect the present build-stage High gate to fail; skipped/cancelled/local runs
   and uploaded workflow YAML are not green acceptance. Resolve findings, rerun
   the affected commit, and inspect every required stage before claiming success.
5. Keep `LOCAL_DELIVERY_GATE_ENABLED` false until required reviewers, prevention
   of self-review, main-only restrictions and no admin bypass are verified on
   `local-delivery-review`. Release-review records a candidate only; it deploys
   nothing. Never bypass protection because a free account lacks a feature.

## Exact owner actions / stop point

1. Provide sanitized original secret-scan provenance (rule/path/commit/report)
   through an appropriate protected channel; assess any actual exposure.
2. Wait for supported upstream build-tool fixes or explicitly commission and
   validate a replacement build approach. Require0 applicable High/Critical;
   review/accept remaining Medium findings only after a documented assessment.
3. Identify an already-owned independent recovery host and disconnected media,
   protected key/passphrase custodian and disk-encryption evidence. No purchase.
4. Explicitly approve Phase13.10.B for the isolated local synthetic demo only;
   nominate the operator and dedicated paths/ports/host. This does not authorize
   public deployment or waive unresolved release gates.
5. In that authorized environment, execute the documented synthetic/backup/
   independent recovery checks and approve/install/observe operational schedules.
6. Separately authorize sanitized Git publication and actual remote Actions
   acceptance when ready; preserve all open security gates on failed runs.

No owner credentials or payment details should be sent in chat. No cloud account,
card entry, provisioning, domain purchase, public deployment or image publication
is required for the selected primary/fallback. **Stopped before Phase13.10.B.**
