# Purchasing foundation design

This is the Phase 7.0 proposal for the existing modular monolith. Purchasing owns the order and fulfillment rules. Receiving owns receipt drafts, admission, posting orchestration and document replay. Inventory owns balances, valuation, movements and line evidence. Catalog, Warehouse, Security and System retain ownership of master data, access, audit and numbering. Use existing four document entities, application services and explicit DTOs over scoped repositories. Implementation is phase-gated. The approval instruction separately authorizes Phase 7.1 after Phase 7.0 PASS.

## Existing schema and demonstrated gaps

| Baseline evidence | Existing integrity | Gap for the proposed workflow |
| --- | --- | --- |
| V5 and PurchaseOrder | Unique code, supplier, expected delivery, note, status, actor/timestamps and inherited JPA version. Unique (id, supplier_id) backs receipt ownership. | No destination warehouse or warehouse query key. No explicitly defined order date or money currency. Creation time can serve as the initial order date under the proposed policy. Lifecycle actor/time/reason must be captured by audit. |
| V5 and PurchaseOrderItem | Stable line ID, product, header, positive finite quantity and finite nonnegative cost at numeric(20,6). Composite (id, purchase_order_id, product_id) already supports source integrity. | No order unit, base unit, conversion ID/version/direction/factor, authoritative ordered base quantity or explicit historical price basis. Zero cost is schema-legal. No separate line version is needed if every line mutation advances the header version. |
| V6 and GoodsReceipt | Unique code, version, receipt time, warehouse and supplier. Optional order FK and composite supplier match when linked. | PO link is nullable. No composite relationship to PO destination warehouse because the PO has none. No durable operation identity, request fingerprint or original document result. Existing receipt time does not establish posting actor or operation identity. |
| V6 and GoodsReceiptItem | Composite receipt/warehouse, location/warehouse, batch/product, receipt/order and order line/order/product relationships. PO and PO-line IDs are paired. Generated has_batch and FK to product tracking enforce batch presence. | Both source IDs can be NULL even when the header has an order, because nullable composite FKs use MATCH SIMPLE. Quantity is currently the canonical quantity the engine verifies, cost currently the stored base-unit cost. Entered receipt unit/quantity and pre-post conversion approval are absent. Zero cost remains legal in schema. Stock movements reference the source polymorphically, without a receipt-line FK. V26 evidence supplies the posted conversion and cost history once a movement exists. |
| V12 lifecycle and shared BusinessDocument / DocumentStatus | Mandatory DRAFT insertion and guarded state progression. Completed headers and lines are immutable. Line writes lock old/new parents in ID order. | Trigger allows same-status rewrites and deletion of non-completed headers, edits to lines under pending/confirmed/cancelled parents and cancellation of a confirmed order regardless of fulfillment. It permits completion by status transition without testing posting evidence or fulfillment. Shared trigger changes would affect other modules. |
| Repository and coordination | PurchaseOrderRepository has CRUD and findByCode. The receipt entities are mapped and StockPostingRepository reads/locks persisted source rows via JDBC. ProductRepository checks historical references. WarehouseRepository and LocationRepository block deactivation on open receipt dependencies. | No dedicated scoped document paging, purchase-line persistence interface, receipt application repository, order fulfillment query or PO dependency in warehouse checks. Supplier and product lifecycle behavior needs explicit coordination with the approved open-document policy. |
| V11 and DocumentSequence | Atomic next_document_number(type, year) UPSERT keyed by the unique (document_type, sequence_year). Code uniqueness is already enforced on each document table. Integration tests exercise concurrent receipt numbers and year reset. | No purchasing allocator service or approved format/year service. V11 has no warehouse allocation dimension. Existing codes must be profiled for collision before rollout. |

V1–V4 supply auth, master data and stock constraints. V7–V10 supply unrelated document types. V13–V24 supply security/session/warehouse grants and master-data lifecycle, price and version changes. V25 protects batch history. V26–V27 protect valuation and immutable stock posting/reservation evidence. The gaps above describe the proposed purchasing workflow against V27. They require later constraints and workflow tests because no operative purchasing HTTP workflow exists at the baseline.

## Business decision register

Task 6 and explicit Task 7 constraints already settle these requirements. Only successful posting changes stock. Posting and document effects must share one transaction. Use configured single inventory currency (VND default), strictly positive base-unit cost, immutable posted ledger and evidence, active scoped stock mutations, and existing valuation and conversion arithmetic. Preserve batch identity and dates. Operational expiry, near-expiry, FEFO, unapproved reversals and legacy valuation reconstruction stay deferred. The receipt source must be server-derived.

The following decisions are approved, including the amendments and prerequisites recorded for each policy.

### P1 — Destination Warehouse and Receipt Ownership

APPROVED AS PROPOSED.

- One destination warehouse per purchase order.
- Warehouse and supplier are frozen at submission.
- Draft warehouse changes require authorization for both the previous and new warehouses.
- Linked receipts inherit supplier and warehouse from the purchase order.
- Every supported receipt line references one stable purchase order line.
- Exclude standalone receipts.
- Exclude cross-warehouse receipts.
- Enforce source document and source line ownership.

### P2 — Partial Receipts and Zero Over-receipt

APPROVED AS PROPOSED.

- Allow partial receipts.
- Allow multiple posted receipts per purchase order.
- Zero over-receipt tolerance.
- Draft receipts do not reserve outstanding quantity.
- Allow duplicate product lines with independent stable identities, prices, and unit terms.
- Allow one purchase order line to be split across multiple receipt lines.
- Aggregate all receipt-line splits before checking outstanding quantity.
- Only committed successful receipt postings contribute to fulfillment.
- Lock the relevant purchase order and recheck committed fulfillment before posting.
- Do not introduce independently editable received quantities.
- Do not provide over-receipt override permissions.

### P3 — Draft Editing, Submission and Approval

APPROVED AS PROPOSED.

Reuse the existing lifecycle:

DRAFT → PENDING_APPROVAL → CONFIRMED

- Draft-only editing.
- Use existing document UPDATE authority for submission.
- Use existing document APPROVE authority for approval.
- Permit the same actor to submit and approve when that actor holds both required permissions.
- Separation of duties is not mandatory in the current scope.
- Record the submission and approval actors separately in audit history.
- Freeze supplier, warehouse, price terms and conversion snapshots at submission.
- Advance the document optimistic version on every successful draft modification, including line-only modifications.
- Correct rejected pending documents through cancellation and replacement.
- Defer amendment and reopening workflows.
- No stock effects during draft editing, submission or approval.

### P4 — Cancellation and Partially Fulfilled Orders

APPROVED WITH AMENDMENTS.

Approve:

- Purchase order cancellation from eligible draft, pending and confirmed states only when posted fulfillment is zero.
- No open linked goods receipt may remain when cancelling the purchase order.
- Cancel linked eligible receipts through their own authorized actions first.
- Mandatory cancellation reason.
- No cancellation of partially fulfilled purchase orders.
- No short-close workflow.
- No posted receipt cancellation.
- No direct reversal or historical deletion.

Amend the receipt cancellation authorization:

- Draft goods receipt cancellation requires GOODS_RECEIPT_UPDATE.
- Pending-approval goods receipt cancellation requires the existing receipt APPROVE authority.
- Confirmed but unposted goods receipt cancellation requires the existing receipt APPROVE authority.
- GOODS_RECEIPT_UPDATE alone is insufficient to cancel pending or confirmed receipts.
- Purchase order cancellation continues to require PURCHASE_ORDER_CANCEL.
- All actions require applicable warehouse scope and document ownership validation.

Verify the exact existing receipt APPROVE permission code.

Do not introduce a new cancellation permission unless an actual unsupported authorization gap requires separate approval.

Serialize cancellation and posting using the approved shared locking protocol.

### P5 — Historical Unit Conversion Snapshots

APPROVED AS PROPOSED.

- Resolve purchase order conversions using the existing catalog resolver.
- Store complete authoritative conversion snapshots on purchase order lines.
- Verify complete snapshots at submission.
- Require explicit review when the draft snapshot has drifted.
- Freeze the approved order conversion snapshot at submission.
- Independently resolve and snapshot goods receipt conversions.
- Permit a later receipt to use a different eligible packaging factor, even when the unit ID matches the purchase order.
- Explicitly disclose the packaging factor difference before receipt submission.
- Compare fulfillment using authoritative base-unit quantities.
- Revalidate the complete receipt snapshot under appropriate shared unit coordination before posting.
- Require cancellation and replacement with a reviewed draft if a submitted receipt snapshot has drifted before posting.
- Preserve original entered quantity and unit when invoking Inventory.
- Do not substitute synthetic base-unit commands that discard historical conversion context.
- Do not recalculate frozen historical quantities from current conversion definitions.

Use existing direct, reciprocal, identity and product-specific conversion precedence rules.

Preserve six-decimal quantity normalization with HALF_UP and existing Task 6 precision semantics.

### P6 — Purchase Price and Inventory Receipt Cost

APPROVED AS PROPOSED.

- Purchase price must be strictly positive per entered purchase order unit.
- Use the pinned Inventory Engine currency, VND by default.
- Freeze the approved purchase price and price basis at submission.
- Treat the agreed purchase price as the complete approved acquisition price basis for the initial Task 7 workflow.
- Derive receipt cost per base unit from the frozen purchase order price and frozen purchase order conversion factor.
- For direct conversion, divide the entered-unit price by the frozen factor.
- For reciprocal conversion, multiply by the frozen reciprocal factor.
- Identity conversion preserves the entered-unit price.
- Round the derived base-unit cost once to six decimals using HALF_UP.
- Require the resulting base-unit receipt cost to remain strictly positive.
- Validate overflow and representable precision.
- A later change in receipt packaging does not change the frozen order-derived base-unit cost.
- Inventory remains authoritative for the twelve-decimal receipt value calculation.
- Accept documented rounding differences resulting from normalized receipt quantities and six-decimal base-unit costs.

Exclude separate:

- Tax calculations.
- Discount calculations.
- Freight allocation.
- Landed-cost allocation.
- Receipt-specific cost overrides.
- Zero-cost receipts.
- Foreign exchange.
- Multi-currency purchasing valuation.

Purchases requiring unsupported adjustments fall outside the initial workflow until their accounting treatment is separately approved.

Do not use product reference price or selling price as the inventory acquisition cost.

### P7 — Financial Permissions

APPROVED WITH CLARIFICATIONS.

Approve exactly two proposed new permission codes:

PURCHASE_COST_READ

PURCHASE_PRICE_WRITE

Approved default system-role assignments:

- PURCHASE_COST_READ: ADMIN and ACCOUNTANT.
- PURCHASE_PRICE_WRITE: ADMIN only.

All other existing roles receive neither new permission by default.

Preserve existing document permissions and warehouse scope requirements.

- Purchasing finance read authority does not grant purchasing document access by itself.
- Purchase-price write authority does not grant document mutation authority by itself.
- Inventory valuation permission does not grant purchasing finance access.
- Product price permissions do not grant purchasing finance access.
- Purchasing finance permissions do not grant Inventory valuation access.
- Authorized receipt posting operators may derive and use receipt cost internally without purchasing finance read permission.
- Receipt operators cannot override acquisition cost.
- Protect financial fields in header DTOs, nested lines, replay responses, errors, logs and audit data.
- Exclude financial filters, sorts and aggregates from the initial purchasing APIs.

Prevent indirect price modification by users without PURCHASE_PRICE_WRITE.

Analyze changes to:

- Purchase unit.
- Price basis.
- Conversion snapshot.
- Other inputs that redefine the established commercial price or derived acquisition cost.

Do not allow these changes to bypass purchase-price authorization.

Ordinary authorized quantity changes may remain permitted under the approved draft rules when they do not redefine protected price terms.

Do not broaden any other existing permission grants.

The expected permission count is 69 if these are the only new permissions.

Verify and report the actual count.

### P8 — Document Numbering and Business Dates

APPROVED AS PROPOSED.

Reuse the V11 atomic numbering infrastructure.

Purchase order format:

DH-YYYY-NNNNNN

Goods receipt format:

PN-YYYY-NNNNNN

Examples:

DH-2026-000001

PN-2026-000001

- Six digits minimum, without sequence truncation.
- Global numbering per document type and business year.
- Allocate document codes on draft creation.
- Use Asia/Ho_Chi_Minh to derive the business year from server allocation time.
- Expected delivery dates and physical receipt dates do not determine sequence year.
- Allow numbering gaps.
- Preserve cancelled document codes.
- Do not reuse a previously published committed document code.
- Allocate and persist within one transaction.
- Check legacy codes and existing sequence values for collisions.
- Do not use MAX(document_number) + 1.
- Use server creation timestamp as order date.
- Distinguish physical receipt time from server posting time.
- Keep posting identities tied to stable source IDs rather than formatted document codes.

### P9 — Historical Visibility and Master-data Lifecycle

APPROVED AS PROPOSED.

- Ordinary purchasing history is restricted to active authorized warehouse scope.
- Preserve historical references to inactive suppliers, products, units and locations.
- Current master-data display names must be identified as current labels rather than immutable historical snapshots.
- Preserve existing open-receipt warehouse and location dependency blockers.
- Extend warehouse deactivation blockers to applicable open purchase orders.
- Preserve existing product and unit historical reference protections.
- Preserve existing supplier and product inactivity rules and conversion retirement rules.
- Revalidate operational eligibility before submission, approval and posting.
- Do not automatically cancel documents when master data becomes inactive.
- Preserve an authorized cancellation path for eligible unposted documents.

Apply warehouse scope in database queries before filtering, counting, pagination and aggregation.

Do not introduce a separate inactive-warehouse history permission.

### P10 — Legacy Data Classification and Adoption

APPROVED AS PROPOSED.

Before introducing purchasing migrations:

- Profile actual existing purchasing and receipt rows.
- Inspect warehouse ownership.
- Inspect source document relationships.
- Inspect source line relationships.
- Inspect historical units and quantities.
- Inspect price basis and currency evidence.
- Inspect statuses.
- Inspect document codes and numbering counters.
- Inspect existing stock movement and ledger relationships.

Preserve legacy rows.

Do not invent warehouse ownership, conversion snapshots, price bases, posting evidence or historical financial values.

Restrict unresolved legacy records from ordinary purchasing reads, posting and fulfillment.

Unresolved records may be inspected only through an expressly authorized offline reconciliation process.

Adopt individual legacy records only when independent evidence supports the required facts.

Use additive nullable fields when necessary to preserve unresolved history.

Provide appropriate constraints and application safeguards for supported new documents.

Do not enforce blanket NOT NULL constraints until actual legacy disposition supports them.

Do not synthesize historical stock movements.

Do not reconstruct unsupported opening valuation.

Report actual legacy profiling findings before selecting final migration constraints.

### P11 — Batch Selection and Registration

APPROVED WITH RESTRICTED INITIAL SCOPE. The Phase 7.3 instruction explicitly approves standalone Option A using the existing BATCH_MANAGE grants and active warehouse scope. The persisted ID is handed to the receipt preparer. General batch visibility and expiry restrictions remain in force.

For the initial Task 7 receiving workflow:

- Use existing eligible persisted batch IDs.
- Validate batch ownership against the correct product.
- Require batch identity for tracked products according to existing schema constraints.
- Use approved null-batch behavior for non-tracked products.
- Preserve batch identity and date immutability.
- Preserve the I67-01 lock-order correction.

Do not implement inline batch registration during goods receipt posting at this stage.

Do not register a batch as an unintended side effect of draft receipt creation or editing.

Phase 7.3 uses the separately approved standalone Option A workflow through the existing internal batch registration service.

Any other registration interface, authorization change or inline registration capability requires separate approval.

Do not assume receipt CREATE, UPDATE, APPROVE or COMPLETE authority grants BATCH_MANAGE.

Preserve deferred operational expiry, near-expiry and FEFO policies.

Fail closed for date-bearing batches where the existing Inventory Engine requires an unresolved expiry decision.

### P12 — Durable Document-level Posting Replay

APPROVED WITH CLARIFICATIONS.

Implement one successful economic posting per goods receipt using durable PostgreSQL-backed evidence.

Use:

- Stable goods receipt identity.
- Client operation UUID.
- Admitted document version.
- Canonical request fingerprint.
- Immutable original posting result references.

Preserve existing Task 6 line-level posting identities and evidence.

Requirements:

- Identical successful retries return the original authorized committed posting result.
- Do not recompute original fulfillment results using current later purchase order fulfillment.
- Recheck current posting authority, response permissions and warehouse scope before exposing replay results.
- Apply current financial visibility rules to the replay response.
- Recognize an identical successful replay before rejecting its original expected version as stale.
- Conflicting UUID, admitted version or material posting context for an already successful receipt returns HTTP 409.
- A retry after transaction rollback may use the same UUID in a fresh transaction for the same unchanged intent.
- If the document has subsequently changed, require a newly reviewed posting intent according to the documented version and idempotency contract.
- Do not create duplicate physical stock.
- Do not create duplicate purchase fulfillment effects.
- Do not create duplicate movements.
- Do not create duplicate valuation effects.
- Do not create duplicate posting evidence.
- Do not create duplicate successful-change audit records.

Commit document-level replay evidence atomically with:

- Receipt state.
- Purchase fulfillment.
- Inventory balance.
- Inventory valuation.
- Stock movements.
- Existing line-level evidence.
- Required audit records.

Do not persist successful replay evidence in an independent transaction.

Document the exact canonical request and replay contract before implementing Phase 7.4.

## Domain and lifecycle

Both headers retain inherited audit/version fields. Header code and identity are server-owned. Every draft edit, including line-only edits, uses the header version and increments it exactly once. Record actor, document, warehouse, source, old/new state, quantities, event time and posting references through SecurityAudit.recordAdministration in the business transaction. Keep money out of general audit data. Cancellation reason is audited with safe handling and no financial detail.

| State | Purchase order | Goods receipt |
| --- | --- | --- |
| DRAFT | Edit supplier, warehouse, expected delivery, note and lines within authorized old/new scope. Submit with valid active master data, at least one line, approved prices and snapshots. Cancel with PO cancel authority. Receipt ineligible. | Edit note, physical receipt time and line quantities/units/location/batch under UPDATE. Order/supplier/warehouse fixed after create. Submit with valid source and at least one eligible line. Cancel under GOODS_RECEIPT_UPDATE. No inventory effect. |
| PENDING_APPROVAL | Frozen. Approve under PURCHASE_ORDER_APPROVE after revalidation or cancel under PURCHASE_ORDER_CANCEL. Receipt ineligible. | Frozen. Approve under GOODS_RECEIPT_APPROVE after revalidation or cancel under GOODS_RECEIPT_APPROVE. Posting ineligible. |
| CONFIRMED | Frozen. Eligible for receipts if supported history and outstanding quantity remain. Only internal exact completion or the approved cancellation guard can change status. | Frozen. Eligible for posting under GOODS_RECEIPT_COMPLETE when source, version, cost, conversion and scope still qualify. Cancel before posting under GOODS_RECEIPT_APPROVE. |
| COMPLETED | Terminal. All lines fully fulfilled by verified posted receipts. | Terminal. Set only in atomic posting after all lines succeed. Identical authorized replay returns the original result. |
| CANCELLED | Terminal and historically visible within scope. No edit, receipt or removal. | Terminal and historically visible within scope. No edit, posting or removal. |

All successful transitions lock the relevant header and check version and current state. Guard the workflow with purchasing-specific persistence protections as demonstrated by tests. For posting, acquire the complete lock set before document locks as defined below. PO fulfillment is derived per order line from authoritative committed receipt evidence. Keep an existing COMPLETED lifecycle marker updated in the same transaction as the exact final receipt. Derive UNRECEIVED, PARTIAL and FULL from line facts. Outstanding equals ordered base quantity minus the sum of successful linked receipt base quantities. Aggregate duplicate splits within each receipt. Reject missing, conflicting or unreconciled evidence for operational admission and report it separately in reconciliation. An empty order can never be completed.

## Historical conversion and valuation

Store entered order quantity and unit, base unit, conversion definition ID and version where applicable, factor, direction and normalized ordered base quantity. Preserve the original definition factor. Identity uses one and no definition. The existing resolver prefers a product-specific pair, supports direct and reciprocal conversions, and uses six-decimal HALF_UP on the final quantity. Use BigDecimal with positive, finite, bounded results and reject quantities rounded to zero. Avoid deriving conversion from rounded base quantity divided by entered quantity. Never re-resolve historical documents for display or fulfillment.

For the receipt, persist entered quantity and unit and approved snapshot alongside the existing canonical quantity. At posting resolve again under the shared unit lock and compare the entire approved snapshot including definition identity and version, even if the rounded base result matches. Then supply the original inputs to StockPostingService.receive so V26 evidence records the actual material conversion. Task 6 currently re-resolves the conversion and compares it to the stored canonical source quantity. Passing a synthetic base-unit command would obscure original inputs. Replay uses durable committed evidence without resolving current conversions. If the business instead requires posting with a stale frozen conversion, that requires an explicitly authorized engine contract change and fresh Task 6 regression verification.

Base-unit cost equals the approved order-unit price divided by the direct factor, multiplied by the stored factor for reciprocal conversion, or unchanged for identity. Normalize once to six decimals HALF_UP and reject zero, overflow and currency mismatch. Compute from the order factor regardless of receipt packaging changes. Example: carton price 120,000 VND and 12 base units per carton yields 10,000 VND per base unit. Posting 60 base units adds 600,000 VND. Store the approved base cost in goods_receipt_items.unit_cost. Apply the pinned currency and preserve the approved currency identity on the order. Inventory owns the exact twelve-decimal receipt value delta (normalized base quantity times stored six-decimal cost), the pool by warehouse/product, six-decimal historical ledger cost and the existing issue/depletion rules. Reconcile posted quantity and value to movement and evidence, with any price-extension rounding difference explicitly defined by P6.

## API and authorization

Phase 7.1 passed with four implemented purchase order routes. Phase 7.2 passed with three additional PO lifecycle routes. Phase 7.3 adds seven receipt management routes and standalone batch pre-registration. Populated draft, lifecycle and authorization verification uses isolated PostgreSQL. Posting and fulfillment routes remain phase-gated. [Actual lifecycle contract](TASK7_IMPLEMENTATION_REPORT.md#api-and-lifecycle)

All paths below are under /api/v1. Use ApiResponse DTOs, validated field allowlists and existing error mapping. Every service enforces permission and warehouse scope. The path and server-loaded document establish identity. Clients can never supply status, code, warehouse override on a receipt, supplier override, fulfilled quantity, applied factor, cost override or inventory source identity.

| Method and path | Permission and contract | Phase |
| --- | --- | --- |
| GET /purchase-orders and GET /purchase-orders/{id} | PURCHASE_ORDER_READ. List summaries and scoped detail with lines. | 7.1 |
| POST /purchase-orders | PURCHASE_ORDER_CREATE and approved financial write authority when setting price. Supplier, warehouse, expected delivery, note and optional draft lines. Return 201 with Location and version. | 7.1 |
| PATCH /purchase-orders/{id} | PURCHASE_ORDER_UPDATE. Expected version and changed draft fields, including explicit line additions, edits or removals by stable ID. Require finance write for submitted prices and price-basis edits. Preserve omitted fields. | 7.1 |
| POST /purchase-orders/{id}/submit, /approve, /cancel | PURCHASE_ORDER_UPDATE, PURCHASE_ORDER_APPROVE, PURCHASE_ORDER_CANCEL respectively. Expected version and reason for cancel. Return resulting state and version. | 7.2 |
| GET /goods-receipts and GET /goods-receipts/{id} | GOODS_RECEIPT_READ. Scoped summaries/detail with current permitted projections. | 7.3 |
| POST /goods-receipts | GOODS_RECEIPT_CREATE. Order ID, receipt date/time, note, optional lines with order-line ID, location, batch, entered unit and quantity. Return 201 with Location and version. | 7.3 |
| PATCH /goods-receipts/{id} | GOODS_RECEIPT_UPDATE. Expected version, changed draft fields and explicit line changes. Validate all line ownership. | 7.3 |
| POST /goods-receipts/{id}/submit, /approve, /cancel | GOODS_RECEIPT_UPDATE, GOODS_RECEIPT_APPROVE, and GOODS_RECEIPT_UPDATE for draft cancellation or GOODS_RECEIPT_APPROVE for pending or confirmed cancellation. Expected version and reason for cancel. | 7.3 |
| POST /goods-receipts/{id}/post | GOODS_RECEIPT_COMPLETE plus existing UNIT_READ and PRODUCT_READ on new posting. Require expected version and Idempotency-Key UUID. Return committed receipt status and version, source/movement references and posted quantities. Require GOODS_RECEIPT_READ as well for the returned document projection. | 7.4 |
| GET /purchase-orders/{id}/fulfillment | PURCHASE_ORDER_READ and scope. Return ordered, received and outstanding base quantities, fulfillment state and evidence completeness. Require GOODS_RECEIPT_READ for linked receipt details. | 7.5 |

List filters are warehouseId, supplierId, status, exact code and creation range, plus purchaseOrderId for receipts. Sort by createdAt, code or status with ID tie-breaker. Propose zero-based pages, default size 20 and maximum 100. Scope in SQL before count, page and aggregation, including all joins and detail lookup. Default read DTOs contain IDs, status, times, version and permitted operational fields. Add price, currency and base cost only in explicitly authorized projections for the equivalent document reads and replay. Exclude all financial selectors from initial list APIs. Validate minute details such as version and quantity bounds before persistence. Use 400 for malformed or unsupported inputs/selectors, 401 for missing or revoked authentication, 403 for permission or explicit warehouse-scope denial, 404 for missing or invisible detail IDs, 409 for stale version/state/idempotency/outstanding conflicts and 422 for domain validation. Use lean projections and stable page metadata, and sanitize errors/logs.

Existing V15 grants PO READ to ADMIN, WAREHOUSE_MANAGER, STOREKEEPER and ACCOUNTANT; only ADMIN has PO CREATE/UPDATE/APPROVE/CANCEL by default. Goods receipt READ also includes WAREHOUSE_STAFF. CREATE/UPDATE include ADMIN, WAREHOUSE_MANAGER, STOREKEEPER and WAREHOUSE_STAFF. APPROVE includes ADMIN and WAREHOUSE_MANAGER. COMPLETE includes ADMIN, WAREHOUSE_MANAGER and STOREKEEPER. There is no receipt cancellation or purchasing finance grant. Product pricing and INVENTORY_COST_READ grants remain separate. Reuse effective access and warehouse assignments, preserving same-bearer revocation for subsequent requests and the Task 6 limitation for already-admitted requests. Any adjustment to grants requires approval. [Authorization matrix](AUTHORIZATION_MATRIX.md)

## Document transaction and multi-line locks

Use one writable READ COMMITTED application transaction for posting. The Task 6 service is MANDATORY and currently takes a single verified source line with warehouse, receipt ID, receipt line ID, entered unit and positive quantity. It loads supplier and coordinates from persisted source, requires CONFIRMED for first posting, and uses GOODS_RECEIPT:<receiptId>:<lineId>:RECEIPT. The result includes movement ID and signed base quantity. It remains provisional until commit. Receiving validates the PO link and owns completion. It passes no caller-controlled source type. [Inventory Posting Integration Contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

1. Apply authentication, posting/read permission and active warehouse scope. Read receipt, order and line candidates to construct the full resource set without taking document locks. For a committed replay, recheck permissions and scope and read immutable evidence in a consistent transaction. Return the stored result only if UUID, prior version and canonical request agree. A completed legacy receipt without adequate evidence requires reconciliation.
2. For an attempted new posting, lock actor for share and acquire shared unit advisory key (941401,2) before any product lock. Acquire product write locks globally in ascending ID. Take applicable supplier share locks by ID. Resolve all applicable batches deterministically by product and exact batch identifier, using product ownership and existing registration if approved. Acquire the complete batch share set by ID. The initial workflow uses existing persisted batches. Any later inline registration requires separate authorization and lock-plan review. Preserve I67-01.
3. Lock warehouse then all owned locations by ID. Recheck active scope and eligibility. Lock existing valuation pools ordered by (warehouseId, productId), including shared products across lines. A missing pool is protected by the warehouse writer lock. Retain Task 6 currency pinning and opening valuation checks. Keep the first-time singleton currency claim inside the engine and ensure any later pool/balance insert only references resources already coordinated by this plan. Verify contention between first postings at different warehouses in PostgreSQL.
4. Lock PO header, affected PO lines in ID order, receipt header and receipt lines in ID order. Enforce this relative order on every competing document writer. Reread all material header and line fields and compare the whole resource set and expected version. If the plan is stale, abort and start a new transaction. Handle a concurrent successful replay here before draft/version rejection. Under the PO header lock, aggregate committed verified receipts plus all proposed splits by order line and reject over-receipt. At READ COMMITTED, issue the fulfillment read after the lock is acquired so it sees the previous lock holder's commits.
5. Check document operation uniqueness under the receipt header lock and line identity/evidence before writes through existing posting logic. Lock existing balances by (warehouseId, locationId, productId, batchId with NULL ordered consistently). Missing balances stay serialized by warehouse and null-safe uniqueness. Prelock all shared resources before iterating single-line calls. Iterate stable receipt-line ID order, including when lines share one coordinate. Calls reuse locks and consume the latest in-transaction pool/balance state. Use integration tests to verify missing-pool and balance initialization, FK parent locks, V12 trigger locks and concurrent plain Inventory, master-data and lifecycle operations.
6. Persist immutable document replay evidence with receipt and operation uniqueness, canonical request version/fingerprint and ordered original movement results. Source and derived cost must be immutable in committed history. Distinguish original outcome from current PO fulfillment, which can later advance. Update receipt to COMPLETED and mark PO COMPLETED only if every line is exactly fulfilled. Record document and fulfillment audits once. All rows, batch registration, movement/evidence, values, currency claim and balances commit together. A failing line or outer caller rolls back every effect. Use sanitized, nonfinancial replay metadata and project any money under current authorization.

A PO-only cancellation locks warehouse then PO before checking current committed fulfillment and open receipts. Draft/approval paths that validate product, unit, supplier, warehouse or locations acquire those resources in the same relative order before document locks and never escalate from a held document lock back into inventory coordination. Batch and receipt line writes can acquire implicit FK locks, so use explicit flush points and avoid auto-flushing before the coordinated parent locks. This proposal serializes receipts against one PO, including different lines, and inventory writes in one warehouse already contend on its row. Bounded whole-transaction retry for PostgreSQL deadlocks or retryable transaction errors requires fresh authorization/admission and the same posting key. Confirm actual lock interactions before enabling posting. No universal deadlock guarantee is established.

## Number allocation, migration and verification roadmap

Use next_document_number in the same draft insert transaction, after validation and coordinated resource locks. PostgreSQL rolls back the counter update with a rolled-back insertion. Publish codes only after commit. Preserve code uniqueness and historical codes. Profile existing sequences and formatted-code collisions before rollout and resolve any collisions under an approved reconciliation plan. No numbering schema changes are anticipated.

| Phase | Scope and gate |
| --- | --- |
| 7.1 | After approval, profile existing four tables for counts, missing warehouse/source/unit evidence, price precision, existing codes/status/version and conflicting references. Add only approved PO warehouse and historical line snapshot/price-basis fields in V28 or later. Reuse current version and actor fields. Add scoped query and draft/numbering APIs, financial guards and atomic audit. Verify populated PostgreSQL scope, numbering contention and rollback, edit conflicts, and zero inventory effects. |
| 7.2 | Implement approved submission, approval and cancellation; add targeted guards for purchasing lifecycle and warehouse dependency checks. Keep the shared V12 behavior for other modules. Test race outcomes, history preservation and approval permissions. |
| 7.3 | Extend receipt draft schema only for entered quantity/unit and receipt snapshot and mandatory source/warehouse ownership under the adopted legacy strategy. Reuse existing composite FKs. Add a PO warehouse composite FK backed by a suitable unique key. Retain mandatory tracked-batch ownership and verify the authorized pre-registration workflow before implementation. Test ownership, draft lifecycle, versions and zero stock effects. |
| 7.4 | Implement receipt operation evidence and atomic posting, including fulfillment invariants and scoped replay. Reuse V26 and existing movement uniqueness. Decide whether a separate direct movement link is justified by integrity requirements after checking the feasibility of reusing the existing immutable source tuple and document replay links. Test rollback after prior line writes, caller rollback, batch rollback, concurrent over-receipt and replay, opposite input line order and valuation pool contention. |
| 7.5 | Expose fulfillment and read-only reconciliation against posted line quantities, movement source/coordinate and V26 evidence. Flag legacy/unknown rows instead of counting or repairing them. Verify the 100 ordered, 60 then 40 received golden case, rejected extra 50 and same-effect replay, plus existing stock and different incoming cost. |
| 7.6 | Verify every route with populated fixtures covering same-bearer revocations, scoped pagination, ownership substitution, financial omission/selectors, audit output and replay authorization. |
| 7.7 | Independently audit lock schedules, PostgreSQL constraints and rollback under contention with bounded synchronization. Check races against receipt edits, PO cancellation, conversion/product/warehouse changes and existing Inventory posting. Preserve closed Task 6 findings. |
| 7.8 | Run the full baseline plus purchasing suite, isolated PostgreSQL golden scenarios, authenticated persistent read verification with fingerprints and session revocation, validated Postman collection and representative benchmark/query plans. Separate SQL and HTTP timings. Prepare release evidence for separate approval. |

Do not infer historical quantities, currency, warehouse or receipt cost from current catalog data or give legacy rows synthetic movements. When profiling finds incomplete rows, stage additive nullable fields and support only verified rows until explicit disposition. Enforce validated database backstops on newly supported writes and tighten blanket nullability only after legitimate legacy data can satisfy it. Prefer constraints that reuse the existing relationship keys. Keep index additions tied to actual scoped query plans and measurements. Schema/API/reference documentation should describe the real deployed contract as each phase lands.


## Batch pre-registration decision for Phase 7.3

**Option A approved and implemented in Phase 7.3.** The standalone registration workflow preserves the approved P11 restriction to existing eligible persisted batch IDs on receipt lines. The initial receipt workflow excludes inline registration.

The current service is BatchRegistrationService.resolveOrRegister(warehouseId, productId, number, manufacturedOn, expiresOn). It requires BATCH_MANAGE and a writable READ COMMITTED caller transaction. PostgreSQL confirms BATCH_MANAGE for ADMIN and WAREHOUSE_MANAGER only, and BATCH_READ for all six system roles. The current public batch routes are GET list and detail only. Ordinary visibility requires BATCH_READ and an existing balance in an active scoped warehouse, even for a global administrator. Registration alone creates no balance, so an unstocked batch is hidden from those reads. Warehouse ID is authorization and audit context. Batch identity is global per product and exact number.

A registration command supplies warehouse ID, product ID and exact nonblank batch number of up to 100 Unicode characters. Manufacture and expiry dates are optional ISO dates in years 0001 through 9999. Dates must be ordered when both exist, and expiry is required for an expiry-tracked product. The service requires an active undeleted batch-tracked product. The same product, exact number and identical dates return the existing ID with no duplicate audit. Different dates for the same identity conflict with HTTP 409. The existing schema and V25 immutability protections preserve identity and dates. Registration is separate from posting eligibility. Task 6 currently rejects any batch with expiresOn on new posting, so initial Task 7 cannot post expiry-tracked products or other batches with expiry dates. Manufacture date alone does not trigger that guard. No cutoff, near-expiry or FEFO policy is implied.

| Option | Operational workflow and implications |
| --- | --- |
| A. Dedicated authorized endpoint | A scoped manager or administrator sends a standalone command, for example POST /api/v1/inventory/batches if approved. Return only the stable batch ID to that authorized caller after commit, for both a new batch and an exact retry. The manager passes that ID to the receipt preparer through the existing authorized receiving process. The future receipt service validates the supplied ID against the scoped PO source product and tracking rules. Ordinary batch GET visibility stays unchanged. Requires a new narrow API adapter and verification. Existing schema and grants suffice. |
| B. Separately authorized internal workflow | An approved authenticated operations tool or internal job must supply the same inputs, effective BATCH_MANAGE actor, warehouse scope, transaction and audit controls, then hand the committed ID to the receipt preparer. No current operational entry point was found. Building or authorizing a tool is a separate delivery and still requires an ID handoff. |
| C. Inline registration during receipt posting | Could roll registration and receipt effects into one transaction only after separately approving actor authority, a compatible draft representation and a full lock plan. The existing V6 tracked-line constraint requires a persisted batch ID. This option is outside approved initial scope. |

The approved Option A endpoint is POST /api/v1/inventory/batches and returns only the batch ID. It uses the existing operational role grants and avoids a new internal tool, schema change, or wider unstocked-batch reads. Keep it separate from draft receipt creation and posting. On the adapter's transaction path, call the internal service before any product, warehouse or document locks. It takes actor share, shared unit key (941401,2), then product write lock. After it returns, acquire the warehouse lifecycle lock and recheck active assignment and scope before commit. This follows I67-01 and closes the warehouse lifecycle race for the new adapter. The batch insert and BATCH_REGISTERED audit share that transaction. Failed scope revalidation must roll back both. The receiver gets a narrowly validated batch reference under document authorization. No extra batch enumeration, finance fields, new grant, stock fixture or balance is needed.

The Phase 7.3 instruction supplies explicit workflow and implementation authorization. Verify warehouse lock waits, exact duplicates, date conflicts, rollback and receipt-side use of a batch with no balance in isolated PostgreSQL. Deferred expiry policies remain unchanged.

Phase 7.4 authorization approved the canonical posting contract, both receipt grants, global successful operation UUID uniqueness, and retaining unposted receipts after PO completion with state-dependent cancellation. [Approved posting contract](GOODS_RECEIPT_POSTING_CONTRACT.md)
