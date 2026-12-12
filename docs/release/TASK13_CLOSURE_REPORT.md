# D09 targeted remediation continuation - 2026-12-12

Approved individual demo DB runtime/migration/admin rotations, demo JWT rotation and pre-cutover refresh revocation completed with affected verification PASS. Existing accounts/grants/ownership and 47 business fingerprints match. PostgreSQL and its volume remain in place; only the demo backend was recreated for new inputs. Current TLS, backup identities, retained assets and development are unchanged. The owner separately approved exact superseded CurrentUser root removal and manually confirmed Windows. Removal, unchanged unrelated/current roots and current HTTPS authentication are verified; retained key/certificate files are preserved. Remaining D09 disposition includes unchanged application passwords and preserved development/dormant/recovery identities. D09 stays OPEN pending residual disposition; ordinary Edge, hosted CI and final scoped acceptance remain pending. See [D09 report](../security/D09_DEMO_REMEDIATION_REPORT.md). Source parent is local commit `d99b34a2de82b8f406341904cfac8dde1897c648`; this documentation-only follow-up is uncommitted and no new commit/amend/push is authorized. Earlier sections remain dated historical evidence.

# Approved Local/Demo scope continuation — 2026-12-12

The owner approved the [Local/Demo acceptance register](LOCAL_DEMO_ACCEPTANCE_REGISTER.md) and separate [Production Readiness backlog](PRODUCTION_READINESS_BACKLOG.md). These control current scope over the historical sections below. Production deferrals remain unverified. The owner explicitly excluded D04 dated/perishable operations from v1.0.0 Local/Demo as a product limitation and carried D01-D03 forward as proposed Task 14 work without implementation approval. Ordinary Edge verification remains pending until the owner completes the manual test; API checks are not a substitute. Scoped Task 13 is still **NO-GO pending browser acceptance, D09 disposition, updated candidate approval, hosted CI and final owner acceptance**; no formal Task 14 has begun.

Authorized local remediation verified the encrypted RSA-3072 CA key/public identity, separate passphrase ACLs, key/certificate match and absence from runtime mounts. Only the exact public CA was added to CurrentUser Root; LocalMachine and unrelated roots are unchanged. The launcher remains application-files mode; installation has a separate reversible checkpoint. Ordinary Edge UI acceptance is blocked by unavailable browser/native automation access; no warning bypass occurred.

The recorded backup failure precedes PostgreSQL's current start. Current guard/role/table permissions pass, and a fresh full encrypted backup, monitor and watchdog pass. The original generic failure record cannot prove its exact internal cause; runtime unavailability is consistent with the preceding health alerts. Default archive retention is now preserve-all, including legacy configs; explicit bounded retention remains a separate policy choice. Source review also changed the integration verifier to unique exclusive-create result records, preventing future overwrites of historical instance/results. Existing backups are not deleted. Scheduler results and affected checks are retained separately.

A fresh encrypted generation was restored into a new retained quarantined database in the existing demo cluster. All 47 business-table comparisons, 42 migrations, revoked sessions, runtime CONNECT denial, constraints and indexes pass. No existing database was overwritten; this is same-host/cluster recovery, not independent DR. Prior fresh-cluster evidence is reused for its original scope.

Owner decisions on 2026-12-12 separately approve D06A/D06B conditional Local/Demo risk acceptance (review 2026-12-19, expiry 2027-01-11, no automatic extension or production acceptance). D09 inventory and scoped response planning are approved and prepared, but historical-secret disposition remains OPEN; credential values/verifiers were not recorded and no credentials/tokens were rotated or revoked. Current demo DB credentials remain enabled/valid; preserved stopped development credentials have untested live validity. Original exposure mapping remains unknown. The old 35-file tree/message received local-commit approval, conditional on updated approval if recording decisions changes its bytes. The new documentation-only revision is in ignored backend/logs/task13-owner-approved-decisions-20261212 and has not been committed or pushed.

Private remediation evidence is under ignored `backend/logs/local-demo-ready-20261212/`; the subsequent documentation-only final owner/candidate review is under `backend/logs/task13-final-owner-review-20261212/`. See [candidate contents and proposed message](TASK13_FINAL_CANDIDATE_REVIEW.md) and [individual security decisions](../security/TASK13_OWNER_SECURITY_DECISIONS.md). Current source/candidate and test results are recorded there. The owner explicitly designated themselves as attended-demo operator and accepted the runbook checks/postponement rules. All three installed jobs now report exit 0; the backup invocation was a manual scheduler verification, not unattended daily proof. Authenticated HTTPS also passed 11 checks using default Windows trust with no explicit CA file or ignore flag. [Attended procedure](../operations/ATTENDED_DEMO_RUNBOOK.md) and [v1 proposals/security recommendations](V1_LOCAL_DEMO_ROADMAP.md) are prepared; owner decisions remain explicit. The sections below are immutable historical statements of their earlier scope, approvals and results, not current trust/production status.

# Final gate continuation ? 2026-12-12, Asia/Ho_Chi_Minh

**Task 13 final acceptance: NO-GO. Formal Task 14 entry and v1.0 release remain
prohibited.** This section governs current state; the earlier closure execution
record is retained below as history. Source HEAD remains
`0674a00463bc68a52055360f1da27d372c3b897c`; current edits are uncommitted and do not
inherit hosted CI acceptance for their new bytes.

## Completed technical work

- Owner approved demo CA/leaf rollover and selected application-specific CA files
  only. No Windows CurrentUser or LocalMachine store was changed. Launcher start/
  stop now honors explicit `application-files` mode and performs no trust-store
  operation. Normal Edge trust remains a separate pending acceptance boundary.
- Generated an encrypted RSA-3072 CA key (365-day CA) and 90-day RSA-3072 leaf,
  SHA-256 signatures, critical CA/basic/key constraints and localhost DNS/IP SANs.
  New signing key/passphrase have owner/SYSTEM-protected separate directories;
  the issuer is never runtime-mounted. This is still same-host custody.
- Verified key pair, CA self-signature/chain, hostname, IP SAN, validity and a staged
  actual HTTPS listener before activation. The old CA rejects the new leaf.
  Authenticated HTTPS passed viewer login, protected reads, cookie flags, CSRF
  denial, logout and revoked bearer checks with file-scoped CA verification.
- Actually rolled the proxy back to the preserved old chain, verified authenticated
  HTTPS, then activated/verified the new generation again. Original CA/leaf/key/
  launcher-state bytes are unchanged. Only the demo proxy was recreated; no DB
  restoration, schema change, JWT rotation or business functionality was introduced.
- New leaf expires **2027-03-12 02:26:40 UTC+7**; CA expires
  **2027-12-12 02:26:39 UTC+7**. Previous guarded rollback requires >24h old leaf
  validity, becoming unavailable by **2026-12-14 02:04:13 UTC+7**, or earlier if
  other old-chain/input checks fail. Expired rollback is not supported.
- Prepared an exact fingerprint-verified, reversible future CurrentUser procedure
  in [demo trust procedure](../operations/DEMO_CA_TRUST_PROCEDURE.md). It was NOT executed;
  LocalMachine modifications remain prohibited. No browser warnings were bypassed.
- Eight new CA-policy/no-Windows-store/signer-guard tests and all 27 operations tests pass.
  Staging initially failed on key-file ownership because the inherited image UID
  could not chown; the offline generation helper now uses explicit UID 0 with only
  CHOWN added, performs validation before ownership transfer, and the full final
  rollover passed. Failed staging generations remain protected and untrusted;
  their failures are not counted as acceptance.
- The legacy adjacent-key leaf signer now refuses the separate encrypted issuer
  layout before stopping ingress. A same-CA encrypted-issuer renewal procedure is
  prepared for the future 90-day leaf cycle; no automatic rotation was installed.
- Both pure closure test suites are now wired into the existing CI validation
  step. Workflow policy rejects omission of either suite; all **19** policy/fixture/
  release guards and actionlint pass locally. This does not claim a hosted run
  for the uncommitted workflow changes or bypass owner publication approval.

## Automatic scheduling observation ? scoped result

A separate uniquely named, finite time-triggered verification task executed the
existing encrypted backup job automatically at approximately **02:24:57** and
**02:27:58 UTC+7**, with both results exit 0. No Start-ScheduledTask call triggered
these runs. They used NEW protected state/work/encrypted storage with keep=7.
Both copied encrypted generations were independently decrypted/authenticated again.
Existing encrypted generations were also preserved in a protected snapshot, and
no existing archive was selected for pruning by the verification task.

This establishes two accelerated automatic triggers, **not two normal 03:00 daily
generations**. Daily job observation across two dates remains pending. The normal
03:00 backup, five-minute monitor and fifteen-minute watchdog remain installed;
current-user Interactive logon and available Docker are necessary. A powered-off,
asleep or logged-out computer cannot be certified to back up or deliver alerts.

A separate finite missed-trigger simulation was disabled before its due time and
enabled afterward without manual start. It has not established real offline/
logon catch-up; the initial trigger had no end boundary and an explicit future
end boundary was subsequently added. It remained unexecuted (Windows result
267011, task has not run), so this simulation is INCONCLUSIVE, not a catch-up PASS.
Treat StartWhenAvailable as a configured control, not proof of actual host-offline
recovery. An age-only synthetic fixture separately fired automatically at
**02:38:47 UTC+7**, exited 2 with BACKUP_LATE_OR_CLOCK_INVALID, and wrote the local
Windows warning successfully. This verifies the delayed-backup alert path, not
real host recovery. Definitions/results for all three temporary verification tasks
were archived privately, then those exact owned tasks were unregistered; the
three normal installed jobs remain unchanged. Final probe outcomes are retained.
Prior wrong-passphrase, ciphertext tampering, corruption/failure alerts and
retention rejection evidence remain reusable for unchanged implementations.

## Read-only disk protection inspection

Get-BitLockerVolume and manage-bde -status C: did not establish encryption status
under current access/platform conditions. The BitLocker service running is not
proof of encryption. Disk encryption and recovery-key custody remain UNVERIFIED.
No enablement, protector export/change, administrator elevation, sleep/power,
system-clock or machine-trust modification was performed.

## Historical security disposition and residual findings

The original historical scanner rule/path/report and referenced absent commit
remain unavailable; owner explicitly confirmed this. Current clean scans cannot
certify missing history. Potential categories requiring protected mapping are DB
credentials, JWT keys, TLS keys, backup recipient/signing key/passphrase, bootstrap/
user credentials or archived sessions; repository/registry tokens only if the owner
establishes their presence. These are possible categories, not confirmed exposures.
No unrelated credential was rotated or declared safe.

Specific D09 choices are recover original provenance; approve a protected inventory
and targeted credential response; or continue the release hold. Recommended
controls include no historical development credential reuse in future production,
context/storage exclusions, precise current/reachable-history scanning and explicit
revocation/rotation plans for any confirmed affected identity. Scope and credential
rotations still require the owner's security decision.

Fresh official advisory checks confirm Medium CVE-2023-49092/rsa 0.9.10 (API patched
0.10.0) and Low CVE-2025-47736/parser 0.13.0 (no patched version reported). Current
registry latest pnpm 12.29.0 still contains both versions in its reviewed upstream
Cargo.lock. No toolchain upgrade was applied and no new binary scan is claimed.
Source inventory does not prove executable linkage/reachability. D06A and D06B
separately propose supported remediation or explicitly time-bound owner acceptance
with build isolation, pinned inputs, no production secrets and full-stage scanning.
Neither finding was waived; High/Critical gates remain unchanged.

## Decisions, pending observation and external blockers

Each unresolved decision now has its own options, recommendation, complexity,
consequences, dependencies and release impact in docs/release/V1_RELEASE_DECISION_REGISTER.md:
supplier returns, customer returns, posted reversal, dated batches, accessibility,
Medium RSA risk, Low parser risk, capacity, RPO, RTO, historical-secret disposition
and baseline/data-loss acknowledgment. No business scope was silently excluded.

Pending observation/client acceptance: two normal daily generations, genuine
power/logon catch-up, human alert acknowledgment, ordinary Edge trust. Independently
blocked: replacement hardware/storage, physical offline media, separate custodian
and verified disk protection. Same-host restoration cannot close these gates.
No commit, push, external deployment, paid service, release or formal Task 14 work.

Final preservation checks match all **47 demo business fingerprints** under the
existing AUTH_% audit exclusion. Original encrypted generation files are still
present and byte-identical; protected preservation copies also match. No existing
data volume or backup was deleted by this continuation. Actual retention pruning
evidence is inherited from the earlier isolated verification; the preserve-all
instruction was respected for existing files in this phase.

Private evidence for this continuation is in the uniquely named final-gates
subdirectory under ignored backend/logs/task13-closure, plus the protected external
observation namespace. Public documents contain no keys, passwords, cookies,
private manifests or business rows.

---

## Historical prerequisite closure record ? preserved below

# Task 13 closure report

Date: 2026-12-12, Asia/Ho_Chi_Minh. **NO-GO for unconditional Task 13 final
acceptance and formal Task 14 entry.** Approved local prerequisite work has
produced verified improvements; mandatory physical recovery/custody and owner
decisions remain open. No Task 14, v1.0 release, commit, push or paid operation.

## Baseline and evidence reconciliation

Initial HEAD: `0674a00463bc68a52055360f1da27d372c3b897c`; working tree initially
clean. HEAD remains unchanged; closure edits are local/uncommitted.
GitHub API revalidated successful hosted run
[48605814651](https://github.com/nowaydeptrai/stockflow-wms/actions/runs/48605814651)
for that exact SHA. It passed backend/frontend/image/HTTPS/security/package steps.
Upload was skipped; protected release review is separate. It does not certify
the new uncommitted closure files.

The saved hosted summary contains **447 tests across 32 suites**, no failures,
errors or skips. Existing older local XML contains **441 across 31 suites**.
The sole suite difference is **OperationsTests, six tests**. This resolves the
count discrepancy without deleting reports, weakening tests or claiming a new
447-test run. Backend business code, dependencies and migrations are unchanged.

Both active frontend Dockerfiles use the existing checksum-pinned pnpm migration.
Independent comparison of the 26-row original CVE ledger against the preserved
actual builder scan finds **zero original CVE IDs remaining**. The complete
local seven-component audit and baseline hosted security stage passed with zero
High/Critical. The builder source inventory retains one different Medium and
one Low; these are assessed below, not waived. No fresh full image scan/build
was performed merely to restate unchanged toolchain evidence.

The old final acceptance/security/recovery/UI reports remain intact. README and
checkpoint status now point to this closure record; older CVE/remote-CI statements
must be read as historical. No historical fingerprints were changed to conceal
the new synthetic REC.3 development lineage or missing image attestations.

## Historical secret disposition

The referenced commit `119c685e4df7080385c41e44f9b5681e31da2d7e` is unavailable in
the local object database. Existing reports do not supply the original scanner
rule/path/report. Owner confirms the original evidence is unavailable.
Disposition: **UNRESOLVED PROVENANCE / OWNER SECURITY DECISION REQUIRED**.
Clean present/reachable-history scans cannot certify absent history. No owner
credential was rotated, printed, copied into a task, or declared uncompromised.
See D09 for evidence recovery, scoped credential response and acceptance options.
Exact reviewed public marker/library fixtures remain narrowly classified; they
are not path-wide secret exceptions or approval to ignore unknown key material.

## Approved TLS renewal

Actual configured certificate files were decoded, rather than relying solely on
documentation. Old leaf: December 13, 2026, 12:35:47 UTC+7. CA: December 17,
2026, 12:35:46 UTC+7. Initial PowerShell decoding used the base certificate type
without validity properties; a PEM-aware decoder supplied the verified dates.

With explicit owner approval, a new demo-only leaf was issued using the existing
CA. Chain, localhost hostname, DNS/IP SANs and >24h validity passed before
activation. A separate loopback HTTPS server presented the candidate successfully
under normal CA/hostname verification before configuration was changed. Only the
demo proxy was recreated. Post-activation served certificate hash matches the
staged candidate. Original certificate/key bytes and CA remain unchanged; the
previous configuration is retained privately for rollback. No trust store change.

New leaf: **2026-12-15 02:04:13 Asia/Ho_Chi_Minh**. CA still expires
**2026-12-17 12:35:46 Asia/Ho_Chi_Minh**. Renewed HTTPS checks passed anonymous
denial, viewer login, identity/products reads, missing-CSRF denial, logout and
revoked-bearer denial. This is affected authentication/read regression, not new
whole-system business acceptance.

## Encrypted backup and operational implementation

`deployment/operations_jobs.py` reuses existing guarded database backup, CMS
sign/encrypt/decrypt, storage ACL validation and monitoring. It adds:

- Exact dedicated demo project/container and certificate identity binding.
- Separate protected configuration, state, plaintext work and encrypted storage.
  Existing encrypted recovery key/passphrase are reused in separate protected
  directories; this is not independent physical custody.
- An exclusive file lock across dump, verify, seal, exclusive copy, authenticated
  decryption and retention. Crash locks require investigation, never auto-break.
- A lineage ledger; every registered generation is hash-checked and authenticated
  before retention. Only successfully registered generations in the new namespace
  are eligible for pruning. Unknown, corrupt or interrupted generations remain
  for investigation. Failure never invokes the older plaintext retention routine.
- Cleanup only of known new job scratch files after authenticated success. No
  historical backup is adopted/deleted. Failed plaintext/partial scratch is retained
  under ACLs for investigation; disk pressure is alerted. This is not secure erase.
- Snapshot-age, missing/corrupt backup, failed/stalled job, TLS leaf/CA expiry,
  unreadable TLS and low-disk alerts, plus existing health/resource/pool monitoring.
- Atomic latest records and bounded 100-result histories per job. Alert transitions
  write warning event **114** through the existing local `PowerShell` source in
  the `Windows PowerShell` log. No source registration/elevation or external sender.
  Event delivery failure is explicit and does not turn a failed job into success.

Three actual backup generations passed encryption, copied-envelope authentication
and retention, leaving two authenticated encrypted generations (the configured
minimum; default public template is seven). Actual wrong-passphrase and tampered
ciphertext tests rejected invalid input. The tamper test deliberately recomputed
the untrusted outer hash, so rejection exercises cryptographic authentication.
Twenty-seven offline orchestration tests cover retention failures, stale locks,
ownership/path/lineage guards, alerts and bounded history; these mocks are not
reported as cryptographic proof.

## Scheduler installation and observed behavior

Owner approved current-user installation after local verification. `whoami`
verified the actual account privately; host timezone is UTC+7 `SE Asia Standard
Time`. No password or key value is in the scheduled action: it references a
protected configuration path. Jobs use Interactive logon, Limited run level,
StartWhenAvailable, IgnoreNew and a one-hour execution bound; no elevated task.

| Owned task under `\StockFlowTask13\` | Cadence | Observed result |
|---|---|---|
| Demo Backup | Daily 03:00 UTC+7 | Scheduler-driven execution completed exit 0 |
| Demo Monitor | Every five minutes | Manual scheduler start and automatic trigger completed exit 0 |
| Demo Watchdog | Every fifteen minutes | Manual scheduler start and automatic trigger completed exit 0 |

A separate uniquely owned failure-probe task targeted a nonexistent synthetic
container identity. It exited **2**, recorded failure, generated Windows warning
event, and the watchdog detected BACKUP_JOB_FAILED. Only that newly created probe
task was unregistered afterward. Existing unrelated tasks were not changed.

Installation initially refused a valid proof because UTC/local DateTime arithmetic
produced a negative age; DateTimeOffset comparison corrected it. All three jobs
then registered successfully. Scheduler inspection was also corrected to compare
resolved account SIDs, because Windows normalizes the principal to a local account
name. The corrected inspection verifies all three owned tasks. A separate initial integration attempt used Compose
without derived topology fields; it failed before target writes and was corrected
to reuse the existing guarded validator. No failed attempt is counted as PASS.

**Not yet accepted:** two daily unattended generations, actual power-off/sleep/
logged-out missed-run recovery, and human alert acknowledgment. A computer that is
off cannot back up or alert. Interactive jobs require this user to be logged on;
Docker Desktop must be available. StartWhenAvailable is best-effort catch-up, not
an availability guarantee. No automatic Docker launch, wake/power setting, service
account or unattended credential storage was introduced. Local events are not
remote paging. Inspect the existing bounded Windows log and job histories.

Commands from the repository root:

```powershell
.\deployment\demo-jobs.ps1 -Mode Inspect
.\deployment\demo-jobs.ps1 -Mode Disable
.\deployment\demo-jobs.ps1 -Mode Uninstall
Get-WinEvent -FilterHashtable @{LogName='Windows PowerShell';Id=114} -MaxEvents 20
```

The lifecycle script refuses mismatched task descriptions/principals/actions and
does not overwrite existing task names. To install again, use the private config
and fresh local verification proof paths retained in the ignored closure instance
record; do not paste those file contents into public reports. Uninstall removes
only the three exact owned tasks; data, keys, evidence and the task folder remain.

## Same-host recovery and physical limitations

A new no-network PostgreSQL container and new labeled volume restored an
authenticated encrypted generation into a new quarantined database. **47
non-session tables matched**, excluding AUTH_% audit changes under the existing
policy; V42, table inventory, revoked sessions, runtime CONNECT quarantine,
validated constraints and valid indexes passed. Session/user security fields are
intentionally invalidated by existing recovery logic, not claimed byte-identical.
The new cluster is stopped and retained for review; no original DB/volume was
overwritten or deleted. This exercise does not include full application cutover,
replacement-host provisioning or complete incident RTO.

The source host remained available. Owner confirms **no independent computer,
removable media or separate key custodian exists**. Those gates stay BLOCKED.
Read-only BitLocker status could not be obtained without access/platform errors;
disk encryption and recovery-key custody remain UNVERIFIED. No disk setting was
changed and no administrator escalation was requested.

## Residual vulnerability assessment

Fresh GitHub advisory API checks corroborate:

| Finding | Current retained path/scope | Applicability and disposition |
|---|---|---|
| CVE-2023-49092, Medium, rsa 0.9.10 | pnpm upstream Cargo.lock source inventory; builder only | API reports affected <0.10.0, patched 0.10.0. Timing exploit requires observable private-key operations; linkage/use in precompiled pnpm not established. No forced lock edit or binary patch. D06 pending |
| CVE-2025-47736, Low, libsql-sqlite3-parser 0.13.0 | Same conservative native source inventory | API reports <=0.13.0, no patched version. Crafted input must reach affected parser; binary reachability unproven. Retained, not suppressed; D06 pending |

Sources: [RSA advisory](https://github.com/advisories/GHSA-c38w-74pg-36hr),
[parser advisory](https://github.com/advisories/GHSA-8m95-fffc-h4c5).
Neither appears in the static Nginx runtime. Build-only exposure still matters;
High/Critical gates remain unchanged. Historical scan cleanliness is not a future
advisory guarantee or clearance of old deployed image identities.

## pnpm documentation and preservation

Active development/deployment/CI instructions now reference pinned pnpm and frozen
installs. Historical Task 12 reports retain their original npm commands and are
explicitly historical; follow frontend/README.md for the current toolchain.
No dependency, application version, valuation, reservation or posting rule changed.
Exact .gitignore exceptions make only the three requested closure task documents
eligible; private task briefs, logs, envs, keys and backups remain excluded.

Private evidence is under `backend/logs/task13-closure/` and protected external
storage. It includes baseline/CVE reconciliation, certificate renewal, renewed
HTTPS checks, actual encrypted job results, scheduler failure probe, same-host
restore results and regression records. Public documents contain sanitized facts,
not private manifests, key bodies, credential values, raw logs or database rows.

Affected local verification: 27 new orchestration tests, 19 existing pure monitor
checks, 12 backend-diagnostics tests, 32 security-audit tests and three bootstrap
tests pass. Workflow/resource policy and PowerShell syntax/owned-task inspection
pass. Full application regressions remain inherited from exact-baseline CI; they
were not rerun for documentation and operations-only changes. A public-source
snapshot and full reachable-history Gitleaks review found only the unchanged exact
reviewed header-marker fixture, with zero unexpected findings. Raw evidence stays
private. Original final security, Task 13 acceptance, recovery and UI.5.R reports
are separately hash-checked for preservation.

## CA rotation plan — proposal only

1. Obtain separate approval for a new local CA and exact client trust scope. Do
   not change system-wide stores under the leaf-renewal approval.
2. Inventory current CA fingerprint, expiry, launcher-state pin, all affected
   clients and current certificate paths. Back up configuration/state and retain
   old CA/leaf/key generation in protected custody.
3. Generate a new protected CA and SAN-correct leaf in a NEW directory. Validate
   constraints, key usage, pair, chain, hostname/SAN and validity. Verify candidate
   HTTPS on a separate loopback port before activation.
4. With approval, add only the exact new CA to explicitly approved client stores
   (prefer CurrentUser for this demo). Record whether it preexisted. Keep old CA
   trust during the bounded overlap; never remove unrelated roots.
5. Update demo CA/leaf paths AND launcher CA hash/thumbprint state consistently;
   verify preflight and recreate only the demo proxy. Verify normal browser trust,
   served identity, login/refresh/logout, CSRF and reads with no TLS bypass.
6. On failure, restore old paths/state/proxy while the old chain remains valid;
   remove only newly added trust if recorded as added by this operation. If old
   CA expired, stop the demo and resolve forward; never change the clock or disable
   validation to create a rollback illusion.
7. After acceptance/overlap, remove only the recorded demo-added old CA trust and
   retain required recovery records. Test launcher start/stop trust behavior and
   update expiry monitoring. Reissue before new CA expiry; no automatic rollover
   is claimed. Database/JWT/backup identities remain separate.

## Final decision

Local technical remediation: **verified improvements with scoped limitations**.
Task 13 final acceptance: **NO-GO**. Task 14 entry: **NO-GO**. See the requirement
checklist in docs/release/TASK13_REMAINING_BLOCKERS.md and pending options in
V1_RELEASE_DECISION_REGISTER.md. Physical recovery/custody, security/product/
accessibility decisions, operational observation and review of new source remain
required. No mandatory item is marked complete merely because this report exists.
