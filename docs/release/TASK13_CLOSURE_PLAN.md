# Approved Local/Demo closure plan — 2026-12-12

Follow [Local/Demo acceptance](LOCAL_DEMO_ACCEPTANCE_REGISTER.md), [production deferrals](PRODUCTION_READINESS_BACKLOG.md) and [v1 roadmap](V1_LOCAL_DEMO_ROADMAP.md). Preserve all existing resources, evidence and historical disclosures; no more Docker cleanup. Close only local trust, backup/health/operator, security-disposition and exact-candidate gates. Reuse valid unchanged audits. Formal Task 14 remains closed until scoped Task 13 verification and owner acceptance/continuation approval.

The earlier plan below is historical. Its old unapproved CA wording and production-resource gates are superseded only by the explicit later approvals; no unrelated permission is inferred.

# Task 13 closure plan

Status: IN PROGRESS. Owner-authorized prerequisite remediation only; Task 14 and
v1.0 publication are not authorized. Baseline: `0674a00463bc68a52055360f1da27d372c3b897c`.
Client date: 2026-12-12, Asia/Ho_Chi_Minh. Historical reports remain evidence for
their original source, environment and time; closure updates do not rewrite them.

## Execution order

1. Capture current Git/hosted CI, pnpm/scan, suite inventory and certificate facts.
2. Investigate secret provenance without printing secret values or rotating keys.
3. Reuse backup.py, backup_crypto.py and monitor.py behind a guarded encrypted
   lifecycle, authentication/retention lock and bounded local operational records.
4. Test failure/missed-run/corruption/TLS alerts and scheduling configuration.
5. Install only approved current-user demo jobs after successful local verification.
6. Prepare recovery/custody checks; perform feasible synthetic local exercises.
7. Assess residual findings and reconcile current pnpm instructions.
8. Consolidate decision register, evidence and GO/NO-GO without starting Task 14.

## Explicit owner constraints and approvals

- Current user may operate reversible isolated-demo scheduled jobs, daily 03:00
  Asia/Ho_Chi_Minh; least privilege, no task passwords/keys, catch-up and no overlap.
- No independent computer, removable media or separate key custodian is available.
  Independent recovery, offline custody and separate custody remain BLOCKED.
- Same-host VM/cluster drills never satisfy independent-host acceptance.
- Zero additional infrastructure spend. No commits, pushes, publication, business
  scope changes, credential rotation or destructive owner-resource operations.
- TLS leaf renewal and Docker Desktop startup were subsequently explicitly
  approved and executed. CA rotation remains separately unapproved.

## Verification policy

Use offline regression fixtures first, then actual existing crypto with synthetic
archives when Docker is available. No mock result counts as cryptographic or
database restore evidence. Preserve historical logs; write new ignored closure
evidence with a unique run identifier. Do not overwrite old reports to obtain PASS.
New automation must refuse unrelated projects, ambiguous targets, overlapping
storage, unsafe paths, stale locks and unauthenticated retention. Failed encryption
or copy must preserve known-good generations. Only uniquely owned new scratch
files are eligible for automatic cleanup; existing backups are never adopted.

## Acceptance boundaries

Technical implementation, isolated verification, installed jobs, observed unattended
operation, physical custody, independent disaster recovery and owner risk acceptance
are separate checklist states. A green CI run cannot substitute for any of them.
See docs/release/TASK13_CLOSURE_REPORT.md, docs/release/TASK13_REMAINING_BLOCKERS.md and
docs/release/V1_RELEASE_DECISION_REGISTER.md for current results and decisions.

## Closure execution checkpoint

- [x] Baseline hosted SHA/result and 26-CVE candidate comparison verified.
- [x] 441/447 discrepancy explained by six OperationsTests cases.
- [x] Actual certificate files inspected; approved demo leaf staged/validated,
      activated and authenticated HTTPS regression passed. Old generation retained.
- [x] Encrypted lifecycle and guarded retention implemented and tested with real
      synthetic archives, wrong passphrase and tampering.
- [x] Current-user 03:00 backup / five-minute monitor / fifteen-minute watchdog
      installed. Initial scheduler executions and controlled failure delivery pass.
- [x] New isolated same-host PostgreSQL restore and quarantine checks pass.
- [x] Residual advisory review and current pnpm instruction reconciliation done.
- [x] Decision register prepared without accepting risks or changing scope.
- [ ] Actual multi-day unattended runs, power/logon catch-up and operator response.
- [ ] Independent host, removable media, separate custodian and encryption evidence.
- [ ] Owner security/product/accessibility/capacity/RPO/RTO decisions.
- [ ] Final acceptance and separately authorized publication/hosted closure CI.

## Final gate continuation checkpoint

- [x] Owner approved demo CA rollover; generated/verified 365-day encrypted-key
      CA and 90-day leaf, with staged HTTPS and live rollback/forward checks.
- [x] Owner selected application-specific CA files only. Launcher honors this
      mode; CurrentUser and LocalMachine stores remain unchanged.
- [x] Exact fingerprint-verified future CurrentUser procedure prepared, not executed.
- [x] Two finite accelerated automatic backup triggers passed; encrypted outputs
      independently reauthenticated, existing generations preserved.
- [x] Synthetic late-backup alert scheduled automatically, exit 2 and Windows
      warning recorded. This is an alert fixture, not physical offline recovery.
- [x] Read-only BitLocker cmdlet/native status attempts recorded as UNVERIFIED;
      no encryption or recovery-key setting changed.
- [x] Individual decision details now separate RPO/RTO and Medium/Low findings;
      fresh pnpm 12.29.0 source review does not establish remediation.
- [ ] Disabled/late-trigger simulation did not establish real offline catch-up;
      two normal daily generations and operator acknowledgment remain pending.
- [ ] Normal Edge trust acceptance, owner launch/security decisions and physical
      recovery/custody gates remain open. Formal Task 14 and release are prohibited.
