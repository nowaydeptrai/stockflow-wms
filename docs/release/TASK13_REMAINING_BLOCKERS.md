# Current scoped blockers — owner-approved revision, 2026-12-12

Current Local/Demo gates are controlled by [docs/release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md](LOCAL_DEMO_ACCEPTANCE_REGISTER.md). Open: ordinary Edge authenticated UI acceptance (automation unavailable), D09 residual historical-secret disposition after verified approved demo DB/JWT/session remediation, updated candidate approval, hosted CI and final owner acceptance. D06A/D06B are now individually conditionally accepted for Local/Demo only, review 2026-12-19 and expiry 2027-01-11, with unchanged High/Critical gates and immediate reopening conditions. The old 35-file candidate/message was approved for local commit, but decision-recording changes require updated tree approval before committing. Baseline hosted success does not certify new uncommitted closure bytes.

Approved demo runtime, migration and admin passwords and JWT were rotated; prior passwords/key signatures and pre-cutover refreshes are rejected. All per-stage backup/monitor/watchdog/auth checks pass; the PostgreSQL container, accounts/grants and 47 business fingerprints are preserved. The owner separately approved exact superseded CurrentUser CA root removal and manually confirmed Windows; absence from fresh default trust and current HTTPS are verified. Current CA/backup/development identities and unrelated roots remain unchanged. Application passwords and preserved dormant/development/recovery identities still need D09 residual disposition. See [D09 report](../security/D09_DEMO_REMEDIATION_REPORT.md).

Fresh encrypted backup/monitor/watchdog and same-host quarantined restore now pass. The owner has designated themselves as attended operator and acknowledged the runbook. All three installed jobs now report exit 0; backup was manually scheduler-triggered. Eleven authenticated HTTPS checks pass with default Windows trust. CurrentUser trust installation of the exact public CA passed identity/key-protection checks; LocalMachine/unrelated roots were preserved. No browser trust acceptance is inferred from installation alone. Scheduler-driven manual and automatic observations are recorded independently; no multi-day claim.

B02-B04, production unattended qualification, production-scale capacity, guaranteed RPO/RTO and external/public TLS hosting are now owner-approved **DEFERRED / NOT VERIFIED production requirements**, not local blocking resource purchases. See [production register](PRODUCTION_READINESS_BACKLOG.md). Local security/data-integrity/trust safeguards are not deferred. D01-D03 are preferred v1 additions pending business-rule approval; D04 dated-batch/perishable operations are now explicitly excluded from v1.0.0 Local/Demo by owner approval, as an unsupported product limitation rather than completed functionality.

The original table below is preserved as historical scope; its P0 classification of production-only resources no longer controls Local/Demo acceptance.

# Task 13 remaining blockers

Date: 2026-12-12, Asia/Ho_Chi_Minh. **NO-GO for unconditional Task 13 acceptance
and formal Task 14 entry.** Local closure remediation is authorized and underway.
P0 = acceptance/release gate; P1 = required bounded operational/product decision.

| ID / requirement | Priority | Implementation status | Verification evidence | Remaining limitations | Required owner approval |
|---|---|---|---|---|---|
| B01 Historical secret provenance/disposition | P0 | Investigation complete within available evidence; unresolved | Closure baseline: referenced commit absent; retained assessments; owner confirms original evidence unavailable | Missing history cannot be cleared by clean current/reachable-history scans | D09 security disposition and separately authorized scoped rotation if required |
| B02 Independent-host recovery | P0 | Procedure prepared; BLOCKED by unavailable hardware | New local isolated restore verifies 47 non-session tables, V42, revocation/quarantine/constraints/indexes | Same physical host and source remained available; no host-loss proof | Existing independent hardware/storage boundary and operator; no purchase implied |
| B03 Offline media custody | P0 | BLOCKED; no dedicated removable media | Owner resource statement; encrypted local generations authenticated | Local directory is not disconnected media; host loss can lose every copy | Existing media availability, retrieval test and approved custody process |
| B04 Separate key custody and disk encryption | P0 | BLOCKED for separate custodian; encryption status UNVERIFIED after two native read-only checks | Get-BitLockerVolume and manage-bde could not establish status without access/platform errors; no elevation or settings change | Same-host directory separation is not independent custody; service existence and ACLs do not prove encryption | Custodian and verified source/recovery-disk protection/recovery-key custody |
| B05 Observed unattended backup/retention | P0 | Three normal jobs installed; two accelerated automatic backup triggers passed and their encrypted generations were independently reauthenticated | final-gates automatic-backup-authentication.json; unique time-triggered task, no manual start | This is not two normal 03:00 daily generations; real offline/sleep/logon recovery and human response remain pending. Existing backup files preserved | Installation already approved; multi-day operational acceptance still required |
| B06 Alerts and incident response | P1 | Age/corruption/failure/stall/TLS/disk alerts and existing monitor reused; automatic synthetic late-backup alert exited 2 and wrote Windows warning | Offline regression; actual crypto guards; prior failure probe; new 02:38:47 automatic age-alert probe | Local events are not remote paging. Machine off/logged out means no job/alert. Disabled-trigger catch-up probe remained unexecuted; real offline recovery and human response pending | Nominate operator acknowledgment/check frequency; witness genuine power/logon catch-up safely |
| B07 Residual native toolchain Medium/Low | P1 | Separate applicability/compensating-control decisions prepared; not waived | Fresh advisory review and pnpm 12.29.0 source-lock review retain rsa 0.9.10 and parser 0.13.0 | Source review does not establish binary linkage or clear a rebuilt image; no toolchain update applied | Separate D06A/D06B acceptance or supported verified remediation |
| B08 Business launch scope | P0 for v1 launch | No business changes made | Task 10/11 launch conditions; D01-D04 | Returns/reversal/dated-batch operations need explicit scope/implementation decisions | D01-D04; no exclusion assumed |
| B09 Accessibility timing/manual coverage | P1 | No business/security timing changed; existing gaps retained | UI.5.R and manual verification guide | Actual speech/native zoom/contrast and timing exceptions remain unresolved | D05 design/assessment scope; no unsupported conformance claim |
| B10 Production capacity and recovery targets | P1 | Individual capacity, RPO and RTO decisions prepared | D07, D08 and D11; previous performance and bounded local restore | No realistic production load acceptance or full incident RTO; 24h/2h provisional | Separate workload/SLO, RPO and RTO approvals |
| B11 CA lifecycle | P1 | COMPLETE for approved file-scoped demo trust: 365-day encrypted-key CA and 90-day leaf, staged validation plus actual rollback/forward and authenticated HTTPS passed | ca-rollover and final-gates CA key/launcher guards; 8 new no-store-change/policy/signer-guard tests | CA expiry 2027-12-12 02:26:39 UTC+7; leaf expiry 2027-03-12 02:26:40 UTC+7. Old guarded rollback needs >24 h leaf validity. No Windows store changes; manual same-CA renewal procedure prepared | Rotation/file trust approved; future renewal requires its appropriate authorization |
| B12 Final closure source/CI acceptance | P0 | Baseline 0674a00 hosted PASS; new work uncommitted; 27 operations and 8 CA/launcher tests now wired into CI | Affected local regression, live TLS/backup verification, all 19 guards, workflow policy and actionlint PASS | No hosted CI claim for uncommitted closure/workflow changes; no protected release-review approval | Review local change set, then separately authorize commit/push/CI when appropriate |
| B13 Current release/data baseline | P1 | Original reports preserved and supersession documented; prior REC.3 reset approval remains valid | 441/447 suite reconciliation; original 26 absent in preserved pnpm scan | Original owner data not recovered; ten historical provenance attestations absent | D10 release-candidate identity/provenance disposition only; no repeat reset approval |
| B14 Normal Edge trust acceptance | P1 | PENDING / intentionally not attempted under file-only trust choice | Owner declined CurrentUser/LocalMachine modifications; exact fingerprint procedure prepared in docs/operations/DEMO_CA_TRUST_PROCEDURE.md | Python file-scoped authenticated HTTPS is not normal Edge trust acceptance. No browser warning bypass used | Separate exact CurrentUser client-trust approval and ordinary Edge verification, or another explicitly supported trust design |

## Superseded blockers (do not keep reporting as current)

- Original 21 High/five Medium npm-builder findings: remediated in the pnpm
  candidate, all 26 IDs absent from its actual preserved scan. Residual findings
  are different CVEs and are tracked under B07.
- No hosted CI result: superseded for exact baseline HEAD by successful run
  48605814651 (447 backend tests). Artifact upload skipped; release review and
  changed closure work remain separate.
- Local 441 vs hosted 447: resolved; older XML lacks OperationsTests (six tests).
  No test deletion, weakened threshold or fabricated rerun was used.
- December 13 and December 15 leaf expiries and December 17 old CA expiry:
  superseded for the active generation by approved CA/leaf rollover. Old bytes
  remain retained, not extended; B11 records the new expiry and rollback boundary.

## Status separation

- **Completed technical work:** B11 within file-trust scope; baseline reconciliation,
  encrypted pipeline and scoped automatic-trigger verification. No risk waiver.
- **Pending observation/client acceptance:** B05 daily/offline/logon operation,
  B06 operator acknowledgment, B14 ordinary Edge trust. Controlled missed-trigger
  results are recorded separately and cannot imply physical power-loss recovery.
- **Owner decisions:** B01, B07-B10, B12-B13; each option/dependency/consequence is
  separate in V1_RELEASE_DECISION_REGISTER.md. No business feature implemented.
- **Externally blocked:** B02-B04 independent host, offline media, separate
  custodian and verified disk encryption. Same-host tests cannot close them.

Final acceptance requires evidence-backed closure or explicitly permissible,
documented owner decisions. Unavailable mandatory physical recovery resources are
not silently downgraded into accepted launch exceptions.
