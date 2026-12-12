# Task 13 implementation report

## Current checkpoint - Phase 13.11 final deployment acceptance

**Date:** 2026-12-10 (Asia/Saigon). **CONDITIONAL PASS for local engineering
acceptance; v0.13.0 release BLOCKED.** Local synthetic deployment PASS;
security/supply-chain NOT ACCEPTED; remote CI NOT VERIFIED; public production
NOT DEPLOYED/BLOCKED. Cost **0 VND**. Stopped after13.11; no Task14, commit/tag/push,
image publication, cloud action, live key rotation or persistent host schedule.

New [final report](TASK13_FINAL_ACCEPTANCE_REPORT.md), [release manifest](TASK13_RELEASE_MANIFEST.md)
and [draft notes](../../docs/archive/RELEASE_NOTES_v0.13.0.md) reconcile every phase, four distinct
acceptance boundaries, metrics, exact artifact/image identities, safety exclusions
and blockers. README/deployment guide now point to current acceptance and pre-expiry
TLS rotation commands, including fail-closed expired-leaf/CA-rollover handling.

**New runtime evidence:**32 live checks passed. Four healthy runtime services,
accepted hardened IDs, loopback-only proxy, private database and separated roles,
42 migrations, trusted HTTPS auth/authorization/CSRF and private management pass.
Two location transfers and two net-zero adjustments were independently approved,
posted/replayed with original keys; makers denied self-approval. Independent blind
stocktaking completed with zero variance. Reports reconcile15 physical/3 reserved/
12 available/150 VND. Temporary checker/counter accounts disabled and verification
sessions revoked. Primary demo and permanent viewer remain operational; no owner
business writes or owner application/credential connection.

Served/configured leaf hashes match; TLS1.3 chain/hostname validation passes.
Leaf expires2026-12-13 12:35:47 Asia/Saigon, CA2026-12-17 12:35:46. Rehearsed signing
and verifying a new leaf without live rotation; deleted only its generated private
key. Expired preflight must fail; normal leaf rotation cannot repair expired CA.
New final synthetic backup404,208 bytes/0.550s; encrypted envelope410,193 bytes;
authenticated decryption and PG16 restore catalog pass. Full encrypted fresh-cluster
recovery/rollback/persistence/Edge and image save-load evidence reused from13.9/13.10.B.
No redundant full restore, regression, image rebuild or vulnerability scan performed.

**New integrity evidence:**24 checks passed. All111 historical artifact hashes,
accepted runtime/raw-scan/SBOM IDs, scan checksum manifest, build-stage IDs, exact
public GnuTLS fixture classification and portable archive hash reconcile. Runtime
JAR SHA256 `0cb5129718804591f7555144e425dcd5b4febb48bc881b6073e443e7b7403fef`,
68,170,854 bytes,42 migrations; no prohibited application resource paths. It stays
private inspection evidence, not a release artifact. Historical frontend ZIP is
static-assets-only. Actual versions: Temurin21.0.13.1+2, Boot4.0.10, PG16.16,
Nginx1.30.9; build Node24.24.0/npm11.21.3/tar7.5.24/glob13.0.7/minimatch10.2.5.
Source matches accepted regression snapshots:314 backend/70 frontend source files
plus checked descriptors/locks. Inherited447 backend/52 unit/seven Chromium results
are not rerun or double-counted. Current one-shot healthy monitor423.360 MiB/3.01%
is not a capacity or trend claim; full13.10.B measurements remain in final report.

**Repository hygiene correction:** global `secrets/` ignoring hid two required
public shell adapters from fresh checkout. Added exact exceptions for
`deployment/secrets/backend-start.sh` and `pg-client.sh` only; nine path guards
confirm other/nested secrets, owner keys/envs/evidence remain ignored. Helper bytes,
runtime mounts and all469 anchored runtime/build/test inputs remain unchanged.
This intentional `.gitignore` change is disclosed, not called an unchanged file.
No dependency/scanner/security gate was weakened. Local workflow policy passes.

**Final release contents:** explicit documentation/metadata-only review bundle and
SHA256SUMS under ignored13.11 evidence. Deployable packaging stays blocked. No
owner credentials/private-key bodies, environments, raw evidence, database backups,
inspection JAR or portable image archive is a payload. A historical private test log
among111 preserved artifacts is explicitly not exportable. Final inventory/secret/
checksum/link validation and preservation results accompany the manifest.

**Preservation:** final check results below cover47 owner fingerprints,111 existing
artifacts, all accepted image IDs/tags, owner secrets/development files,353 prior
evidence files, original running container/Java identities and demo health. New
synthetic audit activity is retained; temporary inspection containers removed.
No owner data-volume deletion, original secret rotation or history rewrite.

**Final validation PASS:**13 preservation assertions confirm47 owner fingerprints,
111 artifact entries, all original image tags/IDs,353 prior evidence files and469
runtime/build/test inputs unchanged. Original owner/demo container start times and
development Java identities are unchanged; four demo runtime services healthy;
only proxy loopback bindings; verification sessions revoked; totals15/3/150 retained;
temporary inspection containers removed. Workflow actionlint/policy and nine ignore
path guards pass. Full publication-eligible scan covers703 files with0 unclassified
findings; one exact pre-existing header-only marker remains narrowly classified.
No historical provenance closure is inferred. Documentation links, explicit review
payload/ZIP membership, known-secret/private-key/database exclusion and checksums
are validated in13.11 evidence. Deployable release assembly remains blocked.

**Open gates unchanged:**21 High build-tool CVEs, five Medium findings without owner
acceptance, missing historical-secret provenance/absent commit, independent-host
recovery, physically offline media/key custody, disk encryption, reviewed/installed/
observed operational schedules and actual remote CI. No public readiness or clean
supply-chain verdict. Next: supported remediation, sanitized original provenance,
existing independent recovery hardware/media/custodian and separately approved
scheduling/remote publication; resolve required gates before release. **Task13.11
consolidation stops here; Task14 not started.**


## Historical checkpoint - Phase 13.10.B

**Date:** 2026-12-10 (Asia/Saigon). **PASS for the explicitly authorized local
production-style synthetic demo; public/release gate remains BLOCKED. Cost0 VND.**
Stopped before Phase13.11. No public/cloud/tunnel/paid infrastructure, account/card,
commit/tag/push or image publication. No persistent OS job activated.

[Zero-cost deployment plan](../../docs/guides/ZERO_COST_DEPLOYMENT_PLAN.md) and
[production deployment guide](../../docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md) now lead with
executed local acceptance, exact launcher commands, private credential access,
measurements, portable provisioning, rollback and scheduling limitations. Prior
phase sections remain historical; Phase13.10.B was explicitly approved by owner.

**Runtime:** healthy `https://localhost:18443`; project `stockflow-prod-demo-cb279e7475ac`.
New dedicated PostgreSQL volume/private networks and external generated DB/JWT/TLS/
backup secrets; only proxy ports18088/18443 bind127.0.0.1. Backend/database/management
stay unpublished. Same four exact hardened image IDs reused, proxy sharing frontend;
no image rebuild, application dependency/lockfile or unsupported upgrade.

**New files:** `deployment/demo.py` (guarded start/stop/status, exact demo-CA trust
lifecycle), `deployment/verify-local-demo.py` (one-time focused deployment/verification,
refuses existing configuration), `deployment/demo-browser.cjs` (real Edge smoke).
Ignored `deployment/.env.demo.local` contains only nonsecret config/file paths.
All generated passwords, keys, archive/image kit and copied deployment tree remain
in new protected external `%LOCALAPPDATA%/StockFlowDemo-...` storage. No owner
secret/data file enters the runtime, image archive or portable public tree.

**Focused execution:** 47 deployment checks plus6 real-browser checks recorded
before supplemental launcher/portability/preservation checks.42 Flyway migrations
success, migration job exit0; trusted HTTPS auth; operator password changed via
API, bootstrap disabled/mount and initial password file removed. Master data is
created through authenticated APIs (no business SQL seed). Purchase20 at10 VND,
receipt/post, sale/reserve/issue5 and remaining reserve3 yield **physical15,
reserved3,available12,value150 VND**. Quantity/valuation/dashboard and fulfillment
reports agree. Original economic idempotency keys replay without duplicate effect.
Viewer reads products but cannot write/admin; anonymous/CSRF denial and private
Actuator routing verified. All verification sessions revoked through HTTPS APIs.

Healthy monitoring and deliberate backend-stop alert verified. Whole-stack graceful
stop has lifecycle logs and no OOM/exit137; restart preserves business fingerprints.
Config-only pool4 candidate authenticated; rollback restores exact current image
and pool5, preserving business state. This does not certify arbitrary binary/schema
rollback. Signed/encrypted synthetic backup authenticated while source PG/API
stopped; new cluster restored quarantined, compared business/Flyway/sequences/
constraints/indexes and revoked sessions, then fresh-key HTTPS and idempotent replay
passed. Authentication security state intentionally changes on restore. Portable
public-input tree ran copied preflight/Compose with separate secrets/project/volume
on the **same engine**; exact disposable target resources removed, main demo retained.
Local image save/load verified4 exact IDs,287,596,032-byte archive. No registry push.

**Measured:** clean startup56.523s; stop3.816s; restart51.621s; compatible configuration
rollback33.439s. Three post-request aggregate RAM samples470.584?473.007 MiB and
CPU0.20?3.32% (100%=one logical core).10 sequential authenticated TLS requests per
endpoint: median30.609/42.240/37.871/59.651ms for products/quantities/valuations/
dashboard; nearest-rank p9567.157/49.337/72.346/77.338ms (n10 means maximum).
PG allocated54,345,728 bytes/logical database13,589,527 bytes; writable container
layers81,920 bytes;4 images sum1,421,100,444 logical bytes without deduplicating
shared layers (images reused). Dump0.486s/399,542 bytes, signed encryption2.097s/
405,577 bytes, decryption/authentication2.854s, fresh import3.734s and restore-start-
to-HTTPS-login60.064s. Local image save/load30.243s. No sustained-load/peak-capacity,
public readiness, independent-host/full-incident RTO or remote CI claim.

**Failed attempts retained:** all business/recovery checks passed before the initial
Windows `Import-Certificate` invocation failed because noninteractive UI was
unavailable. Reused the accepted Phase13.4 exact CurrentUser `certutil` mechanism;
new CA installed and real TLS browser validation passed. Initial browser assumption
allowed viewer dashboard navigation; actual policy correctly denied REPORT_READ.
Harness now verifies permitted product/unit routes, while reports remain verified
using the private operator. No role grants or app security control was changed.
Failed summaries/redacted diagnostics remain private alongside final evidence.

**Preservation and final validation PASS:** all47 owner fingerprints match entry
and Phase13.10.A; all111 release artifact hashes, all accepted image tags/IDs,
owner secrets/protected development files and328 prior evidence files unchanged.
Original Docker container IDs/running state/start times and both development Java
process IDs/start times match entry. Final4 demo runtime services healthy, ingress
bindings only127.0.0.1, synthetic balances/value unchanged,0 active verification
refresh sessions. Generated passwords/private keys/passphrase are absent from
container environment/inspection and console logs. All local document links resolve;
Python compilation and `git diff --check` pass. Targeted Gitleaks scan of the new
scripts/updated documents has0 findings; launcher guards reject owner `.env` and
project-identity override. Full regressions and vulnerability scans were not repeated;
accepted Phase13.0?13.10.A results are inherited with unchanged runtime/application
inputs. Launcher stop/start tested exact demo-CA removal/reinstallation; local
save/load preserves4 exact image IDs. Main demo is left healthy for owner use.

**Open gates unchanged:**21 High build-tool CVEs and5 Medium; historical-secret
report/absent commit provenance; independently available replacement host; physical
offline media; disk encryption; approved/installed/observed operational scheduling;
remote Actions and release approval. The encrypted copies/keys remain on this host;
local restoration and save/load are not physical/off-host verification. Use the
plan's provisional RPO24h/RTO2h and separate schedule approval; plaintext-only
`backup-scheduled.py` does not automate encryption/copy. Owner may use the local
demo now, supply sanitized secret provenance and identify existing recovery media/
host/operator; further publication, scheduling and Phase13.11 need new approval.


## Historical checkpoint ? Phase 13.10.A

**Date:** 2026-12-10 (Asia/Saigon). **Readiness preparation complete; release
BLOCKED.** Cost **0 VND**. Stopped before Phase13.10.B pending explicit owner
approval. No accounts/payment information/cloud resources, public deployment,
commit/tag/push, domain purchase or image publication.

[docs/guides/ZERO_COST_DEPLOYMENT_PLAN.md](../../docs/guides/ZERO_COST_DEPLOYMENT_PLAN.md) supplies the
current official-source hosting comparison, capacity analysis, selected primary
and fallback, portable synthetic provisioning, backup/scheduling acceptance,
rollback, replacement-host drill, remote Actions instructions and exact owner
steps. [docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md](../../docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md)
now leads with the current stop point; older phase sections remain historical.

**Selection:** primary existing local Compose with >=2 GiB reserved (4 GiB preferred),
trusted loopback HTTPS and isolated synthetic PG16. Fallback is another existing
owner-controlled amd64 Docker host, subject to independent recovery verification.
Oracle A1 is a conditional future public candidate only: current official docs
state2 OCPU/12 GB tenancy allowance, not the older4/24 figure. Card/capacity,
ARM compatibility, idle reclamation and public TLS remain unresolved. Render and
Koyeb512 MB/0.1 CPU offers do not provide realistic headroom/durable free DB service;
Google1 GiB has billing/IPv4/egress risks. No public architecture is approved.
Inherited423.726?426.336 MiB measurements are short synthetic samples, not peak
capacity. Current steady limits total1,152 MiB, plus512 MiB transient migrator and
host overhead; do not claim an unchanged stack fits a1 GiB host.

**New investigation:** queried official registry metadata and inspected the exact
accepted frontend compiler image with network disabled, read-only root, bounded
resources and no mounts/secrets. Installed npm11.21.3 and latest npm12.2.3 both
require tar7/glob13/minimatch10. Actual pacote/node-gyp consumers also requiretar7.
Newest tar7.5.24/glob13.0.7 already applied; minimatch10.2.6 does not meet recorded
fixed11.x versions. No supported applicable High fix/backport found. No image,
application dependency, Dockerfile, lockfile or scanner gate was changed. All21
High and5 Medium findings remain OPEN, individually preserved in new
[readiness review ledger](../../deployment/phase1310a-security-review.csv).
Phase13.9 raw scan/SBOM/runtime0 findings are reused, not newly scanned. No unsupported
major override, metadata deletion, suppression or severity waiver introduced.

**Recovery/operations:** local Docker context inventory exposes only Desktop/default
local endpoints; WSL lists only docker-desktop. No independent recovery environment
was available. Replacement-host acceptance remains BLOCKED. Reused Phase13.9's10
crypto guards and91 runtime/recovery checks, including signed encrypted second-cluster
recovery; a directory copy is not disconnected media or separate host. Prepared
exact keygen/seal/unseal/restore procedures and schedule evidence checklist; did
not create an owner backup, install jobs, change disk encryption or claim offline
custody. The existing scheduled wrapper is explicitly documented as plaintext-only;
a reviewed encryption/copy/retention wrapper and actual unattended observations
remain required. RPO24h/RTO2h are provisional full-incident targets, not measured
operational guarantees. Remote Actions instructions describe expected gate failure
and exact evidence required, with no claim of remote success.

**Evidence and preservation:** private new evidence under `backend/logs/phase1310a/`
contains registry investigation, supported-line metadata, actual consumer contracts,
before/after preservation and validation summaries. Before work all47 owner
fingerprints matched Phase13.9; protected files, accepted tags and321 prior evidence
files were anchored. Final checks are recorded below. No full regression rerun is
necessary for documentation/ledger changes and read-only investigation. Accepted
Phase13.0?13.9 tests/results remain inherited. The historical missing secret report
and absent commit119c685e4df7080385c41e44f9b5681e31da2d7e remain OPEN; reachable-history
scan success cannot resolve unavailable provenance.

**Final newly executed checks:** all47 owner fingerprints match entry and13.9;
protected files/secrets/development inputs unchanged; all original image IDs,
all111 release artifacts and321 prior evidence files unchanged. The readiness
ledger retains exactly21 High/5 Medium rows. All local links in the three updated
documents resolve; `git diff --check` passed. No runtime/business regression or
new vulnerability scan is represented as executed in this phase.

**Remaining blockers / owner actions:** supported build-tool remediation with
all-stage scan/test evidence; historical-secret provenance; independent host/media/
full-disk-encryption acceptance; installed and observed operational schedules;
remote CI and reviewer approval; realistic loaded capacity and restricted demo
acceptance. Owner must identify existing recovery hardware/media/operator, supply
sanitized provenance, then explicitly approve13.10.B isolated local work. Git
publication/remote CI and any future public hosting require separate authorization.
No owner data/credentials/admin account is exposed. Do not interpret readiness
preparation as acceptance of deployment or permission to proceed.


## Historical checkpoint - Phase 13.9

**Date:** 2026-12-10 (Asia/Saigon). **CONDITIONAL PASS for local security
remediation; release remains BLOCKED.** Strict expenditure0 VND. No remote CI
success, commit/tag/push, image publication or public deployment. Stop before13.10.

The [dedicated hardening report](../../docs/security/SECURITY_HARDENING_REPORT.md) contains the
full changed-file inventory, exact image IDs, evidence locations, remediation
decisions, remaining individual CVEs, recovery limitations and measurements. Its
[sanitized ledger](../../deployment/security-findings-before-after.csv) maps every
before/remaining occurrence to exact component/version/fix/applicability.

Inherited detailed Trivy evidence was retrieved and preserved. Fresh current
Phase13.8 runtime scan:7 Critical/154 High,69 distinct CVEs. Final patched runtime
images:0 Critical/0 High (all other severities also0). Actual compiler stages still
have21 High tar CVEs plus5 Medium findings; vendor-compatible major fixes are
unavailable in current npm's dependency contract. These remain unacceptable
release blockers. All severities are retained and CI now scans actual build stages;
no suppressions, thresholds or security gates were weakened. Before/after
CycloneDX SBOMs and raw reports remain private local evidence.

Remediation: supported digest-pinned Temurin21/Node24/Nginx1.30.9/PG16.16 inputs,
signed Alpine patches, replacement of initialization-only Go gosu with signed
su-exec, exact checksum-compatible npm tar/glob patches, fresh-volume image guard,
PostgreSQL readonly/minimal capabilities, separated login/refresh ingress quotas,
restricted backup membership and safe bounded refresh-family retention. Application
Maven/npm dependency locks did not require changes. Original accepted images remain.

Verification: targeted60 backend tests passed, then full447 tests passed with
failures/errors/skips0 on the patched PostgreSQL Testcontainers image (735.025s).
Frontend typecheck/lint/build,52 unit tests and7 representative Chromium browser
tests passed in an ignored independent workspace (43.46s). Application npm audit0.
The52 unit tests also pass in the exact patched Linux Node24.24.0 compiler image
with read-only source, bounded temporary caches and network disabled (2.94s).
Workflow syntax/security policy and16 negative/positive release guards passed;
remote GitHub Actions was not run. Crypto's10 authentication/integrity/overwrite
guards passed. Final runtime/recovery outcomes and measurements are recorded in
the dedicated report; unavailable evidence is not marked complete. Final isolated
drill:91 checks PASS, including encrypted second-cluster restore with fresh keys,
business/Flyway/sequence/index/constraint equality, revoked-session rejection,
trusted HTTPS login and receipt/issue idempotent replay. The drill exposed and
fixed missing backup-role ACL provisioning on a genuinely fresh cluster.

Measured backup0.524s/398,453 bytes; restore3.036s; observed recovery to HTTPS
authentication51.462s. Encryption1.874s/406,603-byte envelope; decryption/signature
verification2.825s; second-cluster import3.103s; restore-start-to-login58.750s.
Aggregate four-service memory423.726–426.336MiB, CPU12.22–21.46% during local
verification; log growth0 bytes over9.141s. These small synthetic/warm-image
measurements exclude physical recovery, host provisioning and operator response.
Disposable containers/volumes/keys/archives were removed; original dev services
and all preservation anchors remain intact.

Current publication source and23 reachable Git commits have no unclassified secret
findings. Header-only verifier marker and public GnuTLS fixtures require exact
reviewed hashes. The unavailable original blocked commit/report remains OPEN;
no owner exposure is verified, no clean-history guarantee is made, and no owner
credential was rotated. Encrypted local-copy recovery does not close disconnected
media, host disk encryption, replacement-host or scheduled operational recovery
gates. Phase13.6 remains CONDITIONAL PASS. Phase13.7 release gate remains blocked.

Preservation anchor: all47 owner fingerprints, all111 accepted artifact hashes,
original image tags, owner secrets/development files and every prior recovery,
scan and observability evidence file remain unchanged. The explicit frontend
build-context change adds only the two reviewed patch inputs; it is separately
checked, not represented as an unchanged production build file.

## Historical checkpoint — Phase 13.8

**Date:** 2026-12-10 (Asia/Saigon).<br>
**Phase:** 13.8 — logging, health, metrics and lightweight operational monitoring.<br>
**Verdict:** **CONDITIONAL PASS: focused local observability acceptance PASS.
Phase13.6 recovery gates and Phase13.7 security/release gates remain unresolved.
No public readiness, remote CI success or Phase13.9 acceptance. Cost:0 VND.**

### Implementation and changed files

- New production-only `operations/SafeJsonEncoder.java`,
  `RequestObservationFilter.java`, `OperationsConfiguration.java`.
- `backend/src/main/resources/application-prod.yml`, new `logback-operations.xml`,
  `backend/docker/healthcheck.sh`, new `OperationsTests.java`.
- `deployment/nginx/edge.https.conf.template`, `proxy-headers.inc.template`,
  `frontend.static.conf`; `docker-compose.production.yml`; explanatory comments in
  `deployment/.env.example` without changing historical accepted image defaults.
- `deployment/monitor.py`, `monitoring.example.json`, `verify-monitor.py`,
  `verify-monitor-guards.py`, `build-operations.py`,
  `verify-operations-preservation.py`, `scan-operations-source.py`.
- `docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md`, `docs/operations/OPERATIONS_AND_MONITORING_GUIDE.md`, this report.

Existing Actuator/Micrometer/Logback dependencies were reused; no POM, frontend
application, dependency lock, database schema/migration or business implementation
changed. Only the backend image was rebuilt, once successfully, under the new
`stockflow-backend:phase138-844cddab9093` candidate tag. Accepted backend, frontend,
migrator/PostgreSQL tags and accepted target/dist/release artifacts remain intact.
The frontend/migrator images were reused; Nginx policy is already a read-only mount.

Application logging is an explicit JSON field allowlist, not a best-effort regex
over arbitrary text. It records time/service/event/level/logger, valid correlation,
bounded method/category/status/duration and optional exception class. It never
serializes arbitrary message text, arguments, unknown MDC, stack traces, SQL,
headers/cookies, payloads, query values, personal records or monetary values.
The production-only request filter precedes security, emits completion status and
restores/clears MDC even on failure. Development logging/security stays unchanged.

The edge replaces any supplied correlation ID with its generated32-hex ID and
returns/forwards it; backend and frontend log the shared value. Nginx JSON omits
URLs, IPs, headers and payloads, and bounds arbitrary methods to OTHER. Free-text
Nginx errors go to `/dev/null`; diagnosis uses structured upstream status/timing,
backend completion and private health. PostgreSQL statement/bind/nonfatal business
error logging is suppressed; fatal/panic operational messages remain private.

Production management binds127.0.0.1:9090 in the backend container only. A separate
read-only security chain permits loopback health/metrics GETs, denies other routes
and non-loopback peers, and exposes no environment/loggers/dumps/JMX. No management
host port, frontend permission shortcut or operational credential was introduced.
Readiness includes DB health, liveness excludes it; Docker uses readiness. The
explicit dev health probe remains8080. Metrics include HTTP/JVM/CPU/Hikari, exclude
management self-traffic, and cap URI series at100 without rejecting requests.

The opt-in host Python monitor samples read-only numeric/status data, container
working set/CPU, host/volume free space and interval HTTP/pool behavior. It has
finite configurable thresholds, consecutive watch failure handling, JVM/counter
reset detection and bounded in-memory state. It emits local JSON/exit2 alerts,
never sends messages or mutates services/data. No optional monitoring service,
exporter, schedule, socket sidecar, Prometheus or Grafana was enabled.

### Executed verification — newly measured local evidence

Evidence: ignored `backend/logs/phase138/` contains `build-result.json`,
`runtime-result.json`, `monitor-guard-result.json`, `monitor-samples.json`,
`watch-samples.jsonl`, `sanitized-log-sample.json`, `preservation-result.json`,
`current-tree-result.json`, owner fingerprints and protected/evidence hash anchors.
Build/test logs remain private, never uploaded. The backend build used an ignored
source copy, preserving accepted existing Maven/JAR/dist outputs.

- **47 focused backend tests PASS:** six new observability tests plus41 accepted
  authentication/security integration cases, PostgreSQL16 Testcontainers, zero
  failures/errors/skips. Maven59.657s; backend image27.331s with existing caches.
  An initial compile-only attempt exposed package visibility in the new test seam;
  corrected before any tests/image build passed. `build-attempt1.json` is retained.
- **43 runtime checks PASS:** fresh synthetic production Compose, real trusted
  HTTPS/authenticated product read, rejected login/bearer, validation/business
  errors, root/readiness/liveness, protected operational paths and peer-network
  rejection, required Micrometer meters and sanitized tags, shared correlation,
  sensitive-value exclusion, monitor sampling and real rotation/retention.
- A stopped disposable PostgreSQL produced503 readiness and200 liveness; the
  backend became Docker-unhealthy and emitted a correlated500 without payload.
  The monitor alerted; DB restart recovered readiness and authorized requests
  without restarting the backend. Observed DB recovery11.391s.
- Rotation used16KiB/two-file **verification-only** limits and360 synthetic
  requests. Default production model/driver options remained5MiB/three files on
  all five services. Old backend events disappeared while latest backend/frontend
  events remained, with retained payload sizes below32KiB per tested request
  service. Driver envelopes are separate from reported payload bytes.
- **19 monitor guard checks PASS:** healthy/no-alert, readiness/liveness/container/
  metric/disk failures, memory/CPU/pool pressure, rate/mean-latency thresholds,
  low-volume suppression, counter/JVM-reset baseline and rejected unknown,
  excessive/NaN/invalid threshold configurations.
- Publication-input Gitleaks reuse found zero unclassified new findings. The
  existing exact-source-hash header-marker classification was retained; original
  unavailable historical findings remain unresolved. No owner ignored key/env or
  accepted artifact entered the source export. Python compilation/whitespace pass.

Two preliminary runtime attempts exposed verifier assumptions: the product API
correctly rejects an unsupported query key, and root health legitimately adds the
fixed group-name metadata. The harness now verifies the query rejection separately
and permits only status/group-name keys, never details/components. Those attempts
remain `runtime-attempt1.json` and `runtime-attempt2.json`; no app security was
weakened or image rebuilt to accommodate them. No unrelated full backend/frontend/
Edge suite or repeated business regression was run. Prior architecture, TLS and
business evidence is reused where source/configuration remains applicable.

### Resource and log measurements

Existing Docker Desktop Linux/amd64 engine, existing host, unchanged production
service limits, same disposable DB/keys/network. Three Docker working-set/CPU
samples per phase after short warm-up; CPU percentages sum across logical CPUs.
The backend switch and tiny representative product fixture make this an observed
comparison, not a controlled causal benchmark or production sizing result.

| Measurement | Observed result |
| --- | ---: |
| Accepted backend stack mean working set | 391.924 MiB |
| Candidate stack idle mean working set | 417.338 MiB |
| Observed idle difference | +25.414 MiB |
| Candidate during short5s polling trial | 419.345 MiB |
| Observed polling difference from candidate idle | +2.007 MiB |
| Aggregate CPU means: accepted / candidate idle / polling | 2.820% / 2.147% / 8.753% |
| One-shot monitor mean wall time, three samples | 3.712 s |
| One-shot monitor mean Python CPU | 0.073 s |
| Peak monitor process RSS | 18.129 MiB |
| Candidate recreation to Docker healthy | 33.154 s |
| Ten authorized product requests | 0.451 s |
| Payload log growth for those ten: backend / proxy / frontend | 2,970 / 1,950 / 0 bytes |
| Payload retained after forced rotation: backend / proxy / frontend | 21,905 / 11,895 / 19,635 bytes |

The short aggressive watch trial completed one monitor sample while the resource
window was observed; CPU samples were bursty. It is not a sustained or default30s
overhead guarantee. Python CPU/RSS excludes child Docker CLI/daemon overhead.
Nominal production log cap is75MiB across five services, plus final-record/driver
overhead; rotation does not cap databases, images/caches, backups or host captures.
The monitor warns rather than pruning data or deleting evidence. Optional service
overhead is zero when no monitor is invoked; the application observability listener
and metrics remain enabled in the new production image.

### Preservation and carried-forward blockers

Read-only repeatable-read owner fingerprints matched **47/47** before/after and the
Phase13.7/13.6 reconciled anchor, retaining the established AUTH-event exclusion.
Owner demo/business data, existing environment/private keys, development Compose/
launchers/hooks, four accepted image identities and all111 release inventory entries
matched. Of309 existing backend inventory entries,308 are unchanged; the only
authorized existing source modification is `application-prod.yml`. Operations code,
logback resource and six tests are additions; existing business/security/test source
is unchanged. The intended production health script/Compose/Nginx changes are
recorded above. No owner DB application login, restore, reset, truncate, credential
rotation or persistent-volume mutation was performed.

All Phase13.6/13.7 evidence hashes, including detailed raw Trivy reports and the
sanitized ledger, matched the preservation anchor. **7 Critical/154 High occurrences
across69 distinct CVEs remain unresolved release blockers**. No rescan, CVE waiver,
security-gate weakening, accepted-image replacement or Phase13.9 remediation was
performed. Original historical secret-scan evidence remains unavailable/unresolved.

Phase13.6 remains **CONDITIONAL PASS**: full-disk encryption, independently encrypted
offline-copy/decryption and replacement-host recovery verification, plus operational
backup schedule activation remain gates. Remote GitHub CI/environment/storage
acceptance is still pending. The new observability candidate is not a security or
public-production release approval. Sustained/load monitoring and host-specific
disk/quota/notification operation remain unverified; no such guarantees are claimed.

Only exact uniquely owned disposable production resources and synthetic secrets
were removed. No owner trust installation or public exposure was used. Existing
images/artifacts and detailed evidence were retained. **Infrastructure cost0 VND.**
**Stopped before Phase13.9.** No commit, tag, push, public deployment or paid service.

## Historical checkpoint — Phase 13.7 (security/release blockers remain in force)

**Date:** 2026-12-10 (Asia/Saigon).<br>
**Phase:** 13.7 — GitHub Actions CI/CD definitions and representative local checks.<br>
**Verdict:** **CONDITIONAL PASS for local workflow/tooling validation. Container
security gate FAIL; release BLOCKED; actual GitHub Actions execution NOT RUN.
Phase13.6 remains CONDITIONAL PASS with all recovery gates preserved. Cost: 0 VND.**

### Implemented workflow structure

`ci.yml` handles main pushes, pull requests and reusable workflow calls on one
standard public `ubuntu-24.04` runner. Read-only full-history checkout, Java21/
Node24, optional dependency-only Maven/npm caching, actionlint/policy, redacted
Gitleaks history/current scans, one complete Maven verify/Testcontainers regression,
one frontend type/lint/unit/build/Chromium selection, three production image builds,
fresh isolated production Compose/trusted-HTTPS smoke, npm/Trivy audits and gated
versioned release/checksum assembly. PostgreSQL and the three built images are
scanned; proxy shares the frontend image. No unnecessary matrix or duplicate test
suites inside one workflow. Production Docker compilation remains necessary for
image-build verification and skips backend tests as before.

All external actions are immutable 40-character refs, installer binaries have
reviewed SHA-256 pins, checkout credentials are not persisted and default token
permission is contents-read. No pull_request_target, self-hosted runner, repository
secrets, owner database access, OIDC, registry login or publication step. PR build
logic still has Docker access inside an unprivileged-to-production disposable
GitHub runner; never execute untrusted PRs on the owner host.

`release-review.yml` is manual/main-only and reuses CI once. Review is disabled by
default, requires a protected `local-delivery-review` environment when enabled,
and refuses missing reviewers/self-review prevention or administrator bypass.
Read-only API verification is prepared, not remotely exercised. Even approval
only records a reviewed candidate; no actual deployment command exists.

Workflow timeout 45 minutes, per-stage bounds, stale CI cancellation, serialized
review and always-run exact-project cleanup are present. Optional artifacts have
three-day retention, a 100 MiB total uncompressed payload ceiling, version/commit
names and SHA-256 inventory. Only approved JAR/static assets and sanitized JSON
are eligible; raw logs/XML/browser state/scanner reports/secrets/backups/images are
excluded. Release assembly refuses partial backend subsets, failed dependency/
security tests and High/Critical findings. Actual release payload assembly/upload
remains blocked by current scan results and lack of a full new CI run.

### Changed files

- `.github/workflows/ci.yml`, `.github/workflows/release-review.yml`.
- `ci/install-tools.py`, `tools.lock.json`, `pipeline.py`, `smoke.py`,
  `validate-policy.py`, `release-gate.py`, `summary.py`, `gitleaks.toml`.
- `ci/local-verify.py`, `local-followup.py`, `verify-guards.py`, `scan-working-tree.py`.
- `frontend/playwright.ci.config.ts`, `frontend/vite.ci.config.ts`.
- `deployment/verify-ci-preservation.py` (local-only owner read checks; never CI).
- `docs/guides/CI_CD_GUIDE.md`, `docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md`, this report.

No accepted application/test/migration, dependency lock, development Compose,
secret or accepted Dockerfile/image tag was changed. Prior uncommitted
Phase13.0–13.6 files remain inherited and preserved.

### Executed local verification

Local evidence is ignored `backend/logs/phase137/` and its uniquely named ignored
source workspace. It is **not GitHub Actions output**. Existing Windows host,
Java21, Node24.14.0 for frontend checks, Docker Desktop Linux engine and pinned
CLI tools were used. Production builds use pinned Node24.23.0 image as before.

- actionlint 1.7.11 YAML/expression checks and security/resource policy: PASS.
  Local actionlint disabled unavailable shellcheck; Ubuntu actionlint may also use
  installed shellcheck. Python compilation and whitespace checks: PASS.
- Authentication Testcontainers integration: 16 tests passed. The initial combined
  run had one harness error among 13 persistence cases because the disposable copy
  omitted `docs/AUTHORIZATION_MATRIX.md`; copying that existing required fixture
  and rerunning only the persistence class passed all13. No application/test fix.
  These 29 representative tests are newly executed. Accepted 441 full regressions
  remain inherited against unchanged309 source entries; full441 is configured for
  remote CI, not claimed newly executed here.
- TypeScript, ESLint,52 Vitest tests and Vite production build: PASS. Seven selected
  Chromium cases pass, no skips/flakes. A first browser startup inherited Vite's
  development SSL plugin; a dedicated loopback static-preview config corrected it.
  One Windows Edge/forced-restart case with hardcoded HTTPS/profile assumptions is
  explicitly outside the Linux selection; accepted Edge evidence is retained.
- Gitleaks defaults: one reviewed generic-key false positive was the deterministic
  UUID in the accepted session serialization test. Exact value AND exact-file
  exception only; current/reachable-history rescans pass. Original unavailable
  historical findings remain unresolved. No credential value was exported.
- All three production images built under new candidate tags: PASS,7.695s total
  with existing BuildKit caches. Accepted images/tags were not overwritten.
- Fresh production Compose, migrations, trusted HTTPS/auth, cookies/CSRF, private
  ports and ordinary non-bootstrap restart:10/10 checks PASS,95.590s measured smoke
  interval (101.635s outer invocation including provisioning/cleanup overhead).
- npm audit: zero vulnerabilities. Trivy OS and Java dependency analysis completed;
  security gate intentionally FAILS on the image findings below. Adding PostgreSQL
  reused completed app scans and scanned only the additional image locally.
- Sixteen targeted guard checks: PASS, including bad/mutable action refs, write
  permissions, privileged PR trigger, absent timeout, wrong-file UUID detection,
  tampered binary checksum, mocked reviewer/self-review/bypass rules, subset-test
  release refusal and Critical-finding release refusal. Mocked API checks do not
  prove actual GitHub environment protection/approval.

A final all-publication-input export scan also classified the Phase13.1 image
verifier's header-only PEM marker list: exact path/rule/line39 plus exact
LF-normalized source SHA-256 are required. No key body is present; changed content
is not waived. This narrow source classifier is covered by positive/negative guard
checks, distinct from the UUID exception, GnuTLS fixtures and unavailable historical
findings. No owner ignored environment/key/artifact was copied to the scanner export.

### New scanner finding ledger — unresolved release blockers

Trivy0.69.3 reported the following package/image occurrences on2026-12-10. These
are scanner findings, not a completed exploitability assessment. Shared packages
and CVEs recur across images; do not interpret occurrence counts as unique CVEs.

| Image | Critical | High |
| --- | ---: | ---: |
| Backend candidate from accepted Dockerfile | 0 | 12 |
| Frontend / shared proxy runtime | 5 | 28 |
| Migrator candidate | 0 | 12 |
| Pinned PostgreSQL16 runtime | 2 | 102 |
| Total occurrences | 7 | 154 |

There are69 distinct High/Critical CVE identifiers across these results. Metadata
includes affected package, installed/fixed version, severity and image; full
sanitized inventory is in private `backend/logs/phase137/bundle/container-audit.json`. Frontend
Critical reports include brotli/nginx; backend/migrator High reports include busybox,
OpenSSL and sqlite libraries. PostgreSQL reports include Debian packages and its
Go helper binary. Unfixed findings are not hidden. Applicability, reviewed base
updates and compatible rebuilds remain blockers; no accepted image was replaced,
finding suppressed or unrelated security-hardening phase implemented.

Historical findings remain independently unresolved: the original blocked commit/
scanner report is unavailable. The new exact UUID fixture exception and inherited
GnuTLS public-self-test classification do not close that original evidence gap.

### Cost, preservation and remaining gates

Strict expenditure:0 VND. No GitHub workflow or storage usage was incurred. Current
official public-runner/free-storage conditions are linked in CI_CD_GUIDE.md. Only
standard public Linux jobs are eligible; private jobs skip rather than silently
consume paid allowances. Dependency cache/artifact upload defaults off pending
owner confirmation of storage caps and stop-spend controls. No billing/account/
environment/branch-protection settings changed. Estimated cold hosted pipeline
15–30min, warm8–18min; not measured remotely and not a performance guarantee.

Read-only current owner fingerprints and accepted files/images/artifacts are
verified before/after against the Phase13.6 anchor, retaining established AUTH-event
audit exclusion. All47 owner fingerprints, existing demo/business rows, owner
secrets/development files, four accepted images,309 backend source entries and111
release inventory entries matched; all five preservation-result checks passed.
Local builds ran in a new ignored source
copy, preserving accepted target/dist/JAR artifacts. Only exact project-owned
Compose resources and synthetic secrets were removed; no owner database restore,
reset, truncation, credential rotation, existing-volume mutation or global pruning.

Remaining gates: reviewed High/Critical image remediation/applicability; actual
owner-authorized GitHub Actions run and Linux-runner evidence; owner account
storage/budget and protected-environment settings; successful complete release
assembly after gates pass; original historical scan correlation; Phase13.6 full-disk
encryption, independently encrypted offline-copy/decryption and replacement-host
recovery verification, plus operational schedule activation. Phase13.6 stays
**CONDITIONAL PASS**. No production/public readiness or remote CI success claimed.

**Stopped before Phase13.8.** No commit, tag, push, image publication, public
deployment, paid service or future monitoring-phase implementation.

## Historical checkpoint — Phase 13.6 (CONDITIONAL PASS remains in force)

**Date:** 2026-12-09 (Asia/Saigon).<br>
**Phase:** 13.6 — database backup, restore and disaster recovery only.<br>
**Verdict:** **CONDITIONAL PASS: local recovery implemented; final targeted evidence
and measurements below. Encrypted offline-copy/replacement-host acceptance remains
an operational prerequisite. No public production guarantee. Cost: 0 VND.**

### Implementation and changed files

- `deployment/backup.py`: production-container guard, restricted NOLOGIN dump role,
  peer-authenticated custom-format consistent `pg_dump`, protected storage,
  exclusive partial output, SHA-256/size/version/migration manifest, validation,
  configurable completed-generation retention and new-database-only `pg_restore`.
- `deployment/backup-scheduled.py`: one-shot OS-scheduler entry point, exclusive
  overlap lock, verification before retention, nonzero failure status.
- `deployment/verify-backup.py`: synthetic HTTPS business workflow, isolated
  restoration, fault injection, authentication/idempotency and preservation checks.
- `docs/operations/BACKUP_AND_RECOVERY_GUIDE.md`, `docs/operations/DISASTER_RECOVERY_RUNBOOK.md`,
  `docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md`, `docs/security/PRODUCTION_SECURITY_DESIGN.md`, this report.

Existing Phase13.0–13.5 work remains inherited, including production Compose,
accepted images, secure secret provisioning and init-roles. No application code,
migration, image rebuild, unrelated regression, dependency installation or
development configuration change was required. Required PostgreSQL roles come from
fresh production initialization; global role password hashes are never exported.
Backup queries SET ROLE to a SELECT-only NOLOGIN identity through local peer
authentication. Docker operator access remains privileged; this is not a remote
least-privilege agent independent of Docker administration.

Restore rejects owner/development containers, original/unsafe database names,
existing destinations, unsafe paths, missing/incomplete/corrupt archives and
incompatible PostgreSQL/migration inventories. Import is single-transaction and
exit-on-error; failed new databases remain empty/quarantined. Runtime/migrator
CONNECT stays closed until validation and explicit cutover. Restored ownership,
grants, sequence state, constraints, indexes and Flyway history are retained, with
runtime Flyway writes explicitly denied. Every active restored refresh family is
revoked and user security versions assigned a fresh random recovery epoch before
reopening. This avoids predictable reuse of a post-snapshot version; the backend's
existing active-family check also independently rejects revoked families. Incident operators
must separately reconcile post-snapshot account/RBAC changes and provision fresh
signing keys/issuer before production cutover; lost incident facts cannot come
from old backups. The controlled local drill deliberately retains its synthetic
signing key to directly test restored session invalidation.

### Verification and measurements

Final sanitized evidence is `backend/logs/phase136/recovery-result.json`, with
read-only `owner-before.txt` / `owner-after.txt`. Preliminary comparison attempts
are retained as `recovery-attempt1.json` and `recovery-attempt2.json`; the first
successful narrower drill is `recovery-attempt3.json`; the extended successful
pre-chain drill is `recovery-attempt4.json`; `recovery-attempt5.json` records the
last successful pre-epoch run. PostgreSQL reparses equivalent
CHECK expressions during restore (array casts and nested ANDs), so the verifier
reparses both definitions through temporary views and compares canonical SQL plus
validation/deferral flags. No constraint was removed or weakened to pass a check.

**Final targeted result: 47/47 checks PASS**, with zero snapshot mismatches.
Python compilation/syntax and Git whitespace checks passed. The recovery-chain
check also backed up the recovered database by its explicit `--database` name and
restored that next generation, retaining its two purchase orders and exact balances.
The post-snapshot token-version/revocation case returned 401 after recovery.

| Final local measurement | Result |
| --- | ---: |
| Backup duration | 0.372 s |
| Custom archive size | 398,488 bytes |
| Restore duration | 2.521 s |
| Observed restore-start to authenticated recovery | 52.104 s |

The synthetic dataset uses real HTTPS application requests: a purchase for 20 units
at 10 VND, completed receipt of 20, sales order for eight at 15 VND, fulfilled issue
of five and an active reservation of three. Independently expected inventory is
**15 physical, 3 reserved, 12 available; average cost 10 VND; value 150 VND**.
Posting movements/evidence, reservation operation history and audit rows are checked
along with purchase/sales fulfillment. All non-auth business table fingerprints,
sequence state, constraints, indexes and complete Flyway history are compared.
Authentication rows are compared excluding only deliberate recovery invalidations.

Fresh trusted HTTPS login, runtime business reads/new draft writes, restored
sequences and exact receipt/issue replay are exercised after recovery. Replays must
return original results with unchanged economic fingerprints/balances. A family
revoked after the snapshot and the old access JWT must both fail after restoration.
Negative cases cover owner/original/existing targets, missing/truncated/corrupt and
incompatible inputs, malformed archive content with a matching digest, quarantine
after failed import, scheduling overlap, and minimum valid-generation retention.
A concurrent two-table transaction probe must restore both old or both new values.

Measurements are local single-run wall-clock observations on the existing Docker
Desktop Linux/amd64 engine with the accepted PostgreSQL16/backend/frontend/migrator
images and production Compose resource limits. Backup includes dump, transfer and
hashing; restore includes checks, database creation, atomic import and session
invalidation. Recovery-to-authenticated includes restored-data validation, backend
recreation/health and fresh HTTPS login. It excludes diagnosis, human response,
replacement host and offline-copy/key recovery. See final evidence for exact values.

Planning targets are nightly backups / **24-hour RPO** and **60-minute RTO** for a
small local deployment with a working schedule, recent validated backup and available
host/keys. Schedule lateness or failed jobs invalidate the RPO; larger datasets and
host-loss incidents require separate measurement. These are targets, not verified
production guarantees. No host schedule was enabled automatically.

### Preservation, security and remaining blockers

Owner checks are read-only repeatable-read fingerprints using the established
AUTH-event audit exclusion and Phase13.5/13.4 reconciled anchor. No owner credential
export, database restore/reset/truncate or volume operation was used. Protected
owner/development file hashes, four accepted images, 309 backend source entries,
111 release inventory entries and Windows trust stores are verified separately.
Only exact uniquely named verification-project resources and newly generated
synthetic archives/secrets are removed; accepted evidence is retained.

Host ACL protection and retention are implemented. Archives remain locally
unencrypted; full-disk encryption and an independently encrypted offline copy with
separate key custody/decryption rehearsal are required before claiming host-loss
recovery readiness. Those controls were not asserted or enabled on the owner's
machine. SHA-256 is integrity checking, not authentication against replacement of
both archive and manifest. PostgreSQL16 and unchanged migration inventory only;
other major versions, extensions and changed application schemas require rehearsal.
No WAL/PITR, remote backup service, external upload or paid infrastructure introduced.

Historical private-history secret-scan findings remain **unresolved/unverified**;
the original unavailable blocked commit/report remains a publication blocker. Prior
bounded clean scan and exact upstream GnuTLS fixture classification are inherited,
not a new exhaustive scan or waiver. Accepted Phase13.0–13.5 evidence is reused;
no unrelated backend/frontend/Edge regression suite was rerun.

**Stopped before Phase 13.7.** No commit, tag, push, public deployment or purchase.

## Historical accepted checkpoint — Phase 13.5

**Date:** 2026-12-09 (Asia/Saigon).<br>
**Phase:** 13.5 — environment and secrets management.<br>
**Verdict:** **PASS for isolated local file-secret lifecycle acceptance. Historical
private-history findings remain unverified; public deployment is not accepted.
Stopped before Phase 13.6. Infrastructure expenditure: 0 VND.**

### Implemented behavior

Production configuration now has an explicit allowlist and path-only secret
contract, separate from development `.env`, application/frontend configuration,
test fixtures and owner keys. Preflight rejects unknown/undeclared overrides,
private-value keys, missing/empty/symlink/duplicate files, repeated/default/weak
password inputs, broadly readable ACLs, invalid/mismatched RSA pairs and changed
backend/frontend/migrator image identities. Existing TLS checks remain in force.
Production secrets must be external to Git; only uniquely owned ignored Phase135
fixtures are allowed inside the repository for disposable verification.

The accepted backend image is unchanged. A production-only read-only launcher
imports the runtime password as a Spring config-tree property, keeping private
values out of Java environment and arguments, and independently rejects invalid
password inputs. A separate explicit bootstrap overlay mounts only the initial
account password and requires an operator-selected username. Ordinary backend
recreation disables bootstrap and removes that mount without resetting accounts.
PostgreSQL role initialization suppresses interpolated statement/error logging;
the pinned official entrypoint already clears POSTGRES variables before final exec.

The standard-library provisioner creates fresh protected versioned secret files,
three independent CSPRNG database passwords, 3072-bit signing keys, localhost CA
and leaf keys, optional initial-account credentials and an offline backup key.
It refuses existing destination/configuration files and never installs trust.
Rotation replaces file generations, changes SCRAM verifiers through stdin,
disconnects database sessions and recreates clients on the same disposable volume;
signing rotation revokes active refresh families; TLS replacement restarts ingress.
An advisory metadata-only journal and retained generations support interrupted
operation recovery. A targeted failure-injection check verifies that candidates
and completed-role metadata survive interruption without activating partial config.
Database rotation is sequential, not an atomic deployment; recovery must inspect
actual role credentials. Host/Docker administrator compromise remains privileged.

No application source, schema, image, dependency, accepted UI or business behavior
was changed. Backup encryption execution, backup/restore, external provisioning,
public TLS and paid secret managers were not implemented. Backup key provisioning
does not imply a verified recovery system; Phase13.6 remains outstanding.

### Phase 13.5 changed files

- `.gitignore`, `backend/.dockerignore`, `frontend/.dockerignore`: private-file
  exclusions, independently verified below allowed build-context source folders.
- `docker-compose.production.yml`, `deployment/.env.example`, `deployment/bootstrap.yml`.
- `deployment/preflight.py`, `secret_policy.py`, `secretctl.py`, `stack.py`, `tls_config.py`.
- `deployment/secrets/backend-start.sh`, `pg-client.sh`, `deployment/postgres/init-roles.sh`.
- `deployment/scan-secrets.py`, `verify-secrets.py`, `verify-secret-guards.py`,
  `verify-secret-contexts.py`, `verify-secret-preservation.py`.
- `docs/security/PRODUCTION_SECURITY_DESIGN.md`, `docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md`, this report.

Existing uncommitted Phase13.0–13.4 artifacts were retained. In particular, the
pre-existing backend Dockerfile changes are inherited Phase13.1 work, not a new
Phase13.5 application rebuild/change.

### Executed verification and measurements

Final evidence: ignored `backend/logs/phase135/lifecycle-result.json`,
`guard-result.json`, `context-result.json`, `secret-scan.json`,
`preservation-result.json`, `owner-before.txt` and `owner-after.txt`.

**32 lifecycle checks, 15 negative/interruption guard checks and two exact context
allowlist checks passed.** Context checks excluded 12 synthetic canaries per
component (24 total), including secret/credentials/pgpass/keystore/manifest and
private environment files. They built tiny disposable COPY-only probe images;
neither accepted application image was rebuilt. Python compilation checks passed.

| Disposable operation | Measured wall time |
| --- | ---: |
| Initial five-service stack to healthy | 67.85 s |
| All three database credential rotation and stack recreation | 77.71 s |
| Signing-key rotation, refresh revocation and backend recreation | 59.76 s |
| TLS leaf/private-key replacement and ingress recreation | 18.82 s |

These operation durations include validation/helper containers and health polling,
not application-only startup benchmarks. Prior valid image-size/resource/Edge
acceptance evidence is reused; no unrelated regressions, application builds,
image-layer rescans or Windows CA installation were repeated.

- File-only bootstrap successfully authenticated over HTTPS using explicit
  CA-file verification with hostname/chain checks enabled. Secure/HttpOnly/Strict
  cookies, authenticated API access and CSRF rejection remained valid.
- Ordinary recreation removed bootstrap input and kept the account. PostgreSQL
  admin, migration and runtime passwords all worked initially; all three old
  passwords failed after rotation and all replacements succeeded through TCP.
- Account state persisted across database container recreation. Old signing-token
  access and old refresh-family recovery returned 401 after key/session rotation;
  new login and signed API access succeeded. The replacement TLS leaf was trusted
  by the same explicitly supplied CA and SPA/API access remained available.
- Exact generated secret canaries were absent from captured Docker inspection,
  configuration/arguments, aggregate logs and steady PID1 environment/arguments,
  before and after rotation. Outputs were captured privately, never printed.
  Frontend had no secret mounts; every runtime secret mount inspected was read-only;
  backend and database had no published ports. Earlier network/RBAC/layer/Edge
  checks remain valid against unchanged images and unchanged app artifacts.
- Windows CurrentUser Root/My thumbprint sets were identical before/after; no
  trust installation/removal or certificate-validation bypass occurred this phase.
- Initial verifier diagnostics caught a nullable Docker IPAM inventory entry and
  an incorrect reader identity for PostgreSQL `/proc/1/environ`. Those harness
  issues were corrected (empty IPAM handled; inspect as actual postgres UID),
  fixtures cleaned and the complete lifecycle rerun passed. No owner state changed.

### Sanitized security finding ledger

The final bounded scan covers **23 reachable commits and 1,028 reachable text
blobs**, plus current unignored publication text files (exact final count in
`secret-scan.json`), up to 5 MiB each. It found **zero candidates under its defined
PEM/JWT/selected-provider/dotenv rules**. It does not certify all possible formats,
large/binary/unreachable objects, remote clones, ignored owner files or unavailable
history. The initial two blank-template dotenv false positives were corrected
and the diagnostic report retained; no credential value was disclosed.

The accepted backend's seven exact GnuTLS public known-answer fixtures remain
verified public self-test material from Phase13.1, not genuine deployment secrets.
There is **no newly confirmed genuine exposure** in the reviewed scope. Original
private-history findings remain **unverified and unresolved**: original blocked
commit `119c685e4df7080385c41e44f9b5681e31da2d7e` is unavailable locally and the
original scanner rule/path report was not found. The unchanged ancestry-only
pre-push hook is not a secret scan. Obtain sanitized original evidence before
waiving findings/publication; revoke any subsequently confirmed exposed credential
at its issuer. No Git history rewrite was attempted or authorized.

The security design documents containment, database/signing/account/TLS/CA and
backup-key recovery, deployment access revocation, roll-forward after compromise,
and controlled non-compromise rollback. Local Compose mounts do not encrypt host
storage; privileged Docker/host access and transient initialization memory remain
explicit boundaries. Arbitrary secrets pasted into permitted source still require
review/scanning; filename exclusions alone cannot prevent that.

### Preservation and remaining blockers

Read-only repeatable-read fingerprints matched **47/47** before/after and the
Phase13.4 reconciled owner anchor, retaining its documented AUTH-event audit
exclusion. The authorized 111 master-data additions, confirmed purchase/completed
receipt and related owner business/audit rows remain intact; no restore/delete/
overwrite was used. All 13 protected files outside the two deliberately tightened
context filters matched their prior hashes, including owner environment/private
keys, development Compose, launch scripts and pre-push hook. All four accepted
image identities, all309 backend source entries and all111 release inventory
entries (including29 dist files) matched. HEAD remains accepted `1f2aade`.

Only uniquely labelled `stockflow-phase135-*` containers/networks/volume and their
generated private fixtures were removed. No global pruning, existing volume
mutation, owner credential rotation, commit/tag/push or public deployment occurred.
Remaining blockers: original historical scan evidence, future public issuance/
revocation/hosting acceptance, offline recovery-copy operationalization and
Phase13.6 backup/restore acceptance. Infrastructure cost remains **0 VND**.

## Historical accepted checkpoint — Phase 13.4

**Date:** 2026-12-09 (Asia/Saigon).<br>
**Phase:** 13.4 — reverse proxy, trusted local HTTPS and browser authentication.<br>
**Verdict:** **PASS for isolated local HTTPS acceptance. No public TLS/production
launch acceptance. Stopped before Phase 13.5.**

### Result and scope

The existing production Compose stack now supports a validated configurable DNS
hostname, external certificate/key mounts, canonical HTTP→HTTPS 308 redirection,
TLS 1.2/1.3, fixed trusted ingress identity, request/time/connection limits and rate
foundations. Unknown Host/SNI is rejected. Existing CSP is emitted exactly once;
nosniff, Referrer-Policy, X-Frame-Options and one-day local HSTS are applied without
preload/includeSubDomains. Upstream security-header duplicates are hidden rather
than changing the accepted policy. API statuses/no-store and static caching survive.

HTTPS `/api/` routes directly to the backend; frontend serves the unchanged assets
on the internal web network only. Edge joins web/application but never database.
Proxy/backend application addresses are explicit and the backend trusts exactly
the assigned ingress IP, never a broad private range or loopback. Canonical Spring
Boot 4.0 command-line properties make that binding explicit. Ingress overwrites
forwarding metadata, preserves browser Origin/Fetch Metadata/CSRF/cookies, and
only removes the configured exact same-origin Origin on business bearer routes.
Dynamic Docker DNS resolves upstream replacements without a frontend image change.

No application/migration/dependency/image rebuild or registry pull was performed.
Production administrator bootstrap stays disabled. A private verification-only
overlay used the accepted bootstrap switch/config-tree input to create a fresh
synthetic administrator in disposable PostgreSQL and enabled body/token-free
access-log instrumentation. This is not a Phase 13.5 provisioning implementation.

### Changed files

- `docker-compose.production.yml`, `deployment/.env.example`, `preflight.py`, `stack.py`.
- `deployment/tls_config.py`, `deployment/verify-https.py`.
- `deployment/nginx/edge.https.conf.template`, `proxy-headers.inc.template`,
  `security-headers.inc`, `frontend.static.conf`.
- `frontend/playwright.https.config.ts`, `frontend/https-tests/authentication.spec.ts`.
- [Deployment guide](../../docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md), this report and architecture/security/readiness addenda.

### Executed verification

**34 named infrastructure/TLS checks, two real-backend Edge journeys and three
targeted operational guard checks passed.** Final Edge results: two expected,
zero failed/skipped/flaky, 11.146 seconds total. No API mocks, Vite test server,
certificate-ignore argument or `ignoreHTTPSErrors` exception was used. Node's
additional CA input trusts only the generated test CA; verification stays enabled.

- A new 3072-bit local CA/server pair with localhost SAN and a three-day server
  certificate was generated under restricted temporary ACLs. The untrusted chain
  failed before installation. Its public CA was installed only in Windows
  CurrentUser Root; system-default Python and Edge then verified chain/hostname.
  Certificate-required contexts and the actual Edge TLS protocol were asserted.
- Real browser login, authenticated products/users/dashboard navigation, direct
  SPA refresh, cookie-backed page reload, refresh rotation and concurrent two-tab
  recovery passed. Both browser cookies are Secure/HttpOnly/SameSite=Strict and
  scoped to `/api/v1/auth/browser`; login Set-Cookie has no Domain attribute.
  Cookies are invisible to document.cookie and no JWT is persisted in web storage.
  Rotation comparisons use in-memory hashes; no cookie/token/password is reported.
- Missing/wrong CSRF and cross-origin proofs were rejected with 403. Anonymous
  and malformed-bearer reads returned 401. Logout removed refresh cookies,
  propagated to the second tab and revoked the original access token; reload
  remained signed out. Positive authenticated product reads returned 200.
- HTTP redirects use the configured authority, not attacker Host metadata.
  Unknown Host, management paths, excess body size and bad TLS inputs are denied.
  Missing key, invalid PEM, mismatched key and certificate hostname mismatch
  all fail preflight without changing the running stack. Actual non-root Nginx
  parsing validates TLS config before startup. Chain, expiry and key access are
  checked without exposing private material.
- Injected external forwarding headers did not change the backend-observed client
  IP. A real backend 200 health response recognizes forwarded HTTPS from the
  trusted ingress, while the same headers from backend loopback remain untrusted.
  All backend/database/frontend/migrator host ports are absent; only loopback HTTP
  and HTTPS entry ports are bound, and TLS key mounts are read-only.
- Expired/lost runtime inputs cannot prevent safe status/stop/down operations:
  project/topology/model guards remain, but those operations do not require live
  private files. Missing secrets still block startup; routine volume deletion is
  still rejected. These three paths were checked after generated-secret removal.

### Measurements

Local Windows/Edge with Docker Linux/amd64, Engine 29.9.3/Compose 5.7.1, 16 reported
CPUs and 33,351,344,128 bytes engine RAM. Existing Phase 13.3 caps apply: backend
768 MiB/1 CPU, PostgreSQL 256 MiB/0.5 CPU, frontend/proxy 64 MiB/0.25 CPU each.
Migration exits before traffic. Dataset is the disposable seeded V42 schema plus
one synthetic bootstrap administrator; no owner records were copied or benchmarked.

| Measurement | Final result |
| --- | --- |
| Clean Compose startup to healthy stack | 67.047 s |
| Aggregate idle working set, three short-window samples | 390.28 / 390.07 / 390.60 MiB |
| Aggregate Docker CPU, 100% = one CPU | 0.34% / 3.75% / 6.36% |
| Fresh-connection Python HTTPS `/healthz` median / max | 2050.202 / 2077.816 ms |
| Fresh-connection Python HTTPS `/login` median / max | 2050.583 / 2070.585 ms |
| Fresh-connection Python HTTPS `/api/v1/auth/me` 401 median / max | 2058.013 / 2084.131 ms |
| Authenticated products HTTPS, Playwright request context median / max | 89.316 / 108.516 ms |

Five sequential samples per route. The approximately two-second Python results
include Windows localhost resolution, connection establishment and certificate
validation; that client-side setup cost was not isolated. They are retained as
measured, not presented as backend/proxy processing latency. The authenticated
request-context samples use a warm session and may reuse connections. These
different methods are not comparable render/service benchmarks. No latency
improvement, throughput, production capacity or SLA is claimed; short-window CPU
can include startup/health/GC work. Future connection/load profiling remains needed.

### Preservation, security and remaining gates

The reconciled 111 master-data additions, confirmed purchase order/completed
receipt and associated owner data remain intact. All **47 current business
fingerprints** match before/after, with the established AUTH_% exclusion unchanged.
All 15 protected input hashes, four accepted image IDs, 309 backend inventory and
111 release inventory entries match. Existing development Compose, environments,
RSA keys, launchers, assets, data volume and services were never replaced/restarted.

Each attempt removed only its generated CA thumbprint and project-owned resources.
Final CurrentUser Root/My stores match their before snapshots; no LocalMachine
store or existing development CA was modified. All temporary containers, four
networks, data volume and 15 generated secret/crypto files were removed. Accepted
images and artifacts remain unchanged; generated configuration/evidence contains
no private values. Private records are under ignored `backend/logs/phase134/`.

Unsuccessful summaries remain separate: proxy-UID key readability, deterministic
address allocation and the header-probe harness were corrected before acceptance.
BusyBox wget omits full headers on 401, so the trust-boundary probe now uses the
real permitted 200 health response with unchanged strict assertions. Canonical
Spring property names also remove environment-binding ambiguity. Only the final
complete verification is PASS evidence; earlier attempts are not disguised as
successful browser/TLS results. No application control was weakened to pass.

Original historical secret-scan findings remain open for correlation because the
source scanner report is unavailable. Accepted image classifications are inherited;
this phase adds no current CVE or exhaustive history-scan clearance. Native proxy
trust, limits and HSTS are verified local controls, not public abuse-resistance
certification. No provider, DNS, ACME account, public certificate issuance or
external deployment was created. **Infrastructure expenditure: 0 VND.**

**Remaining blockers:** Phase 13.5 environment/secrets lifecycle, retained-demo
administrator provisioning, backup/restore/rollback drills, current scans, CI,
monitoring, realistic load and final acceptance. Windows CurrentUser/Edge local
trust is verified; other client/platform trust installation and public TLS are
unverified. Fresh Python connection overhead needs attribution before making
latency claims. Retained deployments require protected keys and planned renewal.

**Owner actions required:** None for this phase. **Stop before Phase 13.5.**
No commit, tag, push, public deployment, purchase or Phase 13.5 execution.

## Historical checkpoint — Phase 13.3

**Date:** 2026-12-09 (Asia/Saigon).<br>
**Phase:** 13.3 — production Docker Compose only.<br>
**Verdict:** **PASS for Phase 13.3. Trusted TLS/full browser authentication and
production launch remain unaccepted. Stopped before Phase 13.4.**

### Current owner-data baseline

The Phase 13.2 fingerprints predate the owner's expressly authorized demo work.
They were compared as historical evidence, not used as a restore/reset target.
Read-only reconciliation found exactly **111 new master-data rows** across nine
tables: categories +8, customers +10, locations +15, barcodes +30, products +30,
suppliers +5, conversions +5, units +5 and warehouses +3. Purchasing/receipt work
adds 18 related rows across 11 formerly empty business tables and nine non-AUTH
audit events, for 138 net rows across the established 47-table fingerprint scope.

All 26 unaffected table fingerprints still match. For the 10 previously populated
changed tables (the nine master tables plus audit), the original row subsets match
their historical aggregate hashes exactly. Thus the original data is preserved,
and observed additions match the owner's authorized scope. The new purchase order
is CONFIRMED; the receipt is COMPLETED. Aggregate checks confirm receipt/order and
line references, two movement/evidence links and valuation/balance quantity
agreement. No owner identifiers, contact data, quantities, prices or tokens were
published. No unrelated mutation was identified by this reconciliation.

The current 47 fingerprints were captured as `owner-before.txt` and matched
exactly after all phase work in `owner-after.txt`, with the established AUTH_%
audit exclusion unchanged. **This post-demo snapshot is the preservation anchor
for subsequent phases.** Historical acceptance files were not edited or replaced.
No owner row, volume, credential or development service was restored, deleted,
overwritten, restarted or migrated.

### Implementation and changed files

Dedicated `docker-compose.production.yml` integrates PostgreSQL, a true one-shot
migrator, backend, frontend and loopback HTTP edge. Four project-scoped networks
separate edge/web/application/database traffic; web/application/database are
internal. Backend/database/frontend publish no host ports. Only the proxy binds
127.0.0.1. No development Compose merge, fixed container name or external volume.

The application images were reused without rebuilding. The proxy reuses the
accepted frontend Nginx image with a read-only scaffold config, avoiding another
registry dependency. Only a small infrastructure migration helper was compiled:
it extracts the exact accepted backend JAR's libraries/migrations into tmpfs,
runs Flyway without Spring/HTTP/bootstrap, grants runtime access and exits.
PostgreSQL has separate admin, NOLOGIN owner, NOINHERIT migration and limited
runtime identities. Backend Flyway is disabled; JPA validation remains enabled.
Migration exit 0 and component health gate ordered startup. Runtime cannot DDL,
assume ownership or write Flyway history. Credentials/keys are file-mounted read-only.

Changed/added in this phase:

- `docker-compose.production.yml`.
- `deployment/.env.example`, `.gitattributes`, `preflight.py`, `stack.py`, `verify-compose.py`.
- `deployment/postgres/init-roles.sh`, `deployment/nginx/edge.phase133.conf`.
- `deployment/migration/Dockerfile`, `.dockerignore`, `Migrate.java`.
- [Deployment guide](../../docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md), this report and architecture/readiness addenda.

The guarded wrapper validates distinct external secret files, project isolation,
accepted application image IDs, planned HTTPS origin and resource limits. It
refuses routine volume/image deletion or project/context overrides. All runtime
services use locally available images with `pull_policy: never`. No application
source, migration, dependency, existing image, development config or secret changed.

### Measured results and verification

**59 named infrastructure checks passed** in the complete final run. No unrelated
Maven, frontend or browser suite was rerun. Reused Phase 13.1/13.2 image/content/auth
evidence and unchanged accepted inventories: 309 backend entries and 111 release
entries match SHA-256. Local test platform remains Linux/amd64 Docker Engine
29.9.3, Compose v5.7.1, 16 reported CPUs and 33,351,344,128 bytes engine RAM.
Dataset is a fresh disposable V42 schema with seed roles/permissions, an
administrator-only verification marker and synthetic rejected login probes;
the owner's demo database was never copied or used for performance testing.

| Measurement | Final result |
| --- | --- |
| Clean Compose up to all healthy/completed dependencies | 66.362 s |
| Aggregate idle working set, three samples after 10 quiet seconds | 384.24 / 384.15 / 384.59 MiB |
| Aggregate Docker CPU samples (100% = one CPU) | 0.23% / 0.22% / 0.17% |
| JVM/process termination automatic restart to fresh health success | 41.775 s |
| PostgreSQL outage to recovered backend health after start | 5.524 s |
| Full ordered container recreation | 67.081 s |
| Graceful stack stop | 3.755 s |
| Down/up with retained volume | 64.507 s |
| Database logical size | 12,164,119 bytes |
| PostgreSQL volume allocated footprint | 51,680 KiB (50.47 MiB) |
| Container writable layers, all five services | 60 KiB combined |
| Deduplicated saved image-layer payload / unique layers | 329,569,445 bytes / 37 |
| Complete portable image archive | 335,813,632 bytes (320.26 MiB) |

Image archive measurements include backend/frontend/migrator/PostgreSQL; proxy
shares the frontend image. They measure portable saved payload, not physical
Docker VM allocation, unpacked storage or existing build caches. Summed logical
image sizes are 1,692,795,835 bytes and deliberately **not** presented as unique
disk usage because they double-count shared layers. Temporary archive was removed.

Five sequential loopback samples per route, including both Nginx hops for API
requests, produced:

| Request | Status / scope | Median / maximum |
| --- | --- | --- |
| `/healthz` | 200, edge liveness | 2.930 / 24.864 ms |
| `/api/v1/auth/me` | 401, real unauthenticated API rejection | 9.096 / 9.653 ms |
| `/api/v1/auth/login` | 401, nonexistent synthetic user, database/password-check path | 503.847 / 859.248 ms |

These are small local smoke measurements with no real credentials or successful
HTTP login; not authenticated business-workload latency, throughput, P95 or SLA.
No heap/DB load stress or migration peak-memory measurement is claimed.

Verified clean initialization through V42, 48 application tables plus Flyway
history (49 public tables), role ownership/grants, read-only mounts, effective
limits/restart policies, DNS positive and negative controls, internal networks,
loopback-only entry, static/API routing and HTTP browser-CSRF rejection. An
administrator-only UUID marker and cluster system identifier survive full
container recreation; the marker also survives normal down/up. Flyway history
hash is identical after rerunning the migration job. JVM termination restarts
automatically; a database outage fails the real health probe and recovers.
Backend shutdown completes gracefully without OOM/forced kill during the final
stop. Routine down retains the project volume. Negative preflight rejects HTTP
browser origins, absent RSA files and the development project name; normal stack
commands reject destructive cleanup. Every final assertion and cleanup check passed.

### Security, preservation and limitations

No HTTPS requirement, Secure cookie, CSRF or certificate check was bypassed.
The edge remains HTTP-only loopback scaffolding. Real HTTP-origin browser auth
is rejected; trusted TLS and positive full-browser authentication are Phase 13.4
gates. Bootstrap remains disabled and no new demo administrator was provisioned.
Standard forwarding metadata is cleared, but complete ingress/TLS/rate/trust
policy is not implemented here. Original historical secret-scan findings remain
open for correlation because their source report is unavailable; no new current
CVE/history-scan clearance is claimed. Existing accepted image findings, including
the previously classified public GnuTLS test fixtures, retain their prior scope.

Private phase evidence preserves unsuccessful attempts: registry TLS timeout
(resolved by cached image reuse, never TLS bypass), tmpfs YAML quoting, a helper
directory permission issue, an HTTP test-helper naming collision and the distinction
between Docker operator-kill suppression and an unexpected JVM termination.
Only helper/config/harness fixes were needed; the final full run is the PASS
evidence. Migration failure demonstrably blocked dependent application startup.
No failing attempt is counted as a successful recovery or acceptance result.

All 47 current owner fingerprints, 15 protected input-file hashes and three
accepted image IDs (backend/frontend/PostgreSQL) match their before snapshots.
The backend and frontend retain their accepted Phase 13.1/13.2 IDs. The new local
migrator image is `sha256:d6dcbf2cf2fadf27c76b66d92ead33bfb40976f17a32b72306574c996ebfb106`.
Its backend JAR/libraries are inherited, not rebuilt. Verification touched only
uniquely named disposable project resources. Finally removed all test containers,
four networks and its data volume after validating ownership labels. Five newly
generated verification secret files and their restricted temporary directory were
removed separately using checked exact paths; owner secrets remain unchanged.

Ignored `backend/logs/phase133/` contains sanitized reconciliation, before/after
fingerprints, infrastructure/input hashes, build/startup logs, final verification,
disk/latency/resource measurements, failed-run summaries and cleanup evidence.
Source application tests/accepted artifacts were preserved and reused, not rerun
or overwritten. Helper image/build cache remain local for review.

**Resource feasibility:** Steady caps total 1,152 MiB and two CPUs; a concurrent
migration adds 512 MiB/one CPU. Observed idle use is about 385 MiB, without Docker/
OS overhead. Existing hardware is sufficient for this local smoke deployment.
A hypothetical 2 GiB/two-CPU host is a reasonable pilot planning envelope, not a
verified minimum or capacity promise; smaller hosts require measured retuning,
and real data, reports, concurrency, upgrades, storage growth and backups need
load/recovery measurements. Reserve disk beyond the portable archive/initial
volume for unpacked images, logs, data and backups. No cloud provider/free tier was
selected, recommended or provisioned; eligibility/billing/quotas remain a future
official-verification gate. **Infrastructure expenditure: 0 VND.**

**Remaining blockers:** Phase 13.4 trusted TLS and positive browser authentication;
fresh demo account provisioning, current security scans, backup/restore and
schema-incompatible rollback rehearsal, CI, monitoring and realistic load/final
deployment acceptance. Unhealthy status alone does not restart a container;
operator stop/kill suppression is intentional. Use ordered Compose recreation
to refresh static Nginx DNS; do not externally replace upstream containers and
assume proxies automatically discover new addresses. Role/password rotation on
an existing volume is an explicit operation, never a reason to delete that volume.

**Owner actions required:** None for Phase 13.3 acceptance. Continue only on a new
instruction. **No Phase 13.4 implementation, commit, tag, push or public deployment.**

## Historical checkpoint — Phase 13.2

**Date:** 2026-12-09 (Asia/Saigon).<br>
**Phase:** 13.2 — frontend production containerization only.<br>
**Verdict:** **PASS for Phase 13.2. Full production deployment remains unaccepted.**

**Implementation:** Dedicated `frontend/Dockerfile.production` uses digest-pinned
Node 24.23.0, `npm ci` with the unchanged lockfile and a locked npm download cache.
Only production dist is copied to digest-pinned Nginx unprivileged Alpine. Runtime
uses UID/GID 101, port 8080, root-owned read-only configuration/assets, one worker,
temporary paths under `/tmp`, a static health probe and SIGQUIT. No application
source, dependency, lockfile, existing development Dockerfile/Nginx/Vite config or
Compose mapping changed. A separate production file avoids breaking development's
existing port-80 mapping.

**Changed files in this phase:**

- `frontend/.dockerignore`, `frontend/Dockerfile.production`, `frontend/docker/nginx.production.conf`.
- `frontend/scripts/verify-frontend-container.py`, `verify-frontend-image.py` and `container-api-fixture.mjs`.
- `frontend/playwright.container.config.ts`, `frontend/container-tests/production.spec.ts`.
- [Deployment guide](../../docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md), this report and the readiness-audit addendum.

**Measured results:** Same local Linux/amd64 Docker Engine 29.9.3 environment as
Phase 13.1: 16 reported CPUs, 33,351,344,128 bytes engine RAM. Verification applied
one CPU, 128 MiB memory, 64 PIDs, read-only root, 32 MiB `/tmp`, no added
capabilities and no-new-privileges. The API fixture was unpublished; frontend used
an automatically selected loopback-only host port on a dedicated disposable bridge.

| Measure | Result |
| --- | --- |
| First build, including base acquisition/npm install | 31.987 s |
| Independent build-stage rebuild, npm cache retained | 21.344 s |
| Fully cached build | 1.146 s |
| Docker-reported image size | 91,804,626 bytes (87.55 MiB) |
| Start of pre-created container to first HTTP 200 | 0.396 s |
| Idle working set, three samples after 10 seconds without test traffic | 3.398 / 3.398 / 3.648 MiB |
| Corresponding sampled CPU | 0.00% / 0.00% / 3.30%; health/background work can occur |
| Entry JavaScript identity response | 365,537 bytes |
| Same response with Nginx gzip level 5 | 114,823 bytes, valid gzip and Vary: Accept-Encoding |
| Static output | All 29 file SHA-256 values match accepted v0.12.0 dist |

Single local measurements establish no capacity/SLA claim. Gzip bytes differ
from Task 12's Node gzip measurement because compressor settings differ. Clean
rebuild used `--no-cache-filter build`, repeating `npm ci` and compilation. Runtime
manifest and configuration digests match across configuration-finalized build,
independent rebuild and cached replay. OCI index IDs differ because attestations
change; that does not imply different runtime contents.

- Runtime manifest: `sha256:585644b709b36a70a59776086aafe5b4ea604b47a6452bc79f786ba4e16ebcc2`.
- Configuration digest: `sha256:54455337d433746b26c7a64ecbd01b27fcad105e0a39cd4bf3a5b16b9555680a`.
- Runtime-verified local index: `sha256:462e9fd087ec4627598d5f87c3b6d35fdc24e6ee0400383fd5459277ba23d174`.
- Cached local index at completion: `sha256:e7ba88ff3502315b6c7cf196e66eb94dc6eb246a9e2b7101d61c3396c93a7667`.

**Verification results:** **34 runtime/content checks, 10 targeted unit tests and
four production Edge cases passed**, with zero skipped, flaky or failed cases in
the final browser run. Unit scope: accepted session and in-flight API coordination.
Browser scope: actual Nginx/protocol-fixture login, reload/refresh, Secure/HttpOnly/
Strict path-scoped cookies, no persisted bearer, logout, inherited cross-tab
session coordination and workspace authorization behavior. A separate route case
checks all 23 modules at desktop/mobile sizes, both direct navigation and refresh,
under the actual unmodified CSP, with synthetic intercepted business responses.
Warehouse scope is deliberately reselected after reload, preserving accepted UI
behavior. There were no CSP violations or root-overflow findings in this sample.

HTTP checks verify immutable one-year hashed asset caching, revalidated HTML,
ETag 304, gzip byte equivalence/Vary, security headers on assets and errors,
404 rather than SPA/immutable caching for missing assets, no API error fallback,
management/dotfile denial, proof/URI forwarding, browser Origin preservation,
exact planned-origin removal only on business routes, removal of tested standard
forwarding headers and no automatic proxy retry of a failed POST.

**Security findings:** Allowlisted context excludes **24 synthetic forbidden paths**,
including private env/config, public-directory secrets/dumps, keys, logs, task
briefs, node_modules, generated dist, tests and verification scripts. All **13 final
runtime layers** were inspected: no unexpected PEM private-key blocks, prohibited
build/static files or Node runtime were found. The Nginx base has no need for the
Phase 13.1 public GnuTLS fixture allowance; backend image/evidence stay unchanged.
No credential, private environment or source map enters the final static output.
Known inherited historical scanner findings remain open for correlation; their
original scanner report is unavailable. No new CVE scan or exhaustive historical
secret-scan clearance is claimed.

Verification initially encountered Docker internal-only host-publishing behavior;
only the exact disposable resources/process were removed, and the harness now
uses a dedicated bridge with frontend loopback binding. The first browser route
attempt assumed warehouse scope survived reload; the fixture assertion was fixed
to follow the accepted UI contract. Three other browser cases passed in that
attempt; its summary and failed runtime summary remain separately recorded. Final
PASS refers only to the complete final run. No security control was disabled.

**Evidence:** Ignored `backend/logs/phase132/` holds build/rebuild/cache timings,
runtime and image summaries, accepted dist hashes, unit/browser results, failed
attempt summaries, reproducibility digests and preservation results. Local npm
dependencies, Node 24.14.0 and Edge were reused for targeted tests; the image built
with pinned Node 24.23.0. Accepted source and release artifacts were not rebuilt in
place or overwritten. Existing 441 backend regressions, 52-unit/17-browser/nine-live
Task 12 acceptance remain inherited; unrelated suites were not rerun.

**Data preservation:** Before/after read-only repeatable-read checks matched all
47 business fingerprints with the established AUTH_% audit exclusion. All 12
preserved file hashes match, including owner environments/keys, development
Dockerfile/Nginx/Compose/Vite configuration, lockfile, backend build files and hook.
All 309 backend and 111 accepted release inventory entries match. Backend image
remains `sha256:18bce8afdc39e7a01a03125b3c63f694f1c950e2f7440f357a56a83735f806a8`.
Only the disposable API fixture received synthetic authentication requests. All
verification containers/networks/context-proof images were removed; no persistent
development service, volume or accepted artifact was changed.

**Resource and cost impact:** **0 VND**. Existing Docker, Python, Node and Edge;
no application dependency, paid service, account, registry publication or public
deployment. Candidate images and build caches remain local for review.

**Remaining blockers:** This is frontend/proxy compatibility evidence, not real
backend HTTPS authentication acceptance. Browser checks used HTTP localhost's
secure-context handling and a synthetic API fixture; they did not weaken the real
backend's exact HTTPS-origin requirement or cookies. Production Compose, trusted
TLS/ingress, real full-stack auth/routing, migration orchestration, backup/restore,
monitoring, CI and current deployment vulnerability assessment remain later gates.
The image's planned business Origin is `https://localhost:8443`; another deployment
origin requires reviewed proxy configuration. No full Compose or TLS implemented.

**Owner actions required:** None for Phase 13.2 acceptance.<br>
**Next recommended phase:** 13.3 — production Docker Compose, after a new instruction.
**Stopped before Phase 13.3.** No commit, tag, push, purchase or public deployment.

## Historical checkpoint — Phase 13.1

**Date:** 2026-12-09 (Asia/Saigon).<br>
**Phase:** 13.1 — backend production containerization only.<br>
**Verdict:** **PASS for Phase 13.1. Full production deployment remains unaccepted.**

**Implementation:** Digest-pinned multi-stage Java 21 build using the unchanged
Maven 3.10.1 wrapper, locked dependency cache and fixed JAR timestamps. Runtime is
Temurin JRE Alpine, UID/GID 10001, with root-owned non-writable application files,
external database/password-file/RSA configuration, production startup validation,
container-aware heap percentages, built-in health probe and graceful SIGTERM.
No application Java, POM, migration or Spring profile was changed. Explicit `dev`
profile compatibility remains; development Compose and launcher were not replaced.

**Changed files in this phase:**

- `backend/Dockerfile`, `backend/.dockerignore`.
- `backend/docker/entrypoint.sh`, `healthcheck.sh`, `.env.example`, `.gitattributes`.
- `backend/scripts/verification/verify-backend-container.py` and `verify-backend-image.py`.
- [Backend deployment guide](../../docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md), this report,
  and Phase 13.1 addenda in the architecture, readiness audit and security design.

The four Phase 13.0 documents were already untracked at phase entry; they remain
preserved and are not evidence of a new baseline commit.

**Measured results:** Linux/amd64 Docker Engine 29.9.3 on the existing Docker
Desktop Linux engine, 16 reported logical CPUs, 33,351,344,128 bytes engine RAM,
cgroup v1. Runtime verification limits: two CPUs, 1 GiB RAM, 256 PIDs, 128 MiB
temporary filesystem; fresh synthetic V42 PostgreSQL, no host-published ports.

| Measure | Result |
| --- | --- |
| First image build, including dependency resolution/base acquisition | 126.490 s |
| Independent build-stage rebuild, Maven cache retained | 146.578 s |
| Fully cached final build | 1.007 s |
| Docker-reported image size | 424,039,628 bytes (404.40 MiB) |
| JAR SHA-256, identical across independent compilations | `6d69002505939685646e909e7d5bc4956188b34fd3a29e17603ac40e0ccfd144` |
| Final local image ID | `sha256:18bce8afdc39e7a01a03125b3c63f694f1c950e2f7440f357a56a83735f806a8` |
| Stable runtime image configuration digest across compilations | `sha256:2563a55fc07d805d327c8038ae6d18b044aa692aaaef3f75456ab2e09b3b7cfd` |
| Fresh database migration container to healthy | 21.516 s |
| API Spring startup with already migrated schema | 15.403 s |
| API container creation/start to Docker healthy | 22.051 s |
| Idle working set, three samples after 15 seconds without test traffic | 357.7 / 357.7 / 357.8 MiB |
| Corresponding raw cgroup memory usage | 376,229,888 / 376,107,008 / 376,348,672 bytes |
| Sampled idle CPU | 3.93% / 0.16% / 0.18%; startup background work can remain |
| JVM estimated maximum heap inside 1 GiB container | 643.81 MiB |
| Idle graceful shutdown | 0.600 s, SIGTERM exit 143, shutdown-complete log, no OOM/forced kill |

These are local single-run measurements, not capacity/SLA or loaded-drain claims.
Docker working set differs from raw cgroup memory. Independent rebuild used
`--no-cache-filter build`, so compilation was repeated rather than inferred from
cached layers. JAR bytes/configuration match; OCI attestations/index IDs can
change across builds. Dependency metadata can still contact remote repositories:
the clean rebuild logged a nonfatal 401 for Flyway's optional metadata repository
and completed without credentials. This is not a fully offline build guarantee.

**Verification results:** Final disposable runtime run passed **47 checks**,
including V42 migration/startup, non-root/PID 1, read-only files/root/secret mount,
capability removal/no-new-privileges, no host ports, internal network, restricted
runtime database DDL denial, hidden health details, anonymous/invalid bearer
rejection, CSRF/origin/cookie flags and startup refusal for missing configuration,
missing keys, mixed profiles, insecure origin, mismatched RSA, bad password and
unavailable database. Runtime JAR contains all 42 migrations and no test libraries,
prohibited application files, private keys or generated credentials. The final
image exports only the JAR and two scripts under `/app`; no build inputs/cache
are present in its nine runtime layers. Sixteen synthetic forbidden context
paths are excluded by an exact allowlist check.

Development infrastructure was not started/stopped or rebuilt. The verifier's
temporary migration setup used a separate non-superuser schema owner, then a
limited runtime role with Flyway disabled. This demonstrates image configuration,
not completion of the later production migration-only job or role provisioning.
No backend business regression suite was rerun: all 309 accepted backend source,
test and resource entries remain unchanged; 441 accepted backend regressions
and Task 12 frontend/business evidence remain inherited.

**Security findings:** The first context-canary check exposed parent-directory
re-inclusion of test inputs; explicit child exclusions fixed it before final
acceptance. No source tests were copied by the runtime build even before this fix.
Nine-layer scanning found seven private-key-shaped fixtures inside upstream
`libgnutls.so.30.43.0`. All seven DER fingerprints match the public GnuTLS
[cryptographic self-test source](https://github.com/gnutls/gnutls/blob/99189278b2938188607e7d0d20bc80cc29b16a9d/lib/crypto-selftests-pk.c).
They are public known-answer fixtures, not application credentials. The image
verifier accepts only that exact library SHA-256 and complete reviewed fixture
fingerprint set; a different library or unknown key fails. No owner/application
private keys, passwords or tokens were found in the inspected runtime inputs.
No raw key/token values were printed. Original historical secret-scanner findings
remain open for correlation because their scanner report is unavailable; Phase
13.0's current-source synthetic-token assessment is inherited. No current CVE
scan or exhaustive Git-history secret scan is claimed.

Four preliminary runtime runs exposed verifier assumptions (SIGTERM code 143,
optional health-group metadata, DTO validation before CSRF, and cgroup v1 path).
They were corrected without weakening application controls. Failed summaries
remain as `runtime-verification-attempt1.json` through `attempt4.json`; only the
final complete run is reported as PASS. Context/layer scan development findings
are separately recorded; public fixture classification is not a blanket ignore.

**Evidence:** Ignored `backend/logs/phase131/` contains build/rebuild/cache logs
and timings, final runtime summary, context/layer summary, upstream fixture
classification and independent JAR hashes. These records contain sanitized
metadata; generated secrets lived only in disposable Docker resources. Candidate
image and build cache remain locally for review. The verifier removes exact
uniquely named containers, key volume and internal network, with all cleanup
checks passing; no global prune or development-volume operation was used.

**Data preservation:** All 47 accepted business fingerprints matched in read-only
repeatable-read before and after checks, retaining the established AUTH_% audit
exclusion. Existing environment/key/launcher/Compose/hook/frontend infrastructure
hashes match the pre-verification snapshot. Source/resource inventories remain
unchanged. Verification mutated only disposable PostgreSQL tmpfs state and never
connected the candidate to development data. See the phase evidence and final
preservation checks; no accepted artifact was overwritten.

**Resource and cost impact:** **0 VND**. Existing Docker/Python only; no application
dependency, paid service, registry publication, account, public listener or public
deployment introduced. Local image/cache disk use remains; measurements above
do not establish whole-stack resource requirements.

**Remaining blockers:** Frontend context hardening, production Compose/network
wiring, trusted TLS/ingress, production migration/privilege orchestration,
backup/restore/rollback, monitoring/CI and deployment-specific vulnerability
assessment remain later-phase launch gates. Task 12 operational restrictions
remain. Explicit deployment flags are necessary: the image alone cannot enforce
host networking, read-only mounts or container resource limits.

**Owner actions required:** None for Phase 13.1 acceptance. A later phase needs a
new instruction. Do not provide credentials in chat.

**Next recommended phase:** 13.2 — frontend production containerization.
**Stopped before Phase 13.2.** No commit, tag, push, purchase or public deployment.

## Historical checkpoint — Phase 13.0

**Date:** 2026-12-09 (Asia/Saigon).<br>
**Phase:** 13.0 — production readiness and architecture only.<br>
**Verdict:** **PASS for Phase 13.0 deliverables. Production deployment acceptance remains pending.**

**Baseline:** `main` at `1f2aadee39918a4ca1543678ef86a7e23ce528ef`; annotated `v0.12.0` peels to the same commit. Initial tracked status clean. Owner's remote verification is inherited; no network or publication operation performed.

**Implementation:** Read-only repository/evidence audit and design for an isolated single-host local Docker Compose deployment. Chose existing free tools, same-origin trusted HTTPS, restricted database identities, one-shot migrations, external secrets, native backup/recovery and minimal monitoring/CI. No cloud provider selected and no free-tier promises made. All later implementation remains proposed.

**Changed files:**

- [docs/architecture/PRODUCTION_ARCHITECTURE.md](../../docs/architecture/PRODUCTION_ARCHITECTURE.md)
- [docs/reports/PRODUCTION_READINESS_AUDIT.md](../../docs/reports/PRODUCTION_READINESS_AUDIT.md)
- [docs/security/PRODUCTION_SECURITY_DESIGN.md](../../docs/security/PRODUCTION_SECURITY_DESIGN.md)
- This implementation report.

Architecture/security/audit documents follow existing cross-stack root documentation. This report uses the existing backend documentation directory because the root private-task ignore pattern also ignores root TASK13-prefixed filenames. Ignore rules remain unchanged. No empty documents for future phases were created.

**Verification results:** Current backend/frontend/deployment files match baseline. All 309 recorded backend inventory entries and all 111 release-manifest entries match their SHA-256 values with zero missing/mismatched files. Lockfile, backend regression log and frontend ZIP match accepted manifest hashes. Reused accepted 441 backend tests, 52 unit tests, 17 Edge cases, nine integration journeys and 47 preserved fingerprints; none rerun. Existing metrics and preservation results remain historical evidence, not a new runtime/database check. See the audit for exact hashes, version provenance and evidence limitations.

**Security findings:** High production blockers: development HTTP/profile/origin setup, shared privileged database identity, migration/runtime credential coupling, frontend build-context exclusions and absent deployment recovery evidence. Medium gaps cover isolation, container hardening, health/resources, proxy policy, configuration, CI and operations. No actual exposed credential confirmed. Current tracked scan found no complete literal JWT; the only `eyJ` occurrence is a leakage-test regex. Mock tokens are synthetic. Original inherited scanner output was not located, so unspecified historical findings are not certified closed. No secrets printed, history rewritten or credentials changed.

**Data preservation:** No database connection/query, container start/stop, volume operation, application invocation, dependency installation or build/test run performed. Application source, migrations, environment files, keys, development launcher/Compose, hook and accepted evidence remain untouched. Preservation is supported by action scope and baseline diff; persistent live fingerprints were deliberately not recomputed.

**Resource and cost impact:** 0 VND; documentation only. No service, account, dependency, public tunnel or deployed resource created. Resource envelopes in architecture are estimates awaiting measurement.

**Remaining limitations:** No production image build, trusted local deployment, restore drill, current vulnerability scan, CI run or load measurement completed in this phase. Existing Task 12 operational restrictions remain. No public-hosting availability claim. Local pre-push ancestry protection was inspected and preserved; it does not scan secrets.

**Owner actions required:** None to complete Phase 13.0. If available, retain/provide sanitized original secret-scan rule/path references for exact historical correlation. Future phase execution requires owner instruction; do not request or share credentials in chat.

**Next recommended phase:** 13.1 — backend production containerization, only after explicit authorization. **Stopped before Phase 13.1.** No commit, tag, push, purchase, public deployment or release operation performed. Task 13 as a whole is not complete.

## Resume guidance

Read this report first, check Git status and current baseline/diff, then read the relevant architecture/audit sections. Preserve the accepted evidence; rerun checks only where changed source, configuration or runtime conditions invalidate reuse. Do not execute later phases from this checkpoint automatically.
