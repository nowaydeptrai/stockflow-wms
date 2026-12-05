# Inventory posting integration contract

## Phase 6.3 entry points

Use `StockPostingService.receive(Command)` for a receipt or `StockPostingService.issue(Command)` for an ordinary unreserved issue. The immutable command contains warehouse ID, source header ID, source line ID, entered unit ID and positive entered quantity. The caller opens a writable READ COMMITTED transaction. The result contains the movement ID and signed base quantity, and becomes durable when the caller transaction commits. The entry points accept one verified source line per call. Multi-line workflows must coordinate their complete lock set before calling the engine.

The supported quantity contract is already explicit. Use positive entered quantities, active base and entered units, existing direct or reciprocal conversion resolution, and one six-decimal HALF_UP quantity normalization. Use `BigDecimal`. Preserve quantity, unit IDs, definition ID and version, factor, direction and base-unit result on the committed posting. The identity conversion uses factor one with no definition. Scope is active warehouse access and balances keep their existing null-safe coordinate uniqueness.

The approved policy defaults to VND and allows one configured inventory currency with no FX. A confirmed receipt line supplies a strictly positive base-unit cost. Authoritative value and applied movement value deltas retain 12 decimals. Partial issue applies HALF_UP at 12 decimals to proportional value computed from the pool quantity and value. The six-decimal movement unit cost uses HALF_UP for issues and serves as a historical snapshot. Full depletion consumes the exact remaining value. The next receipt starts a new average. [Valuation policy](INVENTORY_VALUATION_POLICY.md)

The operational expiry timezone and cutoff are separate decisions. Date-bearing batches should fail closed for operations requiring an unapproved eligibility decision. The existing date relation helper provides date comparison. It leaves sale, allocation, returns, disposal and near-expiry decisions to approved workflows.

## Caller and transaction boundary

| Caller | Posting contract |
| --- | --- |
| Task 7 receiving | Require `GOODS_RECEIPT_COMPLETE`, active scoped endpoints and a verified confirmed receipt header and line. Derive cost from the authorized receipt line. The source already carries its batch ID when tracked. Use `BATCH_MANAGE` for separately coordinated registration when required. |
| Task 8 issuing | Require `GOODS_ISSUE_COMPLETE`, active scoped endpoints and a verified issue header and line. Cap ordinary issue quantity at physical minus reserved and preserve reserved quantity. Derive issue valuation from the warehouse/product pool. |
| Phase 6.4 reservations | Establish source ownership and lock the balance before reservations in sorted order. Reservation-backed issue must reduce both physical and reserved quantity, update the reservation state, and append valuation, ledger, replay evidence and audit in the same caller transaction. |
| Task 9 transfers and adjustments | Define transfer, adjustment and compensating movement accounting before enabling any write. Both transfer endpoints need scope and ordered locking. |

Use the existing source enums and positive header and line IDs. A deterministic key derives from source type, header, line and movement type. The existing ledger uniqueness constraints backstop the key and source tuple. A verified source line determines the coordinate. A retry must compare immutable material inputs before resolving a current conversion rate. Recheck caller permission and warehouse scope before returning any replay result. Identical retries return the original outcome without another movement or audit. Conflicts fail before quantity changes. Legacy rows without adequate replay evidence require reconciliation.

Join the caller's READ COMMITTED transaction. Follow the existing lock order for actor, applicable catalog/unit coordination, product, partner, batch, warehouse, location, valuation key, document header and line, then balance and future reservations. Recheck state and scope after waiting. Resolve an absent balance under warehouse coordination and the existing null-safe uniqueness constraint. Hold the same warehouse and location locks as the lifecycle services. Roll back batch registration, balance, valuation, conversion snapshot, replay evidence, movement and audit together if any step fails. A retry after a failed PostgreSQL transaction starts in a fresh transaction.

The ledger remains `stock_movements`. `stock_posting_evidence` holds original quantity, original and base unit IDs, conversion ID and version, factor, direction, currency and signed value delta. Canonical quantity, direction, source, coordinate, actor and time come from the same immutable movement. The service can replay a confirmed or completed line without recomputing conversion or cost. New postings require confirmed source status and the existing catalog quantity resolver's `UNIT_READ` and `PRODUCT_READ` grants. Source completion, applicable purchase or sales order state and multi-line lock coordination belong to the calling workflow. V27 links a consumption operation to its movement evidence.

The engine assumes the source line already holds a valid batch ID when tracked, as required by the existing document foreign keys. A receiving workflow creating a batch must invoke registration before product, warehouse, valuation and document locks in the same writable READ COMMITTED transaction. Registration now takes the shared unit key before the product lock, aligning with posting and catalog writers. V26 adds the valuation pool, immutable posting evidence and singleton currency setting. It preserves existing balances. Legacy positive balances require opening reconciliation. [Audit lock map](INVENTORY_SECURITY_CONCURRENCY_AUDIT.md#lock-map)

Task 7 uses standalone batch pre-registration under approved P11. Its Phase 7.7 audit records the document and Inventory lock sequence, including I67-01, missing pool and balance creation, and replay evidence in the caller transaction. [Purchasing concurrency audit](PURCHASING_CONCURRENCY_TRANSACTION_AUDIT.md)

Task 7 final verification reconciles historical purchase acquisition separately from current Inventory value. The release evidence documents the supported integration, retained permission boundaries and golden valuation scenarios. [Task 7 final acceptance](TASK7_FINAL_ACCEPTANCE_REPORT.md)

Existing quantity and batch APIs continue to omit financial information. Any future valuation API requires its own authorized read contract. No stock posting or valuation controller is provided.

## Phase 6.4 reservation integration

Task 8 callers use `ReservationService.create(Create)`, `release(Transition)`, and `StockPostingService.issueReserved(Command, Transition)` inside the same writable READ COMMITTED caller transaction. The reservation owner specifies warehouse, balance, sales order and sales line. A command carries a stable UUID and a positive base-unit quantity. A transition additionally requires the reservation ID, and its quantity must match the full original commitment. Consumption's posting command also carries issue header and line IDs and entered unit and quantity.

Phase 8.3 adds order-scoped orchestration around existing create and release. It rechecks ownership and order state under the warehouse and order locks, rejects unsupported demand evidence, and uses the existing engine for both capacity checks and reserved writes. Phase 8.2 cancellation uses that same release path. V27 remains authoritative for operation UUIDs and immutable outcomes. [Sales reservation integration](SALES_RESERVATION_INTEGRATION_DESIGN.md)

Creation requires a confirmed sales order and a scoped eligible existing balance. Release changes only reserved stock and leaves historical state and source references intact. Consumption requires the confirmed issue's stored sales line to match the reservation and writes the terminal state and movement in the same transaction. Identical retries return the original effect, including after a later terminal state for a create retry. New requests with conflicting identity, context or quantity reject. Reconciliation is internal and read-only. Future sales and issue workflows remain responsible for document transitions and actor context. Partial transitions, automatic allocation, expiration and dated-batch eligibility are outside the supported operations.

Phase 6.4 passed with 191 automated tests. Isolated PostgreSQL verified reservation mutations, races and rollback. Authenticated persistent V27 run `P64-1A3C069C32C3` verified all five inventory and batch read routes, administrator ID 20 and verification-session revocation. It preserved all eight inventory fingerprints and finished with HTTP 200 UP. This closes Phase 6.4 acceptance for Phase 6.5. [Implementation report and sanitized log path](TASK6_IMPLEMENTATION_REPORT.md)

## Phase 6.6 valuation readers

Readers use the committed warehouse/product pool for current valuation and signed posting evidence for reconciliation. The existing posting entry points retain ownership of quantity, valuation, movement, reservation, replay and audit writes. Callers that require financial reconciliation supply an independently verified opening quantity and value in the pinned currency. Unknown openings and incomplete ledger evidence remain explicit. [Transaction design](INVENTORY_TRANSACTION_DESIGN.md)

## Phase 6.3 acceptance

Phase 6.3 passed with 185 automated tests and successful isolated PostgreSQL verification of posting, valuation, replay, concurrency, rollback and reserved-stock protection. On persistent V26, run `P63-CA5E44B31573` verified administrator ID 20, all five read endpoints through empty pages and missing details, financial-selector rejection, verification-session revocation and HTTP 401 with the revoked bearer. Inventory fingerprints matched across all seven tables, and final backend health was HTTP 200 UP. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase63-P63-CA5E44B31573.log`. This closes the Phase 6.3 acceptance gate for Phase 6.4. [Implementation report](TASK6_IMPLEMENTATION_REPORT.md)

Phase 6.6 acceptance passed. Isolated PostgreSQL confirmed committed valuation visibility during an in-flight posting and caller rollback. Authenticated persistent run `P66-95F0A810E685` exercised reads and preserved all eight inventory fingerprints. [Phase 6.6 acceptance](TASK6_IMPLEMENTATION_REPORT.md#phase-66-inventory-valuation-and-costing)

Phase 6.7 passed. Isolated PostgreSQL verified the corrected registration lock order and reservation-backed issue replay after a competing receipt. Authenticated persistent run `P67-05CC3BB2C102` verified reads and preserved inventory. [Audit report](INVENTORY_SECURITY_CONCURRENCY_AUDIT.md)

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).

Task 6 passed final acceptance. The isolated golden scenario verified receipt, reservation, issue, replay and independent reconciliation. Tasks 7–9 must apply the documented source authorization and ordered multi-line transaction requirements. [Final acceptance and evidence](TASK6_FINAL_ACCEPTANCE_REPORT.md)

Phase 7.3 supplies supported receipt headers and lines, including frozen entered quantities, units, conversion evidence and positive PO-derived base-unit costs in the approved currency. Receipt source ownership and scoped warehouse/location validation occur before submit and approve. Phase 7.4 must pre-coordinate the complete ordered resource set, lock the PO before the receipt, reread authoritative outstanding quantities and compare the complete receipt snapshot under the shared unit key. It must pass original quantities and units to the engine, preserve existing line replay identities, and atomically record durable document replay, receipt completion, audit and inventory effects. The confirmed state is unposted. Standalone batch registration provides existing IDs before receipt preparation. Inline registration and unresolved expiry operations remain outside scope. [Receipt API](API_GOODS_RECEIPT.md)

Phase 7.4 completes purchasing receipts through the approved single-transaction caller. It passes the frozen entered quantity and unit, source IDs and warehouse to the existing receive operation, retaining Task 6 line identities and value evidence. Receiving owns document replay, aggregate over-receipt checks and final PO completion. [Canonical posting and replay contract](GOODS_RECEIPT_POSTING_CONTRACT.md)

Phase 7.4 passed authenticated persistent acceptance. Phase 7.5 will read committed fulfillment from supported receipt, movement and immutable posting evidence using the same admission rules. Original posting replay stays historical. [Fulfillment and reconciliation readiness](PURCHASING_FULFILLMENT_READINESS.md)

Phase 8.5 introduces authorized whole-reservation Goods Issue posting with transactional V35 document replay. The posting contract specifies existing permissions, Inventory lock coordination and evidence boundaries. [Goods Issue posting contract](GOODS_ISSUE_POSTING_CONTRACT.md)
