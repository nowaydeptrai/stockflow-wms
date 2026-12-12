> Release workflow authorization update — 2026-12-12 (Asia/Saigon): the owner approved the verified windowless fix and authorized candidate preparation, README rewrite, final checks, release commits, normal Git push and exact-commit hosted CI verification. Publication is authorized only if existing security/release gates permit it; otherwise a clearly labeled pre-release requires policy permission. Earlier statements below withholding commit/push authorization are historical and superseded within this scope. D09 remains OPEN, Task 13 remains NO-GO, and no further remediation, feature/infrastructure expansion, credential rotation or spending is authorized.

# Approved roadmap revision — 2026-12-12

APPROVED: separate Local/Demo and Production Ready milestones; localhost synthetic/non-sensitive demo only, existing hardware, no real warehouse reliance/SLA, zero additional infrastructure spend. The eight production deferrals are recorded with ownership/limits/triggers in [docs/release/PRODUCTION_READINESS_BACKLOG.md](PRODUCTION_READINESS_BACKLOG.md), all DEFERRED / NOT VERIFIED.

APPROVED AND EXECUTED: exact verified public CA installation in CurrentUser Root after private-key protection/identity checks. No private key imported, LocalMachine change, certificate bypass or unrelated root removal. Normal Edge authenticated UI remains pending because browser/native automation access is unavailable.

APPROVED: local remediation, criteria/document amendments, review and affected verification. Not approved: formal Task 14, product implementation, publication, credential rotations, token revocation or any D09 historical-secret risk waiver. D06A and D06B were individually approved on 2026-12-12 as conditional Local/Demo-only risk acceptances, review 2026-12-19 and expiry 2027-01-11; no automatic extension or production acceptance. D01-D03 are preferred additions with [business-rule proposals](V1_LOCAL_DEMO_ROADMAP.md) awaiting review. D04 dated-batch and perishable inventory operations are explicitly EXCLUDED from v1.0.0 Local/Demo scope by owner approval on 2026-12-12; this is a product limitation, not completed functionality; D05 accessibility evidence/essential improvements remain. D10 local commit approval was received for parent 0674a00463bc68a52055360f1da27d372c3b897c and reviewed 35-file tree 5719ae74f0efe486b94b624a9c5df150a3978409, with message Prepare scoped Task 13 Local/Demo closure. Recording these decisions changes the tree, so updated candidate approval is required before commit. This is not final Task 13 acceptance or a repeat reset approval. APPROVED: the project owner designated themselves as attended operator and acknowledged the [procedure](../operations/ATTENDED_DEMO_RUNBOOK.md), including health/backup/warning/TLS checks and postponement on critical issues. This establishes no unattended/production SLA.

D01 supplier returns, D02 customer returns and D03 audited posted-document reversal are carried forward as proposed Task 14 priorities with business requirements and acceptance criteria in docs/release/V1_LOCAL_DEMO_ROADMAP.md; no implementation is authorized. D09 protected inventory/response planning is approved and prepared; D09 remains OPEN until appropriate security disposition, review by 2026-12-19 or before Task 13 acceptance, whichever is earlier. D06A/D06B separate conditional acceptances and controls are recorded in [owner security review](../security/TASK13_OWNER_SECURITY_DECISIONS.md); reopen immediately on applicable linkage/exploitability/dependency changes or relevant new evidence. Subsequent owner approval authorized three individual demo DB credential rotations, demo JWT rotation and existing demo refresh revocation; these completed with affected verification PASS. No development, TLS, backup-identity or unrelated credential mutation is authorized. The owner separately approved exact legacy CurrentUser root removal and manually confirmed Windows; identity/absence/current HTTPS/unrelated-root checks passed. Current CA/leaf and historical key/certificate files are preserved. D09 remains OPEN for residual application-password/development/dormant/recovery disposition; see [remediation report](../security/D09_DEMO_REMEDIATION_REPORT.md). No history rewrite. Ordinary Edge remains pending until the owner confirms every manual step.

Earlier statements below that independent resources block every local milestone, that CurrentUser trust is unapproved, or that D04 awaits selection are historical and superseded by the precise approvals above. Historical losses/exposure uncertainty remain disclosed.

# v1.0 release decision register

Date: 2026-12-12, Asia/Ho_Chi_Minh. Unresolved launch decisions below are **PENDING OWNER
DECISION**. Approved infrastructure choices are recorded separately. Recommendations are proposals, not accepted risks or business-scope
changes. Task 13 closure does not authorize Task 14 implementation or publication.
Cost bands are relative engineering estimates: S = procedure/assessment, M =
cross-layer bounded feature, L = substantial domain/schema/UI/security/testing.
They are not quotations or calendar commitments. Additional infrastructure spend
must remain 0 VND; existing equipment availability is a separate constraint.

| ID / requirement | Options | Recommended decision | Implementation cost | Operational consequences / release impact |
|---|---|---|---|---|
| D01 Supplier returns | Implement source-linked returns with approved valuation/fulfillment rules; approve a restricted operational exception for genuinely nonroutine returns; defer operational launch | Establish whether routine returns are required. If yes, approve dedicated implementation; otherwise review and sign a narrow exception with receiving/quarantine, external accounting, evidence and escalation ownership | L for implementation; S/M for exception procedure and rehearsal | Generic adjustments cannot impersonate return fulfillment. No unconditional v1 exclusion; release blocked until decision and required evidence |
| D02 Customer returns | Dedicated inspection/source/cost-basis return workflow; approved exceptional external process; defer operational launch | Same conditional approach as D01, with explicit original-sale/cost ownership and inspection policy | L; S/M for restricted procedure | Returned physical goods must not silently become sellable stock or alter sales fulfillment. Separate sign-off required |
| D03 Posted-document reversal | Dedicated compensating postings with document/valuation/reservation/fulfillment links; approved restriction and escalation; defer launch | Implement if routine corrections require reversal; otherwise approve an audited restriction before launch | L; S/M procedure | No editing/deleting completed documents and no adjustment-as-reversal shortcut. Unresolved launch dependency |
| D04 Dated-batch inventory operations | Define business timezone/cutoff, expiry eligibility, removal/release and allocation policy and implement; approve non-dated-stock-only launch; defer launch for perishable use | If perishable inventory is required, approve policy and dedicated implementation. Otherwise explicitly approve a bounded non-dated operational scope | M/L; S for scope approval/training | Expiry metadata/reporting already exists; new dated-batch posting/allocation fails closed. Do not advertise complete perishable-stock operations |
| D05 Accessibility timing | Accessible warning/extension/recovery design preserving freshness; substantiate an applicable essential-timing exception; restrict release claims while remediating | Approve a focused accessibility design/assessment. Preserve movement/version checks and obtain actual manual observations | M; S/M assessment | Five-minute observation and fifteen-minute handoff exceptions are unproven. Risk acceptance alone cannot establish WCAG conformance. Business/security timing changes need explicit approval |
| D06 Residual toolchain risk | Supported pnpm/native-tool update and full verification; time-bound acceptance of assessed Medium/Low findings; hold release | Review applicability and either approve a time-bound acceptance with owner/review date or require supported remediation. No forced Cargo.lock/binary edits | S assessment; M upstream migration/verification | RSA timing and parser findings are conservative build-source inventory; executable reachability is unproven, not disproven. Runtime absence does not equal waiver |
| D07 Capacity | Approve measured workload/SLO on existing host; reduce approved workload; defer operational launch | Specify users/concurrency, data size, transaction/report mix, latency/error targets and headroom before qualification | S planning; M load qualification/optimization | Existing small warm samples establish no production SLA. Reserve at least 2 GiB, preferably 4 GiB headroom, subject to measurement; do not buy hardware implicitly |
| D08 RPO | Provisional <=24h; tighter backup/WAL/PITR target; demonstration-only availability | Use 24h as planning only pending freshness/off-host evidence and owner approval | S agreement; M/L tighter recovery design | Nightly 03:00 backup cannot promise <=24h loss while host is offline; independent-copy RPO remains unestablished |
| D11 RTO | Provisional 2h full incident; tighter target with available standby; demo best effort | Use 2h as planning only until complete independent-host rehearsal | S agreement; M/L rehearsal/design | Includes operator, media/key retrieval, host and cutover; old 60-minute planning number is not a guarantee |
| D09 Historical secret provenance | Supply original sanitized evidence; obtain independent security disposition of uncertainty and scoped credential response; continue release hold | Maintain unresolved status while evidence is unavailable. Owner/security must decide compensating response, including whether to authorize rotations | S/M investigation/controlled rotations | Owner confirms original evidence unavailable. Unknown exposure cannot be certified absent. No credential was rotated on inference; no blanket secret waiver |
| D10 Historical artifacts/new data lineage | Accept a newly verified current release baseline while preserving historical gaps; recover exact missing attestations if a real source appears | Explicitly acknowledge the new synthetic REC.3 lineage and use new artifact identities for future acceptance | S baseline/sign-off; recovery cost unknown | Original owner data remains lost/unrecovered; ten historical attestations remain missing. Rebuilds cannot be called exact historical recovery |

## Decisions and approvals already received for this closure

- Reversible current-user limited-privilege demo jobs, backup daily 03:00 UTC+7,
  missed-run recovery settings and no overlapping backup executions.
- Docker Desktop launch, acknowledging restart-policy containers may resume.
- Demo TLS leaf renewal using the existing CA; retain previous generation and
  verify before activation. Subsequently, demo CA/leaf rotation was approved and
  executed with application-specific CA files ONLY. Windows CurrentUser/LocalMachine
  changes were explicitly declined for now. Normal Edge trust remains pending;
  the prepared reversible CurrentUser procedure must not be executed without new approval.
- No independent computer/media/custodian is available. Keep those requirements
  BLOCKED; same-host VM/cluster tests do not satisfy them. No paid procurement.
- Historical secret evidence is unavailable. This is an evidence statement, not
  approval to waive risk, rotate credentials, rewrite history or release.

For each pending decision record: selected option, accountable business/security
owner, date, scope, controls, evidence, residual risk, review/expiry date and
release impact. Do not convert a recommendation into approval automatically.

## Individual owner decisions — controlling detail

The initial table remains a summary. These records add explicit dependencies and
separate RPO/RTO and the two residual security findings. Complexity is relative
engineering effort; zero-cost infrastructure does not mean zero engineering work.
No option below has been selected on the owner's behalf.

### D01 — Supplier returns

- **Options:** A: implement source-linked return documents and costing; B: approve
  a narrowly restricted external exception procedure for genuinely nonroutine
  returns; C: hold operational launch.
- **Recommendation:** approve A if supplier returns occur routinely. Consider B
  only after the business owner confirms frequency, receiving/quarantine controls,
  external accounting responsibilities and reconciliation evidence. Until then C.
- **Complexity:** A large (schema, services, UI, valuation/fulfillment, RBAC,
  concurrency and replay); B small/medium (procedure, training, witnessed rehearsal).
- **Consequences:** physical custody and supplier liability cannot silently change
  inventory or purchase fulfillment. An ordinary adjustment is not a return.
- **Dependencies:** procurement/accounting owner; original receipt/line and cost
  evidence; approved quantity/valuation policy and separate implementation scope.
- **Release impact:** unresolved v1 launch gate; neither A nor B is implicitly approved.

### D02 — Customer returns

- **Options:** A: implement original-sale-linked inspection and return posting;
  B: approved exceptional external procedure; C: hold operational launch.
- **Recommendation:** A when returns are routine; otherwise assess B with explicit
  quarantine, inspection, source ownership and financial reconciliation before approval.
- **Complexity:** A large; B small/medium, including operations/security rehearsal.
- **Consequences:** returned goods must not become saleable automatically; original
  sales price is not automatically the correct historical inventory cost basis.
- **Dependencies:** sales/accounting/warehouse owners, original issue evidence,
  inspection/disposition policy, costing and fulfillment rules.
- **Release impact:** unresolved launch gate independently of supplier returns.

### D03 — Posted-document reversal

- **Options:** A: implement linked compensating documents and economic effects;
  B: approve a posted-document immutability restriction with escalation and audited
  exceptional correction; C: defer operational launch.
- **Recommendation:** A if routine operator mistakes require reversal. B requires
  a demonstrated lawful business correction procedure and accountable reviewer;
  do not represent stock adjustments as document reversals.
- **Complexity:** A large; B small/medium.
- **Consequences:** reservation, fulfillment, valuation and audit links must remain
  correct. Editing/deleting completed history is not an option.
- **Dependencies:** approved compensation/cost basis, maker-checker rules,
  cross-document ownership, exact replay and partial-fulfillment semantics.
- **Release impact:** unresolved launch condition; no new functionality authorized.

### D04 — Dated-batch operations

- **Options:** A: approve and implement operational expiry/eligibility rules;
  B: explicitly approve non-dated inventory operations only; C: hold perishable use.
- **Recommendation:** A if the launch handles perishables. Otherwise ask the
  business owner to approve B; metadata/reporting alone does not support that workflow.
- **Complexity:** A medium/large; B small for scope, training and clear limitations.
- **Consequences:** current dated-batch posting/allocation fails closed. Define
  legitimate release/removal paths without accidentally enabling expired allocation.
- **Dependencies:** business timezone, inclusive/exclusive cutoff, near-expiry,
  removal/quarantine policy and FEFO decision; separate implementation approval.
- **Release impact:** perishable operational launch blocked until decision/evidence.

### D05 — Accessibility and timing

- **Options:** A: accessible warning/extension/re-entry design preserving freshness
  and authorization; B: substantiate applicable essential/real-time exceptions;
  C: explicitly restrict release/conformance claims while remediation remains open.
- **Recommendation:** A plus actual manual assessment; assess each five-minute
  observation and fifteen-minute handoff separately. Use B only with evidence that
  extending the limit invalidates the activity, not a generic security assertion.
- **Complexity:** medium for design/backend/frontend regression; small/medium for
  supported exception analysis and assistive-technology observations.
- **Consequences:** stale movements/versions and expired authorization must still
  fail safely. Risk acceptance is not WCAG conformance evidence.
- **Dependencies:** business/security timing owners, screen-reader/native zoom/
  contrast observations and authorized scope for any timing behavior change.
- **Release impact:** unqualified accessibility acceptance remains blocked.

### D06A — Medium RSA source-inventory finding

- **Options:** A: supported native toolchain update proven fixed in actual binaries
  and scans; B: explicitly accept the assessed build-only uncertainty for at most
  30 days with a security owner/review date; C: retain release hold.
- **Recommendation:** A when supported. If operational release is otherwise ready,
  present B for security-owner approval; C remains the current unaccepted state.
- **Complexity:** small assessment; medium migration/verification; no forced crate fork.
- **Consequences:** CVE-2023-49092/rsa 0.9.10 requires observable private-key RSA
  operations; pnpm executable linkage/reachability is unproven. Runtime absence
  does not certify no build exposure. Advisory API reports patch 0.10.0.
- **Compensating controls:** integrity-pinned official tool distribution, frozen
  application graph, reviewed build inputs, no production credentials/signing
  service in builders, isolated CI and complete native/build/runtime scans. Any
  applicable High/Critical finding blocks regardless of a Medium acceptance.
- **Dependencies:** security owner, latest supported binary/source inventory and
  fresh candidate scans when the toolchain changes. pnpm 12.29.0's reviewed source
  lock still contains rsa 0.9.10; a version bump alone is not remediation.
- **Release impact:** explicit acceptance or supported verified remediation required.

### D06B — Low parser source-inventory finding

- **Options:** A: supported upstream fix and verified update; B: separately approve
  time-bound tracking/acceptance (at most 30 days); C: retain release hold.
- **Recommendation:** retain transparent tracking and propose B only for explicit
  security-owner decision; do not suppress the source inventory.
- **Complexity:** small assessment; medium supported update when available.
- **Consequences:** CVE-2025-47736/libsql-sqlite3-parser 0.13.0 has no patched version
  in the queried advisory. Crafted input must reach the parser; native linkage
  is unproven. A lockfile edit cannot fix a precompiled executable.
- **Compensating controls:** D06A build isolation/input integrity controls, no
  application database or owner secrets available to the builder, upstream review
  and unchanged complete scanning. This is not a claim the parser is unreachable.
- **Dependencies:** named security owner and supported upstream fix. The reviewed
  pnpm 12.29.0 lock retains parser 0.13.0; no update was installed.
- **Release impact:** separate disposition required; original 26 CVEs remain remediated.

### D07 — Production capacity

- **Options:** A: qualify an agreed workload/SLO on existing hardware; B: reduce
  supported users/data/report concurrency; C: demonstration-only availability.
- **Recommendation:** A before operational launch. Owner supplies peak concurrent
  operators, document/report mix, data horizon, acceptable latency/error rate and
  host headroom. Use B only as an explicitly tested supported limit.
- **Complexity:** small target definition, medium load qualification, potentially
  large optimization if targets exceed existing hardware. No purchase is authorized.
- **Consequences:** broad dashboard evidence is roughly 5 s median/5.18 s P95;
  small warm demo results cannot replace realistic load evidence or a production SLA.
- **Dependencies:** intended host, representative synthetic volume, workload/SLO
  approval, monitoring and failure/recovery budget.
- **Release impact:** operational capacity remains unqualified until targets pass.

### D08 — Recovery point objective (RPO)

- **Options:** A: provisional <=24 h while successful source snapshots stay fresh;
  B: tighter backups and/or separately designed WAL/PITR; C: demo best-effort only.
- **Recommendation:** A as a planning target, not a guarantee; specify acceptable
  loss during host-offline periods and future off-host copy frequency separately.
- **Complexity:** small agreement; medium scheduling/storage qualification; large
  WAL/PITR design if selected.
- **Consequences:** an off computer cannot meet a nightly-backup freshness promise.
  Encryption completion time is not the snapshot time. Off-host RPO is currently
  unestablished because independent media/storage is unavailable.
- **Dependencies:** powered/logged-on runtime, Docker, observed daily jobs, alerts,
  retention, owner response and independent custody.
- **Release impact:** owner target and evidence pending; two accelerated triggers
  do not establish two days of nightly backup availability.

### D11 — Recovery time objective (RTO)

- **Options:** A: provisional two-hour full incident target; B: tighter target with
  approved available standby resources; C: demo recovery without operational SLA.
- **Recommendation:** A for planning only until independent-host rehearsal and
  operator/media/key retrieval are measured end to end.
- **Complexity:** small agreement; medium/large complete rehearsal; unavailable
  hardware/custody are external blockers, not engineering estimates.
- **Consequences:** timing a same-host import does not measure incident diagnosis,
  replacement-host preparation, trust/key retrieval, reconciliation or cutover.
- **Dependencies:** independent host, offline archive/key custody, named operator,
  approved recovery/cutover and validation procedures.
- **Release impact:** mandatory operational recovery acceptance remains blocked.

### D09 — Historical-secret security disposition

- **Options:** A: recover sanitized original evidence; B: approve a scoped response
  inventory and targeted credential actions where exposure cannot be excluded;
  C: hold release with unresolved provenance. No history rewrite or blanket waiver.
- **Recommendation:** original evidence is unavailable, so retain C and prepare B
  for a named security owner. Authorize rotations individually after mapping actual
  credential dependencies; no unrelated credential rotation is implied.
- **Complexity:** small/medium investigation and change planning; rotation impact
  depends on credential category and session/backup compatibility.
- **Potential categories, not confirmed exposures:** development/demo database
  passwords; JWT signing keys; TLS CA/leaf keys; backup recipient/signing key and
  passphrase; bootstrap/user credentials or archived sessions; repository/registry
  tokens only if the owner establishes they were present. Missing path/rule means
  no category can be certified affected or excluded from the original finding.
- **Compensating controls:** current/index-eligible and reachable-history scans,
  exact fixture classification only, protected storage/context exclusion, no new
  production reuse of historical development credentials, controlled deployment
  provisioning, and explicit revocation/rotation planning for confirmed exposure.
- **Dependencies:** security owner, protected inventory and affected systems/custody.
  Never paste secret values into this register or chat.
- **Release impact:** provenance remains unresolved; owner disposition and required
  targeted response evidence are mandatory before security acceptance.

### D10 — New baseline and historical losses

- **Options:** A: explicitly acknowledge the new verified source/data/artifact
  baseline while preserving loss/provenance disclosures; B: recover genuine missing
  artifacts/data if an authenticated source appears; C: defer acceptance.
- **Recommendation:** A for future candidate identity, without claiming original
  owner-data recovery or reconstructing missing attestations.
- **Approval boundary:** the earlier REC.3 clean-development reset was already
  authorized. No repeat reset approval is requested; this decision concerns final
  release-candidate identity and disposition of remaining historical provenance gaps.
- **Complexity:** small evidence/sign-off; authentic recovery cost unknown.
- **Consequences:** REC.3 is a new synthetic lineage. Rebuilds cannot become exact
  historical images and hashes cannot reconstruct missing business rows.
- **Dependencies:** owner acknowledgment, exact current candidate manifests and
  continued preservation of historical reports and available resources.
- **Release impact:** a current verified baseline needs explicit acceptance; it
  does not waive independent recovery or historical-secret findings.
