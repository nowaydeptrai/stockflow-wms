> Approved scope (2026-12-12): [Local/Demo Ready](../release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md) is not [Production Ready](../release/PRODUCTION_READINESS_BACKLOG.md). The exact verified public demo CA is now installed in CurrentUser Root under explicit owner approval; LocalMachine/unrelated roots are unchanged. The launcher remains file-scoped and ordinary Edge UI acceptance is pending because browser/native automation is unavailable. CA expiry is 2027-12-12 and leaf expiry 2027-03-12 (UTC+7). See the [reversible trust procedure](../operations/DEMO_CA_TRUST_PROCEDURE.md). Older trust statements/dates below are historical. Do not use the adjacent unencrypted-issuer signer with the separate encrypted issuer. No production or external deployment is authorized.

> Current closure update (2026-12-12): see [Task 13 closure](../release/TASK13_CLOSURE_REPORT.md) and [remaining blockers](../release/TASK13_REMAINING_BLOCKERS.md). The original npm CVEs and missing-baseline-CI statements below are historical. New demo leaf renewal and current-user job verification are scoped results; independent recovery/custody and owner decisions remain open.

# Deployment guide — production controls through Phase 13.9

## Phase 13.11 final local acceptance and safe TLS renewal

Local deployment is accepted for synthetic demonstration only; **v0.13.0 release
remains BLOCKED**. The [final acceptance report](../../backend/docs/TASK13_FINAL_ACCEPTANCE_REPORT.md)
separates local deployment, security/supply chain, remote CI and public production.
The demo stays operational at https://localhost:18443. Existing launcher commands
below remain valid; no restart, image rebuild or live key rotation was performed
for final acceptance. Final net-zero transfer/adjustment/counting checks retained
15 physical / 3 reserved / 12 available / 150 VND. Temporary verification accounts
were disabled and their sessions revoked; the permanent demo viewer remains usable.

The served leaf was checked with required chain/hostname verification and matches
the configured leaf. TLS1.3 was negotiated. Leaf expiry: **2026-12-13 12:35:47
Asia/Saigon**; CA expiry: **2026-12-17 12:35:46 Asia/Saigon**. Check both before
operation; effective validity ends at the earlier expiry. A new localhost leaf
was issued/verified in a separate protected rehearsal directory using the current
CA, without rotating the live certificate. The rehearsal's newly generated private
leaf key was deleted; existing CA/JWT/TLS keys were untouched.

While the current leaf and CA are STILL VALID and the issuing CA key is available,
perform an owner-controlled leaf rotation before expiry (allow at least 6 hours
for diagnosis; do not wait for failure):

```powershell
python deployment/preflight.py --env-file deployment/.env.demo.local
$tlsGeneration = Join-Path $env:LOCALAPPDATA ("StockFlowDemo-TLS-" + [guid]::NewGuid().ToString("N"))
python deployment/secretctl.py rotate --env-file deployment/.env.demo.local --kind tls --directory $tlsGeneration
python deployment/preflight.py --env-file deployment/.env.demo.local
python deployment/demo.py status
python deployment/monitor.py --env-file deployment/.env.demo.local
```

The existing tool signs with the dedicated local CA, creates new key/cert files,
updates file paths and recreates only the demo proxy. Retain the previous
certificate/key generation until successful chain/hostname/login validation.
CA trust remains the same; the launcher pins the CA hash. Independently validate
the served leaf/expiry and sign in through a normally validating browser after
rotation. A healthy HTTP liveness probe alone does not certify the new TLS chain.

**Expired leaf, expired/missing CA key or CA replacement:** normal rotation runs
full preflight first and intentionally cannot bypass expired inputs. Stop only
the demo with `python deployment/demo.py stop` (stop does not require valid TLS).
Do not alter certificate validation, system clock, Secure cookies or CSRF. Arrange
a reviewed new CA/leaf generation and exact launcher state/trust update while
stopped; retain DB/JWT/backup identities and volumes. The current automatic workflow
supports leaf rotation, not automatic CA rollover or unattended renewal. Do not
re-run one-time provisioning against the existing configuration to repair TLS.
No renewal/scheduling task was installed. Reopen only after preflight, served
certificate/hostname/expiry, health and authenticated browser checks pass.

Repository reproducibility correction: `.gitignore` now exposes only the public
`deployment/secrets/backend-start.sh` and `pg-client.sh` helpers. All other files
under that directory, owner key directories, env files and evidence remain ignored.
These helpers' bytes and runtime mounts did not change. This corrects a fresh
checkout omission; it does not authorize committing or publishing the candidate.


## Accepted local deployment checkpoint - Phase 13.10.B

**Local synthetic demo PASS; public/release gate remains BLOCKED. Cost0 VND.**
The explicit owner instruction authorized this isolated local deployment only.
**Stop before Phase13.11.** See [executed evidence and measurements](ZERO_COST_DEPLOYMENT_PLAN.md)
for the full local procedure, scope limits, retained security findings and owner actions.

Access **https://localhost:18443/login**. From the repository root:

```powershell
python deployment/demo.py start
python deployment/demo.py status
python deployment/demo.py stop
```

The demo is left running and healthy. `status` identifies the protected local
password file for **demo.viewer**; read it privately, never print/paste/commit its
contents. Viewer access is limited to its assigned synthetic warehouse and
read-only catalog/inventory functions. Reports/business administration use the
private synthetic operator account. Owner/development accounts are never imported.

`start` validates exact hardened images, secret mounts, localhost TLS and topology,
then uses no-build/no-pull Compose. It installs only the recorded generated CA in
CurrentUser Root. `stop` gracefully stops only the dedicated project, removes only
that demo-added CA trust and retains volume/secrets/backups. Both commands were
executed; the new CA was removed on stop and restored on start. No host scheduler,
Windows startup task or external monitoring service was installed.

Configuration: ignored `deployment/.env.demo.local`; dedicated project
`stockflow-prod-demo-cb279e7475ac`. Only ingress publishes `127.0.0.1:18088` and
`127.0.0.1:18443`. Backend/PG/management ports are container-private. Do not confuse
Docker's `5432/tcp` or `8080/tcp` image metadata with host port publishing.
Fresh generated secrets/data/backup kit are external under the recorded
`%LOCALAPPDATA%/StockFlowDemo-...` directory, not owner `.env` or development volumes.
Normal shutdown never deletes persistent data; do not run `down -v` or global prune.

TLS expires **2026-12-13 12:35:47 Asia/Saigon**; local CA lasts7 days. Renew before
expiry through the controlled TLS procedure with a new secret generation. Expired
TLS must fail startup; never add browser/curl certificate-ignore options. The CA is
scoped to this local demo; no public certificate, DNS, listener or tunnel exists.

**New focused verification:**42 successful migrations; password transition and
bootstrap removal; synthetic purchase/receipt/sale/reservation/issue and exact
replay; quantities15 on hand/3 reserved/12 available and150 VND; reporting and
dashboard reconciliation; viewer/anonymous/CSRF denial; healthy monitoring and
backend-down alert; persistence across graceful restart; pool-size configuration
candidate/rollback; signed encrypted backup and fresh-cluster recovery; copied
portable deployment tree and exact-image save/load; real trusted Edge smoke.
No full regression suite or image rebuild was repeated. The tested rollback is
compatible configuration rollback on the current image/schema, not arbitrary
binary/schema downgrade. Portable restoration used the same engine, not a new host.

Measured fresh startup56.523s, restart51.621s,
graceful stop3.816s; post-request RAM470.584?473.007 MiB,
CPU0.20?3.32% (100%=one core). Four endpoints each had10 sequential warm TLS
requests: medians30.609?59.651ms, nearest-rank p95s49.337?77.338ms. PG allocated
54,345,728 bytes; logical DB13,589,527 bytes. Existing image logical sizes sum
1,421,100,444 bytes before shared-layer deduplication. Encrypted generation405,577
bytes; fresh import3.734s and restore-start-to-login60.064s.
These are small local samples, not peak-load capacity or full incident RTO.

The portable image archive/public deployment tree and synthetic recovery material
are retained privately. A new authorized host needs compatible Docker/Python,
reviewed image archive/hash and copied public deployment/migration inputs, then
`python deployment/verify-local-demo.py` for one-time provisioning. It refuses an
existing demo config, generates fresh identities, executes focused checks and
leaves a new demo running. Windows CA automation is verified; other platforms
require their approved trust mechanism. Never transfer owner volumes, dev DBs,
environments or credentials. See the plan for complete portability/rollback steps.

**Scheduling remains documentation only.** Plan a daily02:00 dump->verify->seal->
authenticate-copy->encrypted-retention chain, protected identity/lock,7 generations
(minimum2), backup-age/free-disk/certificate checks and observed failure handling.
The existing `backup-scheduled.py` is plaintext-only. A reviewed encrypted wrapper,
physical media/key custody and unattended operational observations remain open;
no persistent task is authorized by this local deployment instruction.

All21 High/5 Medium build findings, unavailable historical-secret provenance,
independent-host recovery, physical offline media, disk encryption, remote CI,
operational scheduling and release approval remain visible. Accepted full tests,
security scans and Phase13.0?13.10.A evidence are inherited. No cloud action,
publication or Phase13.11 is authorized.


## Historical readiness checkpoint ? Phase 13.10.A

**Release remains BLOCKED; no public deployment.** See the
[zero-cost deployment plan](ZERO_COST_DEPLOYMENT_PLAN.md) for current official
provider limits/sources, architecture selection and exact owner actions. This
section supersedes earlier phase stop points and planning targets; historical
verification results below remain inherited evidence, not new execution.

Primary: existing local single-host Compose, trusted loopback HTTPS, synthetic
PG16 and independent secrets. Reserve >=2 GiB RAM, preferably4 GiB. Fallback:
another already-owned amd64 Docker host with the same topology, pending a genuine
replacement-host recovery drill. A1 is only a future conditional public candidate;
no provider account, regional capacity, payment or public TLS path is accepted.
The observed424?426 MiB aggregate does not establish a512 MiB loaded capacity.
Existing steady limits total1,152 MiB plus transient migration/host overhead.

No supported fixes for the remaining21 High build-tool CVEs were found in today's
registry/actual-consumer investigation; five Medium findings also remain open.
Installed npm11.21.3 and current npm12.2.3 require the vulnerable major lines.
Do not force major substitutions, remove scanner metadata or waive the build-stage
gate. Consult the [26-row review](../../deployment/phase1310a-security-review.csv).
Runtime scan cleanliness is Phase13.9 point-in-time evidence only.

Use the plan's portable synthetic provisioning sequence only after explicit
Phase13.10.B approval for an isolated local drill. It uses a NEW
`stockflow-prod-demo-a` project, NEW protected external secrets and NEW ignored
`deployment/.env.demo-a.local`; never root `.env`, owner volumes or dev dumps.
Initial administrator stays private and bootstrap is removed after provisioning;
demo users require restricted roles and fake data. No public mutable demo or
administrative account is authorized. Expected seed scenario: receive20 units at
10 VND, issue5, reserve3; physical15/reserved3/available12/value150 VND, separately
reconciled with audit/posting/idempotency. The plan is not newly executed evidence.

[Backup](../operations/BACKUP_AND_RECOVERY_GUIDE.md) and [recovery](../operations/DISASTER_RECOVERY_RUNBOOK.md)
tooling remain authoritative for guarded commands. The plan adds physical-media/
replacement-host and scheduler acceptance checklists. Local signed encrypted
second-cluster recovery was accepted in13.9; disconnected-media custody, disk
encryption and separate host remain unverified. `backup-scheduled.py` does not
perform encryption or offline copies. Do not label that plaintext-only job an
encrypted backup schedule. Prepare the reviewed backup->verify->seal->copy-check->
retention chain before operational acceptance. No schedule was installed here.
Use provisional RPO24h/RTO2h including operator/host/media recovery; the earlier
60-minute target and warm-image drill timings do not certify full incident RTO.

Remote Actions acceptance instructions are prepared in the plan and
[CI guide](CI_CD_GUIDE.md); no remote run occurred. Do not enable storage/paid runner
features or push to trigger CI without separate authorization. The missing
historical-secret report/commit remains unresolved regardless of current scan
results. Preserve all accepted image IDs/artifacts, existing secrets,47 owner
fingerprints and development infrastructure. **Stop before Phase13.10.B.**


## Phase 13.9 candidate and release restrictions

Read [docs/security/SECURITY_HARDENING_REPORT.md](../security/SECURITY_HARDENING_REPORT.md) before using these
candidates. **Release remains BLOCKED** by21 build-stage High CVEs, unavailable
historical secret provenance and outstanding recovery/operational gates. Runtime
scans are clean for the exact local IDs in `deployment/images.lock.json`; this is
not public deployment approval or a registry publication. The Phase13.7 CI gate
now scans actual compiler stages as well as all runtime images and still rejects
any High/Critical finding. No remote workflow execution occurred.

Affected-image builds only:

```powershell
python deployment/build-security.py
python deployment/security-scan.py after
python deployment/security-scan.py build
python deployment/security-evidence.py
```

The reviewed frontend build dependency patches are exact SHA512-locked compatible
patch releases, not application lockfile edits. Base references are digest pinned;
signed APK updates are captured by final image IDs and CycloneDX SBOMs. Rebuilding
later can select newer signed OS patches: record new IDs, rescan and reverify them,
rather than reusing this checkpoint's result. Keep original accepted images.

**PostgreSQL migration restriction:** the patched PG16.16 Alpine/ICU candidate is
for a new dedicated volume and logical restore only. Preflight checks the exact
image-ID label on an existing volume and refuses mismatch. An old volume lacking
that label is refused by the new candidate. Do not edit labels to bypass this guard,
run `down -v` against an owner project or attach its persistent directory. Retain
the old isolated environment until an independently reconciled restore is accepted.

Login and refresh now use separate ingress rate-limit zones. Preserve the backend
account lockout and independent refresh quota; monitor shared-IP needs before
changing thresholds. `session-retention.py --env-file <isolated-config>` is preview
only; `--apply` is an explicit bounded cleanup, retaining at least30 days after the
last family expiry and leaving live families/audit records intact. No scheduler
was installed. Administrator loss follows the disaster recovery runbook; never
re-enable bootstrap against an existing owner database.

For encrypted copies, see [the runbook](../operations/DISASTER_RECOVERY_RUNBOOK.md). Separate
ciphertext, encrypted recovery key and passphrase custody. The tools refuse
overwrites and publish plaintext only after signature/GCM/hash/manifest validation.
Local encryption/isolated restore is evidence; replacement hardware, physically
offline media, disk encryption and scheduled execution remain operational gates.

## Current Phase 13.5 provisioning and operation

Use this workflow for new local production-style instances. Earlier manual Phase
13.1–13.4 commands below are historical component evidence; never copy their
verification credentials or run an old trust-installing verifier unnecessarily.
Reuse the accepted local images and caches. Python 3.9+ and existing Docker suffice;
no vault subscription, domain, external provisioning or registry pull is needed.

```powershell
# NEW external directory and NEW ignored configuration file; never owner dev paths.
python deployment/secretctl.py provision-local --directory C:/StockFlowPrivate/instance-v1 --env-file deployment/.env.production.local --project stockflow-prodlocal --bootstrap-user initial.operator
python deployment/preflight.py --env-file deployment/.env.production.local
python deployment/stack.py --env-file deployment/.env.production.local --bootstrap up -d --no-build --wait --wait-timeout 180
```

The provisioner refuses existing destination directories/configuration. It creates
independent CSPRNG database/initial-account passwords, a 3072-bit RSA signing pair,
short-lived **localhost-only** CA/leaf keys and an offline backup-encryption key.
The CA is seven days and leaf three days, suitable for isolated local evaluation;
this is not public certificate issuance/renewal. No Windows certificate store is
changed. For a browser, establish trusted local CA through the accepted Phase13.4
owner-controlled trust workflow. For command-line verification use an explicit
CA file and keep chain/hostname validation enabled. Never use `-k` or certificate
ignore options. For another hostname supply correctly issued external leaf/key/CA
files and set the hostname/origin; the local provisioner is intentionally fixed
to localhost. Public deployment requires a later explicit decision.

Before startup edit only nonsecret values in the selected configuration: vacant
loopback ports/private subnet, exact origin, resource limits and absolute paths.
All supported keys are declared in `deployment/.env.example`; host overrides must
already be declared. Secret values are never accepted as environment keys. Keep
the environment file separate from root/frontend `.env`, and production keys
separate from development/test keys. Protect its parent from replacement too.

Read the one-time account password directly from its protected file using a local
trusted viewer, sign in over trusted HTTPS, and verify access. Do not print it in
terminal transcripts, pass it as a command argument or paste it into reports.
Then remove the bootstrap switch and mount by recreating **only** backend:

```powershell
python deployment/stack.py --env-file deployment/.env.production.local up -d --no-build --no-deps --force-recreate --wait --wait-timeout 180 backend
```

Confirm `APP_ADMIN_BOOTSTRAP_ENABLED=false` and no `/run/bootstrap` mount, change
the account password through the accepted UI/API, clear the optional bootstrap
paths in the environment file, and delete only that retired generated file.
Existing accounts are never reset/promoted by bootstrap. Disabling bootstrap
does not revoke an account password; password change/reset is a separate action.

### Rotation and interrupted-operation recovery

Schedule a maintenance interval; rotation intentionally stops the affected
service. Use a fresh external directory for every generation, never overwrite a
mounted secret file in place. Keep the old generation protected until checks pass.

```powershell
python deployment/secretctl.py rotate --env-file deployment/.env.production.local --kind database --directory C:/StockFlowPrivate/database-v2
python deployment/secretctl.py rotate --env-file deployment/.env.production.local --kind jwt --directory C:/StockFlowPrivate/signing-v2
python deployment/secretctl.py rotate --env-file deployment/.env.production.local --kind tls --directory C:/StockFlowPrivate/tls-v2
```

Database rotation creates all candidate files first, changes admin/migration/runtime
SCRAM verifiers over the selected PostgreSQL local admin socket, terminates old
role sessions, atomically changes path-only configuration and recreates services
on the **same** volume. Neither changing `POSTGRES_PASSWORD_FILE` nor restarting
PostgreSQL alone rotates existing database passwords. The trusted local socket
and Docker daemon are privileged operator boundaries. Old passwords must fail
and new passwords must succeed through TCP after rotation.

Signing rotation revokes active refresh families before starting the new pair;
all clients must sign in again. TLS rotation generates a new leaf/key under the
existing local offline CA and recreates only ingress. It neither installs trust
nor implements public issuer revocation. For public/external CA material use the
issuer's process and update validated path inputs; do not assume its private CA
key is available to this local tool.

`rotation-state.json` records only previous/candidate paths, applied database roles
and progress. On interruption leave clients stopped. Inspect that metadata and
the selected volume identity; retain **both** generations. Database role changes
are sequential, not an atomic cross-role deployment. Using the privileged local
socket, apply the corresponding candidate SCRAM verifier for each role (the
`secretctl.scram`/`sql` helpers keep password/verifier input off arguments), then
activate the complete candidate paths and recreate/check the stack. Never rerun
provision against an existing volume to recover passwords. For non-compromise
rollback, restore prior role verifiers and prior file paths together. For signing
or TLS compromise, always roll forward; do not reactivate exposed keys. If new
TLS validation fails, ingress remains stopped until valid files are supplied.
The tool never deletes previous generations or business data automatically.
The journal is advisory: a crash can occur after SQL succeeds but before its
checkpoint is saved. Test candidate credentials against the actual roles rather
than assuming the last journal entry is the database state. If normal preflight
is blocked by lost/invalid key inputs, `validate(..., runtime_inputs=False)`
retains project/topology guards for a controlled local-socket recovery; restore
valid key files before any startup. Never weaken application validation to recover.

Backup key and CA private key are offline-only and never runtime mounts. Store
protected recovery copies separately before using a deployment for real data;
loss of the only encryption key can make later backups unrecoverable. Phase13.6
implements protected local backup/restore; encrypted offline-copy verification
remains an operational prerequisite described in the backup guide. Local deployment uses existing
OS/Docker authority; there are no new cloud, SSH, provider or CI credentials.

### Targeted verification and publication gate

```powershell
python deployment/verify-secret-guards.py
python deployment/verify-secret-contexts.py
python deployment/verify-secrets.py
python deployment/scan-secrets.py
```

These tests use fresh protected files and uniquely scoped disposable production
resources, validate TLS using an explicit CA file, never change Windows trust or
owner credentials, and remove their exact containers/volume/private fixtures.
Context tests create tiny synthetic images only; application images are reused.
Do not rerun unrelated backend/frontend regressions or prior Edge trust setup.
Preserve original ignored evidence, compare all47 current database fingerprints
using the reconciled Phase13.4 anchor, and separately verify accepted images,
application source, release artifacts and owner secret file hashes. The audit-log
fingerprint retains its established AUTH-event exclusion. No owner demo rollback.

The scanner is bounded and redacted; inspect its limitations and the unresolved
historical ledger in [security design](../security/PRODUCTION_SECURITY_DESIGN.md). A clean
bounded scan does not resolve absent historical evidence. Never upload raw logs,
private fixture files or actual token/key/password values to obtain review.

This guide covers the accepted images and separate production-style Compose
integration with trusted local HTTPS. Follow the Phase 13.4 section for current
startup; Phase 13.1–13.3 sections preserve historical image/scaffold context.
Full production/public deployment acceptance remains separate.
Do not use the development Compose file as a production recipe.
See [architecture](../architecture/PRODUCTION_ARCHITECTURE.md), [security design](../security/PRODUCTION_SECURITY_DESIGN.md)
and [implementation evidence](../../backend/docs/TASK13_IMPLEMENTATION_REPORT.md).

## Build and verify locally

Prerequisites: existing Docker Engine/Desktop with Linux containers and BuildKit,
available disk for images/cache, and Python 3.9+ for the standard-library verifier.
No registry account, paid service or new application dependency is required.
Run from the repository root:

```powershell
docker build --progress=plain --tag stockflow-backend:phase131 ./backend
python backend/scripts/verification/verify-backend-container.py
python backend/scripts/verification/verify-backend-image.py
```

The verifier creates uniquely named `stockflow-phase131-*` resources: an internal
network with no host-published ports, PostgreSQL 16 with disposable tmpfs storage,
fresh RSA keys and generated passwords. It migrates only that disposable database,
then runs the image with a separate limited runtime role and Flyway disabled.
It checks health, non-root execution, filesystem permissions, authentication/CSRF
boundaries, required-configuration failures, key mismatch, database failures,
image/JAR contents, resource use and graceful shutdown. Its finally block removes
its exact containers/network/key volume. Inspect cleanup results if interrupted;
never use global Docker pruning or delete development volumes.

Only sanitized evidence is written to ignored `backend/logs/phase131/`. The
verifier never connects to development PostgreSQL. It does not execute business
regressions or implement the future production migration-only job. The temporary
migration setup starts the application internally with a restricted migration
role; do not substitute it for a production migration orchestrator.

## Image and runtime contract

The Dockerfile uses digest-pinned Java 21 build and Alpine JRE bases, the existing
Maven 3.10.1 wrapper and a locked BuildKit Maven cache. It copies only production
source/resources and two reviewed runtime scripts. Tests are deliberately omitted
from the build context/image; the image build is not a test gate. Maven packaging
uses a fixed `project.build.outputTimestamp` supplied through `SOURCE_DATE_EPOCH`
(default: accepted baseline commit timestamp `1796816447`). Supply a reviewed
release timestamp for a new release. Archive reproducibility is distinct from
byte-identical OCI attestations/build timestamps and from offline dependency
availability. Keep the POM and wrapper under review; Maven still resolves their
declared artifacts from configured repositories.

Runtime defaults:

| Setting | Contract |
| --- | --- |
| Identity | UID/GID `10001:10001`; root-owned JAR `0444`, scripts `0555`, application directory `0755` |
| Profile | `prod`; mixed/unspecified unsupported profiles are rejected. Explicit `dev` remains compatible with existing development Compose |
| Database | Required `DB_URL`, `DB_USERNAME` and either `DB_PASSWORD` or `DB_PASSWORD_FILE`; no baked-in credentials |
| Secret files | External read-only mount, readable by UID 10001; restrict directory/file ACLs on the host; do not use world-readable real keys |
| RSA | Required readable nonempty external PKCS#8 private/X.509 public files; Spring validates pair and minimum 2048-bit strength |
| Browser origin | Required HTTPS origin in `prod`; Java enforces exact-origin syntax |
| JWT | Explicit issuer/audience required in `prod`; accepted validators unchanged |
| JVM | Java 21 container awareness, initial heap 15%, max heap 65%, exit on OOM, UTC; leave native-memory headroom |
| Filesystem | Supports `--read-only` with `/tmp` tmpfs; no application data volume required |
| Shutdown | Java is PID 1; SIGTERM, Spring graceful shutdown with 20-second phase timeout; allow at least 30 seconds before kill |
| Health | Built-in BusyBox probe at `127.0.0.1:8080/actuator/health`; 10-second interval, 5-second timeout, 60-second start period, three retries |

Keep application/health port 8080 unless the probe is deliberately updated too.
The health request returns status and optional probe-group names, without component
details. Image `EXPOSE` metadata does not publish
a host port. Do not publish actuator or database ports in the later deployment.
A health check marks a container unhealthy; it does not itself restart it.

Use the [production environment template](../../backend/docker/.env.example) as the
configuration contract, storing its filled copy outside Git. Password-file support
is implemented in the image entrypoint: it reads the mounted file, rejects dual
password inputs and exports the password to the Java process. It is not native
Spring `_FILE` behavior, and privileged host/container operators can inspect
process state. Do not put credentials in command arguments, JVM options, JDBC URLs,
Docker build arguments or image labels. No secret file is copied into the image.

Future runtime wiring should use a dedicated internal network, one GiB initial
API memory limit, two CPUs, PID limit, dropped capabilities,
`no-new-privileges`, read-only root, `/tmp` tmpfs and read-only secret mounts.
Those controls are verified by the disposable script but are not enforced by an
image alone. The existing development Compose/launcher and owner secrets remain
unchanged. No global production JVM settings were added to application profiles.

The image fails before Java for missing required production inputs, unreadable
keys, insecure origin prefix and mixed profiles. Spring then rejects malformed
origin syntax, mismatched keys, wrong credentials and unavailable/invalid database
state; these failures cannot pass health checks. Container exit `78` means
entrypoint configuration refusal. A graceful SIGTERM may return `143`; confirm
the shutdown-complete log and absence of forced kill/OOM instead of requiring `0`.
Do not automatically retry business writes on restart.

## Updating pins and security evidence

For a deliberate base update, inspect official image metadata with
`docker buildx imagetools inspect`, review the Java major/architecture and digest,
update the two FROM digests, rebuild and repeat relevant container verification.
Record image identity, base versions, JAR SHA-256 and resource measurements.
Rebuild with the same source timestamp and compare JAR bytes to distinguish source
changes from toolchain effects. Do not silently float tags or change dependencies
to make a build pass. Warm cache replay alone does not prove a clean compilation.

The runtime has a JRE rather than a JDK/Maven toolchain; no packages were added.
The allowlist context excludes local environments, keys, dumps, logs, briefs,
documentation, tests and generated artifacts. Reassess the allowlist when adding
new legitimate build inputs. Trusted base-image CA certificates and dependency
licenses are expected runtime material, not owner-secret leakage.

No current dependency/image vulnerability scan is claimed by this phase. Original
historical secret-scan findings without their scanner report remain unresolved
for correlation; see the readiness audit. Applicable later launch blockers include
production database/migration privilege orchestration, trusted ingress/networking,
backup/restore, monitoring, CI and deployment-specific scans. No public readiness
or capacity claim is made.

The separate image verifier checks 16 synthetic forbidden build-context paths
and all runtime image layers. The upstream GnuTLS library contains seven public
cryptographic self-test key fixtures; their DER fingerprints were matched to
[pinned upstream source](https://github.com/gnutls/gnutls/blob/99189278b2938188607e7d0d20bc80cc29b16a9d/lib/crypto-selftests-pk.c).
Only the exact reviewed binary hash and fixture set are allowed. Changing base
images must trigger a new classification, never a generic library/key exclusion.
No owner/application private key or credential is permitted in build inputs or
runtime artifacts. This content review is distinct from a current CVE scan.

## Frontend production image — Phase 13.2

The separate production Dockerfile preserves the existing development Dockerfile,
Nginx configuration and Compose port-80 mapping. The production image uses port
8080 and UID/GID 101, with root-owned read-only configuration/static files. Do not
replace the development image tag or edit its Compose service to try this phase.

```powershell
docker build --progress=plain -f frontend/Dockerfile.production -t stockflow-frontend:phase132 frontend
node --version
python frontend/scripts/verify-frontend-container.py --node node
python frontend/scripts/verify-frontend-image.py
```

Browser verification requires an existing Node 24 executable, installed Edge and
the frontend's existing lockfile dependencies. Set Node 24 on PATH or pass its
path with `--node`; the verifier rejects other majors before creating resources.
If preparing a fresh checkout, bootstrap the pinned pnpm distribution as described in frontend/README.md, then install with `pnpm install --frozen-lockfile`
under Node 24. This phase reused existing local dependencies and never rebuilt or
overwrote the owner's accepted `frontend/dist` artifact. Image construction itself
uses signed Alpine Node 24.24.0-r0 and checksum-pinned pnpm 12.28.0 with a frozen lockfile; npm is not installed in the active builder.

The runtime contains Nginx and built assets, with no Node/npm/development server.
The image defaults to `nginx -g 'daemon off;'`, has a static `/healthz` probe and
uses SIGQUIT for Nginx shutdown. Mount `/tmp` as writable tmpfs when using a
read-only root. The verifier applies 128 MiB RAM, one CPU, 64 PIDs, a 32 MiB tmpfs,
dropped capabilities and no-new-privileges. These are measured starting limits,
not a demonstrated whole-stack capacity guarantee.

| Response | Policy |
| --- | --- |
| Existing hashed `/assets/*` JS/CSS/etc. | `public, max-age=31536000, immutable`, correct MIME and ETag |
| index.html and SPA fallback | `no-cache, must-revalidate`, ETag/304 supported |
| Missing `/assets/*` | 404; no SPA HTML or immutable caching |
| API | Proxy status/body/no-store preserved; no SPA fallback or automatic write retry |
| Large text, JS, CSS, SVG | On-demand gzip level 5 and Vary: Accept-Encoding |
| Successful/error responses | Accepted CSP, nosniff and same-origin Referrer-Policy |

Security/cache headers are defined at server scope so location-level header
inheritance cannot accidentally remove CSP from assets. API Origin and cookies
remain unchanged on browser-authentication routes. For business routes only, the
exact planned `https://localhost:8443` Origin is removed for accepted bearer/CORS
compatibility; other origins stay intact. This fixed reviewed value does not
derive trust from client Host. A different external origin requires a reviewed
configuration update during later ingress work. Client Forwarded and
X-Forwarded-For/Host/Proto headers are cleared; complete trusted ingress
forwarding/IP policy remains Phase 13.4 work.

Nginx expects a backend reachable as `backend:8080` on its dedicated network. The
verifier creates that alias using an unpublished disposable API protocol fixture,
then exposes only the frontend on an automatically selected `127.0.0.1` port.
This Docker engine suppresses host publishing on an internal-only bridge, so the
browser fixture uses a dedicated ordinary bridge. It shares no development
network, database, key or secret. Finally cleanup removes exact unique names.

The HTTP localhost browser fixture verifies actual cookies/proxy transport and
frontend behavior without adding TLS or ignoring certificate errors. Its synthetic
API accepts the test HTTP origin only; the real backend's HTTPS-origin rules remain
unchanged. This is not full-stack trusted HTTPS authentication evidence. Do not
use HTTP for a real deployment or relax Secure/CSRF controls to accommodate it.

Targeted unit reproduction, from frontend under Node 24:

```powershell
node node_modules/vitest/vitest.mjs run src/features/auth/session.test.ts src/shared/api/inflight.test.ts
```

The dedicated browser configuration runs against the already running Nginx
container and never starts Vite. It covers actual proxy-fixture login/reload/logout,
all 23 module direct-navigation/refresh paths at desktop/mobile sizes under actual
CSP, and existing mocked session/workspace regressions. Business route responses
are synthetic; inherited real Task 12 journeys remain separate evidence.

The image verifier uses 24 synthetic context canaries and inspects every final
layer, including deleted-layer material, for prohibited build/static files and PEM
private keys. It never reads the owner's environment files. The final 29 served
files also match the accepted release checksums. Unknown findings fail; inherited
historical scanner findings still require their missing original report. No
current vulnerability-database clearance is implied.

For a deliberate Node/Nginx update, inspect official image registry metadata,
review architecture/version/digests, update only approved pins, repeat the relevant
build/static/browser checks and record new image identities. The locked npm cache
holds downloads only; `pnpm install --frozen-lockfile` verifies the active pnpm lockfile.
Use `--no-cache-filter build` when independent compilation is justified. Runtime
manifest/configuration digests identify equivalent images even when OCI index
attestations differ. See the implementation report for measured Phase 13.2 results.

## Separate Compose stack — Phase 13.3

`docker-compose.production.yml` never merges with `docker-compose.yml`. Its
validated project name scopes every network, container and PostgreSQL volume;
there are no fixed container names, external volumes or development bind mounts.
The `deployment/stack.py` wrapper always supplies that validated project/file and
refuses routine volume/image deletion or project-context overrides. Use it from
the repository root with Python 3.9+ and the existing Docker/Compose installation.

Topology: loopback HTTP proxy → private web network → frontend → private
application network → backend → private database network → PostgreSQL. Only the
proxy joins the ordinary edge network and publishes `127.0.0.1:8088` by default.
Backend, PostgreSQL and frontend publish no host ports. The three private
networks are internal; service DNS is scoped to attached networks. The proxy
reuses the accepted frontend image's non-root Nginx runtime with a read-only edge
configuration; unused static files share existing image layers. No additional
registry pull or image rebuild is needed for that service. All services use
locally available pinned/identity-checked images with `pull_policy: never`.

The HTTP edge is integration scaffolding, not an approved browser deployment.
`PROD_BROWSER_ORIGIN` stays `https://localhost:8443`, matching the accepted frontend
proxy plan. HTTP-origin browser adapter requests are rejected. No Secure cookie,
CSRF, certificate verification or real backend origin requirement is disabled.
Trusted TLS and positive real-browser authentication belong to Phase 13.4.

### Prepare configuration and new secrets

Preserve the existing root/frontend environments, development keys and database.
Copy `deployment/.env.example` to ignored `deployment/.env.production.local` only
if that destination does not already exist. Keep project `stockflow-prodlocal` or
another dedicated `stockflow-prod...` name. Fill the five absolute secret-file
paths, including three distinct database passwords and a new matching RSA pair.
Never use the owner's development key directory or environments as secret inputs.

Example **Windows PowerShell** provisioning for a new secret directory; these
commands refuse reuse and print no password/key values:

```powershell
$secretRoot = Join-Path $env:USERPROFILE '.stockflow-prodlocal-secrets'
if (Test-Path -LiteralPath $secretRoot) { throw 'Choose a new isolated secret directory.' }
New-Item -ItemType Directory -Path $secretRoot | Out-Null
$identity = [Security.Principal.WindowsIdentity]::GetCurrent().Name
icacls $secretRoot /inheritance:r /grant:r "${identity}:(OI)(CI)F" 'SYSTEM:(OI)(CI)F' | Out-Null
@'
from pathlib import Path
import secrets, sys
root = Path(sys.argv[1])
for name in ('admin-password', 'migration-password', 'runtime-password'):
    (root / name).write_text(secrets.token_urlsafe(32), encoding='ascii')
'@ | python - $secretRoot
docker run --rm --network none --user 0:0 --entrypoint sh --mount "type=bind,src=$secretRoot,dst=/out" stockflow-backend:phase131 -c 'umask 077; openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out /out/jwt-private.pem 2>/dev/null && openssl pkey -in /out/jwt-private.pem -pubout -out /out/jwt-public.pem 2>/dev/null'
```

Set the corresponding absolute paths in the new environment file; that file
contains configuration/paths, not plaintext credentials. Password files must be
distinct single-line values of at least 24 bytes, without surrounding whitespace.
Preflight validates required files, image identities, isolated project/origin and
conservative resource minima without displaying contents.

On Linux, restrict the secret parent directory to its owner. RSA files must be
readable by backend UID/GID 10001 (for example owner-readable plus group 10001,
mode 0440 for the private key). PostgreSQL initialization and the app/migrator
need their respective password files readable across different container UIDs;
file mode 0444 inside an owner-only 0700 host directory is one local option,
because only explicitly authorized files are mounted into each namespace.
File-backed Compose secrets are read-only mounts, not encrypted storage, and
uid/gid/mode remapping is not portable for bind-backed files. Protect host ACLs
and verify effective container access rather than relying on unsupported remapping.

### Deploy, inspect and manage the volume safely

First ensure the Phase 13.1/13.2 application images are available with the reviewed
IDs in the template. Update IDs only when deliberately accepting another release.
Only the small migration helper is built here; it compiles infrastructure code
with pinned Java 21 and reuses `/app/app.jar` and all libraries/migrations from the
accepted backend image. It adds no Flyway CLI dependency or application rebuild.

```powershell
python deployment/preflight.py --env-file deployment/.env.production.local
python deployment/stack.py --env-file deployment/.env.production.local config --quiet
python deployment/stack.py --env-file deployment/.env.production.local build migrator
python deployment/stack.py --env-file deployment/.env.production.local up -d --no-build --wait --wait-timeout 180
python deployment/stack.py --env-file deployment/.env.production.local ps --all
python deployment/stack.py --env-file deployment/.env.production.local logs --tail 100 backend
```

PostgreSQL initializes roles only on a fresh project volume: NOLOGIN schema owner,
NOINHERIT migration login permitted to assume that owner, and a limited runtime
login without ownership, DDL or administrative privileges. A true one-shot helper
executes the accepted V1–V42 migrations as the schema owner, grants required runtime
DML/sequence access and protects Flyway history against runtime writes. It does
not start Spring, HTTP or administrator bootstrap. Backend starts only after
PostgreSQL health and migration exit 0, with Flyway disabled and JPA validation
enabled. Frontend and proxy then start after healthy dependencies. Failed
migrations stop that startup chain; do not work around it with runtime DDL rights.

The fresh schema has roles/permissions but no newly bootstrapped administrator.
Bootstrap remains disabled. Isolated demonstration account provisioning and
positive browser acceptance require the later trusted-HTTPS workflow.

The PostgreSQL data volume survives normal stop/down/recreation. PostgreSQL role
initialization does not rerun on an existing volume. Changing password-file
contents alone does not rotate an existing database role; coordinate an explicit
role rotation, never delete a volume to resolve credential mismatch.

```powershell
# Controlled application restart; retained database, ordered healthy startup.
python deployment/stack.py --env-file deployment/.env.production.local stop --timeout 30 proxy frontend backend
python deployment/stack.py --env-file deployment/.env.production.local up -d --no-build --wait --wait-timeout 180
# Full recreation preserves the named data volume and refreshes Nginx upstream DNS.
python deployment/stack.py --env-file deployment/.env.production.local up -d --no-build --force-recreate --wait --wait-timeout 180
# Routine shutdown: keep persistent data. Never add --volumes or prune globally.
python deployment/stack.py --env-file deployment/.env.production.local down --timeout 30
```

Nginx upstream addresses in the accepted image are resolved at startup. Use the
ordered stack recreation procedure when replacing backend/frontend containers;
do not externally replace them and leave dependent proxies holding stale IPs.
Dependency `restart: true` assists Compose-controlled updates, but is not a runtime
health orchestrator. `unless-stopped` restarts exited long-running processes;
an unhealthy status alone does not trigger restart. Operator stop/kill actions
can suppress that policy until explicitly started. Grace periods allow 30 seconds
for application/proxies and 60 for PostgreSQL; backend SIGTERM may exit 143 after
its shutdown-complete log. PostgreSQL TCP health excludes its temporary init server.

For an upgrade, review the new image IDs/migration compatibility, prepare an
appropriate backup, update only the dedicated environment, rebuild the migration
helper against that backend and use ordered recreation. Keep previous images and
configuration. Rollback may select a previously verified schema-compatible image;
never automatically downgrade Flyway/schema or allocate replacement posting UUIDs.
An incompatible rollback requires separately rehearsed restore/cutover and
pending-operation reconciliation; Phase13.6 below records the local recovery drill.

### Resource controls and isolated verification

Defaults: backend 768 MiB/1 CPU with Hikari maximum 5/minimum 1; PostgreSQL
256 MiB/0.5 CPU, 64 MiB shared buffers and 40 connections; frontend and proxy each
64 MiB/0.25 CPU. Migration job uses 512 MiB/1 CPU and exits. The steady container
caps total 1,152 MiB/2 CPUs; a concurrent migration can raise configured caps to
1,664 MiB/3 CPUs. Caps are ceilings, not reserved/observed usage. Tune the `PROD_*`
values after measurement. Logs rotate at 5 MiB × three files per service. No
monitoring cluster, broker, public tunnel or paid resource is introduced.

To verify, independently provision fresh synthetic secrets and an env file using
a random `stockflow-phase133-<hex>` project name, then run:

```powershell
python deployment/verify-compose.py --env-file path/to/isolated-verification.env
```

The verifier refuses production/development project names and preexisting data
volumes. It checks startup/migrations/grants, DNS/ports/network isolation,
real-backend API rejections without sending real credentials over HTTP, resource
limits/usage, an administrator-only synthetic persistence marker, process/database
recovery, ordered full recreation and down/up volume retention. Its finally block
deletes only the validated test project's containers/networks/volume after
checking volume ownership labels. This destructive cleanup is limited to
disposable verification; the normal stack wrapper refuses it. Secret files
supplied to the verifier are not automatically deleted. Store verification
evidence under ignored logs and remove only separately identified generated
verification secrets after use.

Use the **current owner snapshot**, not pre-demo Task 12 fingerprints, for ongoing
development-data preservation. Phase 13.3 reconciles the authorized 111 added master
records and purchasing/receipt effects before taking its new 47-fingerprint
anchor. Historical evidence is preserved; owner restore/reset is always prohibited.
Measurements, baseline reconciliation, zero-cost feasibility and remaining gates
are recorded in the current implementation report.

The completed local smoke run used about **384–385 MiB aggregate idle container
memory**, 0.17–0.23% aggregate Docker CPU and **66.362 seconds** for clean healthy
startup. The portable saved-image archive was 320.26 MiB and the initial database
volume used 50.47 MiB; unpacked Docker VM storage, caches, logs and OS overhead are
additional. A hypothetical 2 GiB/two-CPU host is a pilot planning envelope only.
No current free-cloud offer was selected or provisioned. Empty-schema/negative
authentication smoke measurements do not establish business-workload capacity;
retune only after real load/recovery evidence, with the 0 VND rule unchanged.

## Current HTTPS entry point — Phase 13.4

The production Compose file now requires TLS and a configurable hostname. The
old `edge.phase133.conf` is retained only as historical scaffolding and is not
mounted. Do not use the earlier HTTP-only startup recipe without the TLS inputs
below. Application images and development infrastructure are unchanged.

Set these additional values in the dedicated ignored production environment:

| Variable | Contract |
| --- | --- |
| `PROD_HOSTNAME` | Valid literal DNS hostname; local acceptance uses `localhost` |
| `PROD_HTTPS_PORT` | Distinct unprivileged host port, default 8443 |
| `PROD_BROWSER_ORIGIN` | Exact `https://hostname:port`, without path/trailing slash |
| `PROD_TLS_CERT_FILE` | External PEM server certificate/chain, matching hostname and valid for at least another day |
| `PROD_TLS_KEY_FILE` | Matching unencrypted PEM key readable by proxy UID 101; protected by host ACLs and read-only mount |
| `PROD_TLS_CA_FILE` | Trusted issuing CA certificate used for local chain validation; no CA private key is mounted |
| `PROD_PROXY_CONFIG_DIR` | Absolute NEW/dedicated generated config directory, preferably outside Git; never an application/dev directory |
| `PROD_APP_SUBNET` | Unused private /24, default 172.30.44.0/24 |
| `PROD_PROXY_APP_IP` | Usable fixed ingress address in that subnet, default 172.30.44.2 |

Preflight derives a separate backend address and exact trusted-proxy regex. Both
application-network service addresses are explicit, preventing dynamic allocation
from consuming the trusted ingress address. It rejects overlap with another Docker
network, bad/missing/mismatched TLS material, hostname/chain/expiry errors and
unrelated generated-output directories. It parses the actual Nginx TLS config
under proxy UID 101 with read-only mounts before normal startup. Never relax the
certificate checks to make deployment pass.

Safe stop/down/status/log inspection retains the project/topology/model guards
but does not require live secret files or an unexpired certificate. Startup,
restart and configuration acceptance still require full input/image/TLS checks;
an expired or missing key must not trap the operator into keeping a stack running.

### Local certificate issuance and trust

Use a dedicated local issuing CA or equivalent trusted local certificate service,
with no purchased domain/certificate. Existing development certificates/keys are
not repurposed. The verification script below generates a fresh restricted CA and
leaf with existing OpenSSL inside the accepted backend image, installs only the
public CA into Windows **CurrentUser Root**, and removes that exact thumbprint
after use. It never imports CA private keys or changes LocalMachine trust.

For a retained local demonstration, generate a separate CA/server key pair in a
new owner-only directory outside Git. The issuing CA needs CA basic constraints
and certificate-signing key usage. The server leaf needs a SAN for the configured
hostname, serverAuth usage and a matching private key. Use RSA at least 2048 bits,
SHA-256 signatures and a short explicit leaf lifetime; the verifier uses 3072-bit
CA/server keys and a three-day leaf. Keep the CA private key offline from services.
For another hostname, also arrange owner-controlled local name resolution;
non-localhost name resolution/public DNS was not configured or accepted here.

Windows trust management for the chosen **public CA certificate**, after checking
its issuer/fingerprint and protecting its private key:

```powershell
certutil -user -addstore -f Root path/to/your-dedicated-ca.crt
# When retiring that demonstration trust, remove ONLY its recorded thumbprint.
certutil -user -delstore Root YOUR_EXACT_DEMONSTRATION_CA_THUMBPRINT
```

Do not delete a CA by a broad name/pattern or remove an existing development CA.
Do not click through certificate errors, disable validation or disable Secure
cookies. Renew the leaf before preflight's one-day safety threshold; replace
only the dedicated TLS files, rerun validation and recreate/reload the proxy in a
controlled operation. A different CA requires explicit trust installation for
each client. Public ACME renewal/public DNS acceptance is outside this local proof.

### Start and verify the configured TLS stack

Keep the existing validated image IDs, five JWT/database secret paths and other
Phase 13.3 inputs. Add the TLS values above, then:

```powershell
python deployment/preflight.py --env-file deployment/.env.production.local
python deployment/stack.py --env-file deployment/.env.production.local up -d --no-build --wait --wait-timeout 180
python deployment/stack.py --env-file deployment/.env.production.local ps --all
```

Preflight renders only non-secret Nginx configuration into the dedicated directory.
The proxy serves HTTPS on container 8443, redirects recognized HTTP hosts from
8080 to the configured canonical HTTPS authority with 308 and rejects unknown
Host/SNI. Published ports remain bound to 127.0.0.1. Its separate 127.0.0.1:8081
liveness listener is container-private, unpublished and never routes application
traffic; an HTTP liveness probe is not a TLS-validation bypass. TLS parsing/key
failures prevent Nginx from starting that listener at all.

HTTPS API requests now route directly from ingress to backend. Frontend joins
only the web network and serves the accepted static assets; its mounted static
configuration preserves the caching/compression/CSP policy and denies `/api`.
Ingress joins web/application networks but never the database network. Backend
and PostgreSQL remain unpublished. Dynamic Docker DNS resolution refreshes edge
upstreams within five seconds; startup dependencies remain health-gated.

Ingress overwrites Host and X-Forwarded-For/Proto/Host/Port, clears Forwarded and
X-Forwarded-Prefix, and never appends an untrusted client-supplied IP chain. The
backend uses native Tomcat forwarding with canonical Spring command-line property
names and trusts **only the fixed ingress address**; private ranges and loopback
are not broadly trusted. Browser Origin/Fetch Metadata/CSRF/Cookie proofs are
preserved. Only the exact configured same-origin business Origin is removed for
the accepted bearer/CORS contract; cross-origin proofs remain visible to backend
authorization. See the versioned [Spring Boot 4.0 proxy guidance](https://docs.spring.io/spring-boot/4.0/how-to/webserver.html).

TLS is limited to 1.2/1.3, forward-secret AEAD TLS 1.2 ciphers, disabled session
tickets and bounded session cache. Unknown SNI handshakes are rejected. Settings
follow the [Nginx SSL module](https://nginx.org/en/docs/http/ngx_http_ssl_module.html).
The HTTPS edge emits the accepted CSP exactly once, nosniff, Referrer-Policy,
X-Frame-Options and local HSTS `max-age=86400` without preload/includeSubDomains.
Equivalent upstream security headers are hidden to prevent duplicate/conflicting
policies; static caching and authentication no-store headers remain intact.

Request foundations: 1 MiB body cap, 10-second header/15-second body timeouts,
5-second upstream connect/30-second send/60-second read timeouts, bounded keepalive,
32 concurrent connections per observed IP, 50 r/s API plus 100 burst and 10 r/s
browser-auth plus 20 burst. Limit responses use 429. Backend account/IP controls
remain authoritative. No automatic write retries, response/body/token logging or
dynamic API compression is introduced. These are foundations, not a public abuse
resistance or load-capacity certification. Operator logs must remain private.

### Reproduce disposable real-backend Edge acceptance

On the verified Windows/Edge platform with existing Node 24/Python/Docker:

```powershell
python deployment/verify-https.py --node node
```

Use `--node` with an existing Node 24 path if the default executable is another
major version. The verifier creates fresh PostgreSQL/JWT/TLS/bootstrap fixtures,
uses the accepted images without rebuilds and temporarily installs only its new
CA thumbprint into CurrentUser Root. Its test-only overlay invokes the existing
administrator bootstrap against the disposable database and enables redacted
access-log instrumentation; production bootstrap remains disabled. This is not
a general administrator/secret-provisioning workflow for Phase 13.5.

Edge runs with `ignoreHTTPSErrors: false`, no certificate-ignore launch flag and
no API mocks. Tests cover actual login, authenticated navigation/reads, reload,
rotation (in-memory cookie hashes only), cross-tab recovery, logout/revocation,
anonymous/invalid bearer requests and missing/wrong/cross-origin CSRF proofs.
Python validates chain/hostname with certificate-required contexts; Node adds
only the specific test CA. A negative check rejects it before trust installation.
The verifier also checks forwarding trust/spoof rejection, redirects, security
headers, body limits, topology, read-only key mounts and invalid TLS startup gates.

Finally removes only its project-owned containers/networks/volume, its exact CA
thumbprint and its newly generated secret files. It compares CurrentUser Root/My
stores before/after and preserves owner trust. If interrupted outside finally,
use `backend/logs/phase134/verification-metadata.json` to identify that exact
temporary project/CA thumbprint; do not delete other trust or production data.
Private evidence is in ignored `backend/logs/phase134/`. Trust-store automation
was verified on Windows only; other client trust stores require platform-specific
installation/verification. No public TLS acceptance or paid infrastructure is claimed.

## Phase 13.6 backup and isolated recovery

Use the [backup policy and commands](../operations/BACKUP_AND_RECOVERY_GUIDE.md) and
[dedicated disaster recovery runbook](../operations/DISASTER_RECOVERY_RUNBOOK.md). The tools use
the accepted PostgreSQL 16 image and refuse owner/development containers and all
existing restore targets. Provision the read-only backup role and protected external
storage once, then configure `deployment/backup-scheduled.py` in the OS scheduler.
No schedule is installed automatically. Retain at least two validated generations;
the default is seven. Monitor job failures, free space and backup age.

Restore only to a fresh `sf_recovery_<random hex>` database. It remains quarantined
until the operator validates data/privileges, reconciles post-snapshot revocations,
grants runtime CONNECT and explicitly changes the recovery backend URL. All restored
refresh sessions are revoked and user security versions assigned a fresh random
recovery epoch before release. Production cutover also requires fresh signing
keys/issuer and reconciliation of post-snapshot account/RBAC changes.
Never restore over the owner's persistent database or reuse its secrets. Fresh
cluster roles come from the existing init-roles script and file-secret lifecycle;
database archives never export PostgreSQL global password verifiers.

Archives are sensitive and locally unencrypted: protected ACLs are enforced, but
disk encryption and an independently encrypted offline copy are deployment
requirements. No external backup service or upload is authorized. Planning targets
are nightly backup / 24-hour RPO and 60-minute RTO, subject to successful schedule,
backup age, dataset and a full incident rehearsal. Local measurements are evidence
for this small synthetic drill only, not production recovery guarantees. See the
implementation report for measured results and remaining operational blockers.

## Phase 13.7 CI and reviewed local delivery

The [CI/CD guide](CI_CD_GUIDE.md) documents main-push/PR validation, the reusable
single Linux pipeline and the manual release-review workflow. Definitions and
representative stages were validated locally; **no GitHub Actions run was executed**.
Do not describe these changes as green remote CI or automated cloud deployment.

CI uses disposable Testcontainers/Compose databases and newly generated file
secrets, never the owner's development DB, keys or environments. External action
references and downloaded tool binaries are pinned; tokens are read-only, raw logs
stay private, release payloads have an explicit allowlist/100 MiB ceiling, retention
is three days and stale PR/ref runs cancel. Full backend tests run once; frontend
type/lint/unit/build and selected Chromium cases run once per pipeline.

Only standard public GitHub-hosted Linux runners are eligible. Private runs are
disabled. Dependency caching/artifact uploads remain off unless the owner confirms
free storage/budget controls with `CI_ZERO_SPEND_CONFIRMED=true`. No account settings,
paid services, workflow publication or scheduled execution were enabled here.

`release-review.yml` is manual, main-only and requires owner-configured protected
`local-delivery-review` reviewers before `LOCAL_DELIVERY_GATE_ENABLED=true`. It
checks protection settings and records a reviewed candidate; it contains no actual
deployment, registry login, image push or cloud connection. Missing/unverifiable
approval rules fail closed. Keep the existing backup, migration, rollback and
isolated restoration procedures for any later owner-approved local delivery.

The newly executed Trivy gate reports unresolved High/Critical image findings;
release assembly is blocked. Review the current implementation report before
delivery. Phase13.6 remains **CONDITIONAL PASS**: encrypted offline-copy/disk and
replacement-host recovery, schedule activation and historical secret-scan findings
are still unresolved. Neither a workflow definition nor a local smoke pass closes
those gates. Stop before Phase13.8.

## Phase 13.8 structured logs and opt-in monitoring

Use [the monitoring and incident-response guide](../operations/OPERATIONS_AND_MONITORING_GUIDE.md)
for health/metrics access, alert thresholds, correlation, retention and diagnosis.
The current backend source adds production-only allowlisted JSON console logs,
correlation completion records and a separate **container-loopback127.0.0.1:9090**
Actuator listener. Only health/metrics GETs are permitted there; no host port is
published and ingress still blocks `/actuator`. Readiness includes DB health;
liveness does not. The production healthcheck uses readiness; development behavior
and the accepted existing images remain preserved.

Build/review the new backend under a distinct tag and explicitly set its image and
expected ID in the dedicated production configuration before enabling the monitor.
Historical accepted defaults are intentionally retained in `.env.example`; an old
image does not acquire new observability through an environment-file change alone.
The accepted frontend/migrator images can be reused with the reviewed read-only
Nginx mounts. Do not overwrite accepted tags or run verification on owner volumes.

Nginx access JSON omits paths/queries/IPs/headers/payloads, generates/replaces public
`X-Request-ID` and forwards it to backend/frontend. Its free-text error sink is
disabled because it may include raw requests. Backend JSON omits arbitrary
messages/arguments/MDC and stack traces; exception class and bounded operational
fields remain. PostgreSQL normal statement/parameter/error-value logging is
suppressed. Operational logs never replace immutable database audit/posting evidence.

```text
python deployment/monitor.py --env-file <production-env-file>
python deployment/monitor.py --env-file <production-env-file> --thresholds <reviewed-monitoring.json> --watch
```

Monitoring is off until explicitly invoked. One sample exits0/2 for normal/alert;
watch mode uses bounded memory, configurable thresholds and a default30-second
interval after each sample. No permanent schedule, external sender, monitoring
container, Prometheus or Grafana was enabled. Use bounded OS output capture if
retaining watch samples. Docker rotation remains5MiB x3files per service; disk
alerts do not automatically delete logs, accepted artifacts or owner resources.

The disposable drill passed43 runtime checks,47 focused backend tests and19
monitor guard checks. Observed aggregate working set was391.924MiB with the accepted
backend,417.338MiB with the candidate idle, and419.345MiB during a short5-second
polling trial. Three one-shot samples averaged3.712s wall/0.073s Python CPU and
18.129MiB peak monitor RSS. These short, noisy local samples are not steady-state
production overhead guarantees. See the report for CPU/log-growth measurements.

Phase13.6 remains **CONDITIONAL PASS**, and Phase13.7's **7 Critical/154 High
occurrences across69 CVEs** remain release blockers. Detailed scan evidence was
preserved, not rescanned or waived. No Phase13.9 hardening, commit, tag, push or
public deployment was performed.
