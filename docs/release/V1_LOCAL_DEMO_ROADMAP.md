# v1.0.0 Local/Demo roadmap and decision proposals

Approved boundary: localhost, synthetic/non-sensitive data, existing hardware, no real operational reliance, no production SLA, zero additional infrastructure spend. Production requirements remain in their [deferred backlog](PRODUCTION_READINESS_BACKLOG.md). This document proposes business rules; it authorizes no product implementation or formal Task 14.

## Sequence

1. Finish scoped Task 13: trust/browser acceptance, healthy attended backup/monitoring, current source review, individual security dispositions and exact candidate evidence. Reuse unchanged backend, toolchain, restore, workflow and UI evidence.
2. Obtain scoped Task 13 acceptance, then separate Task 14 authorization with approved business rules below. No automatic transition.
3. Implement selected functional work in bounded increments: supplier returns, customer returns, then type-specific audited reversals after dependency semantics are agreed. Maintain idempotency, maker/checker separation, warehouse scope, financial redaction and concurrency controls.
4. Complete essential keyboard/focus/error/status accessibility work alongside affected screens. Test manual screen-reader/native zoom/contrast where available. Timing-extension/exception design must preserve freshness and authorization and needs its own approval. No WCAG conformance claim from automated checks alone.
5. Assemble an exact new candidate manifest and run changed-domain regressions plus representative trusted-browser journeys, backup compatibility and complete mandatory security gates. Reuse historical results only for unchanged scope. Owner accepts v1.0.0 Local/Demo Ready separately from publication or Production Ready.

## D01 Supplier returns — proposal, not approved rules

Recommend dedicated original-receipt-line-linked return documents with draft, submitted, independently approved and posted states. No posted history edits. Decide first: eligible receipt states, partial/multiple returns, cross-period policy, quantities already consumed/reserved, supplier acknowledgment and accounting outside the WMS. Proposed first scope uses base-unit quantities at existing decimal precision, same warehouse and source-linked cost, without negative available stock; do not add an adjustment-as-return shortcut.

Acceptance must include a reviewed rule for historical receipt-cost attribution and downstream fulfillment/liability effects; exact returnable quantity limits across concurrent claims; authorized warehouse/role discovery; maker/checker denial; no negative availability; all-or-nothing posting; same-key exact replay; changed-payload rejection; multiple/partial returns; audit linkage; financial redaction; backup/restore compatibility. Reserve/lot selection and receiving inspection policy require explicit business decisions. Complexity: large cross-layer change, not infrastructure spending.

## D02 Customer returns — proposal, not approved rules

Recommend original-issue-line-linked inspection/return documents. Decide first: physical receipt versus saleable acceptance, quarantine/reject/scrap paths, quantities already returned, missing original issue evidence, original issue-cost recovery, refunds/credit notes and sales fulfillment policy. Proposed first scope requires authentic issue provenance; never value inventory automatically at sales price or automatically make received goods saleable.

Acceptance: separate custody/inspection and approved inventory effects; exact original cost policy; concurrent duplicate/over-return rejection; scoped RBAC and independent approval; atomic movements and valuation; source/return audit links; exact replay and mismatched retry rejection; rejected goods never inflate saleable availability; financial redaction and restored-state integrity. Refund accounting remains out of WMS scope unless explicitly included. Complexity: large.

## D03 Posted-document reversal — proposal, not approved rules

Recommend immutable, type-specific linked compensating documents with reason, reviewer and bidirectional audit links. Decide eligible document types, full versus partial reversal, period boundaries, dependent fulfillment/returns/reservations, costing and permissible correction chains. Prefer full-document reversal first, only for explicitly selected types and only when dependency checks pass. A generic negative-stock adjustment is not a document reversal.

Acceptance: no update/delete of original postings; atomic compensation of every approved quantity/value/fulfillment effect; dependency conflicts fail closed; double/concurrent reversal prevention; independent approval; exact replay, mismatched retry rejection and rollback on failure; complete audit/export links; authorization and financial redaction; no revival of expired/revoked allocations. A return and a reversal must never compensate the same source quantity twice. Complexity: large; sequencing depends on D01/D02 semantics.

## Draft Task 14 business requirements and acceptance matrix

These are review inputs, not approved implementation criteria. Before development the owner must select cost basis, document eligibility, supported return/reversal types, quantity precision/rounding, period policy, inspection/quarantine ownership and downstream fulfillment effects. Estimates remain large cross-layer product work, with zero additional infrastructure spend.

| ID | Business requirement | Draft acceptance criterion |
|---|---|---|
| SR-01 | Supplier return references authentic posted receipt lines and approved warehouse/supplier identity | Reject missing/foreign/ineligible source lines and warehouse scope denial; never create an unlinked adjustment-as-return |
| SR-02 | Cumulative returned quantity cannot exceed approved returnable source quantity or available stock | Given eligible quantity 10, concurrent new claims of 6 and 6 cannot both post; stale eligibility fails atomically and total committed returns stay within the reviewed limit |
| SR-03 | Quantity, cost and procurement effects follow one approved policy | Approved decimal-cost fixtures reconcile movements, valuation, source links and explicitly chosen fulfillment/liability effects without silent rounding, negative availability or partial commits |
| SR-04 | Independent approval, replay and audit are mandatory | Maker cannot approve own return; exact posting replay has one economic effect; altered payload conflicts; permissions/financial redaction apply to list/detail/export; restore retains links |
| CR-01 | Customer return references authentic original issue evidence | Reject foreign/ineligible/over-returned issue quantities; missing provenance does not fall back to sales-price valuation |
| CR-02 | Physical receipt, inspection and saleable acceptance are explicit | Quarantined/rejected goods do not enter saleable availability; only the approved disposition creates its defined quantity/value effects, with independent approval and complete actor/reason evidence |
| CR-03 | Approved issue-cost recovery and sales effects remain consistent | Selected full/partial/multiple-return fixtures reconcile exact cost and source quantity, including concurrent return/reversal attempts; credit/refund accounting is excluded unless separately specified |
| CR-04 | Posting is atomic and safe to retry | Same-key retry returns the committed result; changed payload is rejected; simulated failure leaves no partial movement/value/fulfillment effect; scope and financial-denial tests pass |
| RV-01 | Original postings remain immutable | Reversal creates approved linked compensation with reason/reviewer and bidirectional audit; original documents/movements are never edited or deleted |
| RV-02 | Eligibility and dependency rules are type-specific | Reject unsupported types, dependent fulfillment/returns/reservations or closed-period cases unless an explicit approved compensation rule exists; no generic negative adjustment substitute |
| RV-03 | Compensation happens once under concurrency | Concurrent reversal/return claims cannot double-compensate the same economic effect; exact replay is stable and mismatched retry conflicts; failure rolls back the whole compensation |
| RV-04 | Quantity/value/fulfillment and security invariants survive | Reviewed fixtures reconcile every selected effect, preserve maker/checker and warehouse scope, do not revive expired/revoked allocations, retain audit/export links and pass backup/restore verification |

Across D01-D03: affected screens must support keyboard operation, focus restoration and understandable announced errors/recovery states. Actual manual observations are required for accessibility claims. No WCAG conformance or new timing behavior is accepted by these draft criteria.

## Approved D04 limitation and essential accessibility

**APPROVED PRODUCT EXCLUSION - 2026-12-12:** dated-batch and perishable inventory operations are excluded from v1.0.0 Local/Demo Ready. The supported demonstration is non-dated inventory only. This is a scope limitation, not implementation or verification of expiry/eligibility/cutoff/FEFO workflows. Preserve existing fail-closed behavior and label metadata/reporting accurately. Revisit only on a separately approved product request; do not advertise complete perishable-stock operations.

For accessibility, prioritize keyboard-complete navigation, visible focus and dialog focus restoration, announced errors/loading/recovery states, readable reflow and accessible session warnings. Reuse UI5R evidence for unchanged components. Record actual manual observations and known timing gaps. Any five-minute/fifteen-minute timing change requires approved security/business semantics; owner risk acceptance is not WCAG evidence.

## Security recommendations and current owner dispositions

- **D09:** inventory/scoped response planning APPROVED and prepared; security disposition remains OPEN. Original path/rule/commit evidence is unavailable; do not call current scans proof of historical safety. Actual current credential dependencies and targeted recommendations are in protected storage. Any rotation or revocation needs individual compatibility/custody review and explicit approval. Review by 2026-12-19 or before Task 13 acceptance, whichever earlier; no historical-secret waiver.
- **D06A:** owner APPROVED conditional Local/Demo-only acceptance of CVE-2023-49092/rsa 0.9.10 on 2026-12-12, review 2026-12-19 and expiry 2027-01-11. Pinned/frozen inputs, isolated secret-free builders, complete scans and unchanged High/Critical gates remain mandatory. Reopen immediately on executable linkage, exploitability, dependency changes or relevant evidence; no automatic extension or production acceptance. Prefer supported verified remediation when available; reachability remains unproven, not disproven.
- **D06B:** owner separately APPROVED conditional Local/Demo-only acceptance of CVE-2025-47736/libsql-sqlite3-parser 0.13.0 with the same controls, review 2026-12-19 and expiry 2027-01-11. Track supported remediation and reopen immediately on relevant evidence. No automatic extension or production acceptance; retain the finding/inventory. The retained advisory reported no patched version; a lock edit cannot repair a precompiled binary.

D01-D03 are owner-confirmed proposed Task 14 priorities, not authorization to implement. The [individual owner decision review](../security/TASK13_OWNER_SECURITY_DECISIONS.md) records exact applicability, impact, options and separate proposed review/expiry dates for D09, D06A and D06B. Current owner approvals and D09 open status control over the proposal wording above. Each decision needs selected option, accountable owner, date, scope, evidence, controls, residual risk, review/expiry and release impact. D10 must acknowledge the exact new candidate/REC.3 synthetic lineage and ten missing historical attestations; it does not request another reset or claim lost owner-data recovery.

## Candidate policy

HEAD is `0674a00463bc68a52055360f1da27d372c3b897c`; hosted run 48605814651 applies only to that SHA. Current local changes form a new uncommitted candidate identified by the final SHA-256 inventory of tracked and nonignored untracked source files. The private verification manifest records exact tool/check results and inherited evidence. Existing runtime image IDs remain distinct from changed source/tooling; no rebuild/redeploy is implied. A later source change invalidates the corresponding candidate digest and requires affected verification.
