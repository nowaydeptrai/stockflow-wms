# Current owner-approved acceptance boundary — 2026-12-12

Current scope and gates are in the [Local/Demo register](../../docs/release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md), with production-only requirements [explicitly deferred and unverified](../../docs/release/PRODUCTION_READINESS_BACKLOG.md). Scoped Task 13 remains NO-GO pending open local gates and owner acceptance; Task 14 is not authorized. The current [closure report](../../docs/release/TASK13_CLOSURE_REPORT.md) records the remediated original CVEs, exact baseline hosted PASS, approved CA rollover/CurrentUser public trust and fresh backup/restore verification. Older CVE, CI, certificate/trust and resource-gate statements below are historical for their original candidate. Historical data loss, secret uncertainty and attestation gaps are not erased.

# Task 13 final deployment acceptance

Date: 2026-12-10 (Asia/Saigon). Proposed infrastructure release: **v0.13.0**.
Baseline HEAD and annotated v0.12.0 both resolve to
`1f2aadee39918a4ca1543678ef86a7e23ce528ef`. The Task 13 working tree is unpublished;
no new release commit/tag exists. Budget: **0 VND**.

**Overall verdict: CONDITIONAL PASS for local engineering deliverables; v0.13.0
release remains BLOCKED.** Final consolidation is complete, but unresolved High
findings prevent unconditional Task 13 release acceptance. Public hosting is
optional; its absence alone does not cause this verdict. No commit, tag, push,
image publication, cloud action or Task 14 implementation was performed.

## Four separate acceptance decisions

| Acceptance boundary | Decision | Basis / limit |
|---|---|---|
| Local production-style deployment | PASS for isolated synthetic demonstration | Running trusted HTTPS, health, private DB, authenticated workflows/reports, persistence, config rollback and local encrypted recovery |
| Security and supply chain | BLOCKED / NOT ACCEPTED for release | 21 High build-tool CVEs, five Medium findings not accepted, missing original secret-scan provenance; current runtime identity and inherited scans reconcile |
| Remote CI/CD | NOT VERIFIED; release gate blocked | Workflow/policy/guard definitions validated locally; no remote Actions run, protected-environment acceptance or remote artifact success |
| Public production deployment | NOT DEPLOYED / BLOCKED | No authorization or resources; security/operational gates open; localhost acceptance does not certify public production |

## Phase acceptance matrix

| Phase | Consolidated status | Accepted evidence and qualification |
|---|---|---|
| 13.0 readiness/architecture | PASS | Baseline/source inventory, zero-cost topology and gap assessment |
| 13.1 backend image | PASS for local component | Multi-stage/non-root/file secrets; original image/artifacts preserved; later hardened image used |
| 13.2 frontend image | PASS for local component | Static runtime, SPA/caching/CSP and build-context controls |
| 13.3 Compose | PASS for local topology | Dedicated projects/volumes, resource bounds, health dependencies and private networks |
| 13.4 HTTPS/proxy | PASS for local HTTPS | Trusted Edge, same-origin/CSRF and exact proxy trust; no public certificate acceptance |
| 13.5 configuration/secrets | PASS for local lifecycle | External file secrets, separated DB roles, bootstrap removal and controlled rotation |
| 13.6 backup/recovery | CONDITIONAL PASS | Consistent dumps/quarantined restore; later signed encrypted recovery passed locally; physical/host/schedule gates open |
| 13.7 CI/CD | CONDITIONAL PASS for definitions/local execution | Pinned read-only workflows/fail-closed gates; remote run/protection unverified; release assembly blocked |
| 13.8 observability | PASS for local instrumentation; scheduling pending | Allowlisted logs, private management, healthy/down monitoring checks |
| 13.9 hardening | CONDITIONAL PASS for remediation; release BLOCKED | Accepted runtime scans clean; compiler stages retain 21 High/five Medium; full 447 backend/52 frontend and seven Chromium evidence retained |
| 13.10.A zero-cost readiness | PASS for planning | Official-source comparison dated 2026-12-10; local primary/owned-host fallback; no unconditional public host accepted |
| 13.10.B local deployment | PASS for synthetic local scope | 47 deployment/six trusted Edge checks; encrypted second-cluster recovery, config rollback and image save/load |
| 13.11 final acceptance | CONDITIONAL PASS for consolidation; release BLOCKED | Current live/integrity/hygiene checks; documentation-only review package; no security waiver or remote/public success |

Historical phase stop points are superseded by subsequent explicit owner instructions.

## Newly executed final checks

Private evidence is under ignored `backend/logs/phase1311/`; raw evidence/private
fixtures are excluded from the release review package.

- **32 live checks:** four healthy runtime services/exact accepted image IDs;
  ingress bindings only 127.0.0.1; private DB network, read-only roots/secret mounts;
  42 successful migrations; runtime cannot DDL/edit Flyway; trusted operator login,
  viewer/anonymous/CSRF denial and blocked Actuator.
- Filled remaining live operation coverage with **two location transfers and two
  adjustments**, posted through HTTPS, independently approved and replayed with
  original idempotency keys. Makers cannot self-approve. Net quantity/value change
  is zero. A blind counter observed 15; independent review found zero variance;
  targeted stocktake completed. Two temporary verification accounts were disabled
  and verification sessions logged out. Permanent demo accounts remain usable.
- Reports reconcile **15 physical / 3 reserved / 12 available / 150 VND**. The
  added synthetic location has zero stock; movement/audit history includes final
  activity. Owner data was never a write target. The purchase/receipt/sale/issue
  scenario and restart results from 13.10.B are reused, not presented as fresh runs.
- Served/configured TLS leaf hashes agree; required chain/hostname validation,
  TLS 1.3. Issued/verified a separate localhost leaf using the current CA without
  live rotation; deleted only that new rehearsal private key. Existing CA/JWT/TLS
  secrets and running container start times remain intact.
- New synthetic backup covers final operations: **404,208-byte dump / 0.550 s**;
  signed encrypted envelope **410,193 bytes**. Authenticated decryption and PG16
  restore-catalog inspection passed. Full fresh-cluster restore/session rejection/
  economic equality remain inherited 13.9/13.10.B results; no duplicate full drill
  or independent-host claim.
- **24 integrity checks:** all 111 historical artifact hashes; scan/SBOM checksum
  inventory; runtime/raw scan/SBOM and retained build-stage identity; inherited
  layer-key classification; actual runtime/build versions; JAR 42 migrations/no
  prohibited application paths; historical frontend ZIP static assets only;
  portable image archive unchanged. Inspection JAR is private evidence, not a
  release payload. No rebuild or fresh vulnerability scan was needed.
- Regression inputs match accepted isolated snapshots: **314 backend source files
  and 70 frontend source files**, plus checked descriptors/locks. Full 447 backend
  tests, 52 frontend units/seven Chromium cases remain inherited. Do not add subset
  counts to those totals or describe them as newly run.

## Repository hygiene and release contents

Fixed a reproducibility defect: global `secrets/` ignoring hid public
`deployment/secrets/backend-start.sh` and `pg-client.sh` from fresh Git checkout.
`.gitignore` now exposes **only those exact two helpers**. Other/nested secret
paths, owner key directories, envs and logs remain ignored; nine path guards pass.
Helper bytes/mounts are unchanged. This changes publication eligibility, not
runtime security or existing credentials.

The [manifest](TASK13_RELEASE_MANIFEST.md) inventories an allowlisted
**documentation-only local review bundle**, lengths and SHA256SUMS. Deployable
assembly remains withheld by the existing High/Critical gate; no binary/image
release package was assembled to evade it. The 111 historical artifacts include
a private regression log: preservation does not make that log exportable. It is
excluded with raw scans/SBOMs/logs, environments, keys/tokens, database archives,
synthetic backup kit and private portable image archive. No workspace ZIP is made.

Current-tree scanning retains exact existing fixture classification only; missing
historical provenance remains open. Final bundle checks cover exact allowlist,
safe relative paths, no symlinks, known secret bytes/private-key bodies/database
magic, redacted Gitleaks and checksums. None certifies remote CI or public release.

Final preservation passed all13 assertions:47 owner fingerprints,111 existing
artifact entries,353 prior evidence files,469 runtime/build/test inputs, accepted
image tags/IDs, existing secrets/development files and original owner/demo/Java
start identities preserved. Four demo services remain healthy; verification
sessions revoked. Full publication scan covers703 files with0 unclassified secret
findings and one exact previously reviewed header-only marker. Local actionlint/
workflow policy and nine ignore guards pass; remote CI remains unverified.

## Consolidated metrics

Results are inherited unless marked new.

| Measure | Accepted result / scope |
|---|---|
| Backend regression | 447 tests; zero failures/errors/skips; 735.025 s, Phase 13.9 |
| Frontend regression | 52 units/seven Chromium cases; type/lint/build PASS, Phase 13.9 |
| Task 12 broader evidence | 160 handlers/adapters; 48 tables; 42 migrations; six roles; 76 permissions; 17 Edge cases/nine authenticated journeys |
| Deployment/browser | 47 deployment/six browser checks, Phase 13.10.B; new final live 32/integrity 24 are additional focused evidence |
| Fresh startup / restart / graceful stop | 56.523 / 51.621 / 3.816 s, Phase 13.10.B |
| Compatible config rollback | 33.439 s; same image/schema, pool four back to five; arbitrary binary/schema reversal unverified |
| Post-request aggregate working set | 470.584-473.007 MiB, three Phase 13.10.B samples |
| Corresponding Docker CPU | 0.20-3.32%; 100% means one logical core |
| New current one-shot monitor | 423.360 MiB / 3.01%; healthy; not a trend comparison |
| Warm sequential request medians | Products 30.609, quantities 42.240, valuations 37.871, dashboard 59.651 ms |
| Nearest-rank p95, ten requests each | 67.157 / 49.337 / 72.346 / 77.338 ms; maximum at this sample size |
| PG allocated / logical DB | 54,345,728 / 13,589,527 bytes before final audit activity |
| Four-image logical size sum | 1,421,100,444 bytes; shared layers not deduplicated; existing images reused |
| Portable image archive | 287,596,032 bytes; save/load 30.243 s; recorded hash validated |
| Encrypted fresh-cluster recovery | Import 3.734 s; restore-start-to-login 60.064 s, Phase 13.10.B |
| New backup/authentication | 404,208-byte dump; 410,193-byte signed encrypted envelope |
| Expenditure | 0 VND; existing hardware/tools only |

Context: existing Windows/Docker Desktop Linux amd64 engine, not a 1 GiB cloud VM.
Small synthetic warm/local samples do not certify load capacity, peaks, SLA or
full incident recovery. Prefer at least 2 GiB RAM, ideally 4 GiB headroom.
Provisional RPO 24 h/RTO 2 h includes operator/media/host/reconciliation time;
not an operational guarantee until missing exercises/schedules pass.

## TLS expiry and renewal

Leaf: **2026-12-13 12:35:47 Asia/Saigon**. CA:
**2026-12-17 12:35:46 Asia/Saigon**. Served leaf SHA256:
`a0180cc2ef1ab1d212067e35dda3fdaefc3471d256e974e585f5beba731a5af1`.
Effective validity ends at the earlier expiry. See verified pre-expiry leaf
rotation commands and expired/CA-rollover handling in the
[production guide](../../docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md#phase-1311-final-local-acceptance-and-safe-tls-renewal).
Signing/chain rehearsal is new; no live rotation or unattended renewal ran.
Normal rotation refuses expired inputs. Stop safely and arrange reviewed CA/
launcher-state/trust updates if expired; never reinitialize the DB, bypass TLS
or change the system clock.

## Security and supply-chain reconciliation

Candidate local image IDs appear in the [manifest](TASK13_RELEASE_MANIFEST.md)
and `deployment/images.lock.json`. These are Docker image/configuration IDs,
**not published registry manifest digests**. Built image RepoDigests are empty.
Pinned upstream FROM digests, final RootFS layers, scan inventories, CycloneDX
SBOMs and checksums reconcile privately. Tags alone are not identity evidence.
Future supported APK updates can change rebuilt bytes: record new IDs, rescan and
verify rather than assuming bit-identical builds. Package versions were not bumped.

Verified runtime/build versions: Temurin 21.0.13.1+2 LTS, Spring Boot 4.0.10,
PostgreSQL 16.16, Nginx 1.30.9, Node 24.24.0, npm 11.21.3, tar 7.5.24,
glob 13.0.7 and minimatch 10.2.5. The 13.10.A npm 12.2.3 registry investigation
still requires vulnerable major lines; no supported fixed upgrade was established.

Inherited Trivy 0.69.3 DB UpdatedAt `2026-12-09T19:19:53.61263495Z`,
NextUpdate `2026-12-10T19:19:53.61263485Z`. Accepted runtime inventories detect zero
findings at all severities; actual build stages retain **21 High + five Medium**.
This is inherited point-in-time evidence, not a new assessment or future-advisory
guarantee. SBOM presence does not pass the vulnerability gate. See the
[individual ledger](../../deployment/phase1310a-security-review.csv) and
[hardening report](../../docs/security/SECURITY_HARDENING_REPORT.md).

Mediums remain OPEN without owner risk acceptance: glob CVE-2026-137196 and
CVE-2026-144291 (fixed 14.0.6), minimatch CVE-2026-118764 (11.0.1) and
CVE-2026-140006 (11.0.8), tar CVE-2026-140237 (8.0.0). All 21 High tar fixes
require 8.x, with CVE-2026-140240 requiring 8.0.2. Current npm/pacote/node-gyp
contracts do not accept tar 8; build archive/pattern processing is a supply-chain
risk despite runtime absence. No suppression, downgrade or gate bypass was used.

The public GnuTLS self-test exception remains restricted to one reviewed library
hash/seven DER hashes in backend/migrator, never application/owner keys. Missing
historical rule/path/report and absent commit
`119c685e4df7080385c41e44f9b5681e31da2d7e` remain OPEN. Clean current/reachable
history cannot certify absent history.

## Preservation and next steps

All 47 owner fingerprints and 111 historical artifact entries are revalidated.
The fingerprints retain the accepted AUTH_% audit exclusion; this is business
preservation evidence, not byte identity of the whole cluster. Detailed
final preservation counts are in the implementation report. Prior evidence and
running demo remain retained. Temporary inspection containers were removed; new
synthetic evidence is protected/excluded from release. No owner credential
rotation, history rewrite or owner-volume operation occurred.

| Remaining gate | Required next evidence/action |
|---|---|
| 21 High build CVEs | Supported fix/backport or validated build redesign; clean all-stage scans and affected tests |
| Five Medium findings | Remediation or documented owner assessment/acceptance |
| Historical-secret provenance | Sanitized original rule/path/commit/report; assess/rotate only confirmed exposure through protected channels |
| Independent-host recovery | Existing separate failure/storage boundary; source unavailable; authenticated restore/business reconciliation |
| Physical offline media/key custody | Existing disconnected media, independently held keys/passphrase, retrieval/decryption proof |
| Disk encryption | Verified protection and recovery-key custody for plaintext/key and replacement-host disks |
| Operational schedules | Separate approval, reviewed encrypted retention wrapper, observed unattended success/failure/alerts; no persistent task installed |
| Remote CI/CD | Separately authorized sanitized Git publication and exact-SHA required-stage run/approvals; current security failure remains failure |
| Release/public deployment | Required gates satisfied plus explicit authorization; no provisioning/spending/publication implied |

Owner can use `python deployment/demo.py status` for the private viewer-password
location. Renew short-lived TLS before expiry and stop safely when finished.
**Stopped after Phase 13.11. Task 14 was not started.**
