> Release workflow authorization update — 2026-12-12 (Asia/Saigon): the owner approved the verified windowless fix and authorized candidate preparation, README rewrite, final checks, release commits, normal Git push and exact-commit hosted CI verification. Publication is authorized only if existing security/release gates permit it; otherwise a clearly labeled pre-release requires policy permission. Earlier statements below withholding commit/push authorization are historical and superseded within this scope. D09 remains OPEN, Task 13 remains NO-GO, and no further remediation, feature/infrastructure expansion, credential rotation or spending is authorized.

# Scoped Task 13 final candidate review

Updated after explicit owner decisions on 2026-12-12, Asia/Saigon. **Final scoped acceptance remains NO-GO.** Ordinary Edge verification awaits the owner's explicit confirmation of every manual step. D09 inventory/planning is approved and prepared but historical-secret disposition stays OPEN. D06A and D06B are individually conditionally accepted for Local/Demo only, review 2026-12-19 and expiry 2027-01-11; all approved build/scanning controls and immediate reopening rules remain in force, with no production acceptance or automatic extension. No formal Task 14 or product implementation has begun.

The owner approved the 35-file allowlist and message below for a local commit with parent `0674a00463bc68a52055360f1da27d372c3b897c` and reviewed tree `5719ae74f0efe486b94b624a9c5df150a3978409`. **Recording these decisions changes documentation in that tree, so the owner's explicit condition requires approval of the updated manifest/tree/diff before committing.** No commit or push has occurred. The real index remains unchanged; the updated proposed staged diff is prepared in a private temporary index.

## Exact baseline and candidate identity

- Git parent/source baseline: `0674a00463bc68a52055360f1da27d372c3b897c`.
- Hosted run `48605814651` passed for that exact baseline only, including 447 backend tests. It does not certify current uncommitted closure bytes.
- The previously locally verified source-inventory SHA-256 was `b68ca48c325f7e26f4e61d38443912adcc63bc80914ec6aa7654f5e0044b18d2`. All its bytes matched before this owner-decision/document revision.
- The previous approved raw-source SHA-256 was `1504da42bc18b17d85c9e389bbc5636de604b9ceb7899b297e265c044628d7ba`. All reviewed bytes matched before this owner-decision revision. The updated source inventory/proposed tree and exact diff against approved tree `5719ae74f0efe486b94b624a9c5df150a3978409` are in ignored `backend/logs/task13-owner-approved-decisions-20261212/`. The prior manifest stays preserved. Commit-time line-ending normalization can differ from raw working-file hashes, so both identities are retained.
- No runtime image rebuild, database reset, release tag or deployment is part of this source candidate. Existing runtime identities, REC.3 synthetic lineage, unrecovered owner data and ten historical attestation gaps remain distinct and disclosed.

## Proposed commit contents: explicit allowlist

CI policy and required closure verification:

- `.github/workflows/ci.yml`
- `.gitignore`
- `ci/validate-policy.py`
- `ci/verify-guards.py`

Local lifecycle, backup/preservation, TLS and recovery tooling:

- `deployment/demo.py`
- `deployment/secretctl.py`
- `deployment/demo-jobs.example.json`
- `deployment/demo-jobs.ps1`
- `deployment/operations_jobs.py`
- `deployment/rotate-demo-ca.py`
- `deployment/test_demo_ca.py`
- `deployment/test_operations_jobs.py`
- `deployment/verify-closure-recovery.py`
- `deployment/verify-demo-leaf-renewal.py`
- `deployment/verify-operations-jobs.py`

Acceptance, procedures, product/security proposals and current documentation:

- `docs/operations/BACKUP_AND_RECOVERY_GUIDE.md`
- `docs/release/CHECKPOINT_STATUS.md`
- `docs/guides/CI_CD_GUIDE.md`
- `docs/operations/OPERATIONS_AND_MONITORING_GUIDE.md`
- `docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md`
- `README.md`
- `backend/docs/DEVELOPMENT_SETUP.md`
- `backend/docs/TASK13_FINAL_ACCEPTANCE_REPORT.md`
- `backend/docs/TASK13_RELEASE_MANIFEST.md`
- `docs/release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md`
- `docs/release/PRODUCTION_READINESS_BACKLOG.md`
- `docs/release/TASK13_CLOSURE_PLAN.md`
- `docs/release/TASK13_CLOSURE_REPORT.md`
- `docs/release/TASK13_REMAINING_BLOCKERS.md`
- `docs/release/V1_RELEASE_DECISION_REGISTER.md`
- `docs/operations/ATTENDED_DEMO_RUNBOOK.md`
- `docs/operations/DEMO_CA_TRUST_PROCEDURE.md`
- `docs/release/V1_LOCAL_DEMO_ROADMAP.md`
- `docs/security/TASK13_OWNER_SECURITY_DECISIONS.md`
- `docs/release/TASK13_FINAL_CANDIDATE_REVIEW.md`

Exclude all actual `.env`/private configuration, credentials, private keys/passphrases, certificate-store checkpoints, D09 inventory/credential references, private evidence/logs, screenshots, backup/archive/database files, `.temp`, caches, generated artifacts and unrelated edits. The `demo-jobs.example.json` file is placeholders only. Public CA fingerprints/procedures are not private key material. The ignored internal `task13.md` task specification stays local; published registers contain the criteria amendments. The 35-file allowlist is unchanged. No force-add or broad `git add .`; updated-tree approval is required before the authorized local commit, and push remains prohibited.

## Summary and regression review

| Change | Resulting behavior | Review/verification and practical limit |
|---|---|---|
| CI closure suites/policy | Operations and CA tests are mandatory; omission guards reject missing suites | Existing 19 guards and policy/actionlint passed; no permission expansion or threshold relaxation |
| Demo trust mode | Explicit application-file mode never changes Windows stores; unknown modes fail closed | Eight CA/launcher tests passed; the separately approved exact CurrentUser installation is local state, not a committed key/store change |
| Legacy TLS signer guard | Separate encrypted issuer layout is refused before ingress stop | Existing regression covers early refusal; no new live rotation is necessary for this review |
| CA/leaf staging tools | Dedicated synthetic target, staged chain/hostname/key checks, protected generations and rollback/forward verification | Actual earlier CA/HTTPS evidence reused; old-chain rollback still requires validity margins; no new rotation authorized |
| Encrypted jobs/locking/lineage | Restricted target, authenticated generation copies, failure preservation, bounded operational history and local events | 30 operations tests plus actual encryption/backup evidence reused; host/logon/Docker availability remains best effort |
| Preserve-all retention | Legacy and new configs preserve archives by default; `keep` alone does not authorize deletion | Three preservation-policy regression cases; storage may grow, so attended disk checks remain mandatory. Bounded mode needs separate policy approval |
| Evidence records | New integration runs exclusively create unique instance/results | Current verifier parses and was reviewed; historical evidence is not overwritten; no needless repeat crypto integration |
| Same-host restore tooling | New quarantined recovery target, revoked sessions and denied runtime CONNECT; source preserved | Fresh earlier restore matched 47 business tables, 42 migrations, constraints/indexes; independent-host DR remains deferred |
| Documentation/criteria | Local vs production boundary, explicit D04 unsupported scope, attended owner/operator and pending decisions | New owner revision changes documentation only. No application handlers, business classes, migrations, dependencies or posting rules changed |
| Setup instructions | Existing pinned pnpm workflow replaces stale npm commands; acceptance requires verified trust | Development fixture overrides do not establish normal Edge acceptance; no runtime TLS protection disabled |

No unintended business behavior change was identified in the reviewed diff. This is a bounded source review supported by affected tests, not proof of every possible operational regression. Windows scheduler/trust behavior has local evidence; changed cross-platform CI execution still needs the exact future hosted run. Preserve-all retention trades deletion risk for attended storage responsibility.

## Verification already available; do not rerun unchanged audits

Inherited from the byte-matching local candidate: **85 unit tests** (30 operations, 8 CA, 32 security-audit, 3 bootstrap, 12 diagnostics), **19 guards**, workflow policy, actionlint, Python/PowerShell syntax, whitespace, and current publication-eligible secret checks with zero unexpected findings. One exact unchanged reviewed scanner-marker fixture is classified narrowly, not a blanket exception.

Actual prior affected evidence: 11 authenticated HTTPS checks with default Windows trust; fresh encrypted backup and same-host restore; installed jobs exit 0; preservation of 12 existing containers, 40 images, 50 volumes, 294 protected external files and 47 demo business fingerprints. These are recorded results from that verification time, not a fresh uptime check or ordinary Edge PASS. The latest owner answer remains **not verified yet** for manual Edge.

The latest decision-recording revision changes documentation only; no executable source changed from the previously verified candidate. The D09 read-only investigation compared configured credentials to live metadata/verifiers without logging in, recording secret values, changing credentials or revoking sessions. Incremental secret/path/link/whitespace review and a fresh exact candidate inventory cover the changed documentation. Reuse the 85 tests/19 guards and unchanged audits; no backend/frontend/image/crypto/load rerun is needed merely to restate evidence. Reachable-history verification remains inherited for unchanged HEAD; unavailable original history remains unresolved.

## Proposed commit message

```text
Prepare scoped Task 13 Local/Demo closure

Add guarded encrypted demo jobs, preserve archives by default, and retain
unique verification records. Require operations and CA policy tests in CI
and guard the separate encrypted issuer lifecycle.

Document the approved Local/Demo boundary, production deferrals, attended
operation and D04 exclusion. Keep browser acceptance and individual security
decisions pending, and carry returns/reversal proposals forward without
starting Task 14 or claiming production readiness.
```

## Required hosted verification after separate commit/push approval

1. Recheck the exact allowed paths and proposed tree against the reviewed candidate; exclude private/unrelated files. Review the exact real index before committing. Any new source/risk/browser-status change creates a new candidate identity and requires affected review.
2. The owner already approved the old 35-file tree/message for local commit. Because recording their decisions changes its bytes, obtain explicit approval for the updated tree/diff before staging the real index and creating that commit. This is an explicit owner condition, not a new inferred approval requirement. No push is approved; obtain separate authorization for pushing the exact resulting commit and its normal CI trigger.
3. If push is approved, monitor the single normal push-triggered run for that exact commit SHA. Preserve failure evidence; do not rerun, weaken checks or make speculative fixes automatically.
4. Require the existing workflow: policy/actionlint plus all closure/CI test suites; current/full reachable-history secret gates; Java 21 full PostgreSQL Testcontainers backend regression; frozen pnpm frontend type/lint/unit/build/browser checks; all seven runtime/build image targets; trusted isolated HTTPS smoke; complete dependency/native/build/runtime vulnerability gates; allowlisted candidate packaging/checksums and sanitized summary.
5. Preserve zero-spend/resource permissions and conditional artifact-upload controls. No workflow-dispatch release-review run, registry publication, paid service, external deployment or production acceptance is implied. CI-owned disposable resource cleanup is not authorization for any further local Docker cleanup.
6. Evaluate any hosted findings against unchanged applicable High/Critical gates and individually approved residual-risk dispositions. Hosted browser tests are not the owner's ordinary Edge manual acceptance. A green run cannot resolve D09 absent history, D10 losses/provenance or final owner acceptance by itself.

## Current decision

**NO-GO for final scoped Task 13 acceptance** until D09 security disposition, the owner's ordinary Edge verification, updated candidate verification/approval, hosted CI and required final owner acceptance are complete. D06A/D06B conditional acceptances are recorded and remain subject to their controls/dates/reopening conditions. The separate Production Readiness backlog stays DEFERRED / NOT VERIFIED. No push, publication, external deployment, cleanup or formal Task 14 is authorized. No commit was created because the changed tree needs updated approval under the owner's explicit condition. Additional infrastructure spending: **0 VND**.
