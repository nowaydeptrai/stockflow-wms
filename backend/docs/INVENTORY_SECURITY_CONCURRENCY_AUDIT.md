# Phase 6.7 inventory concurrency and security audit

## Baseline and scope

The baseline is Java 21, Spring Boot 4.0.10, PostgreSQL 16.16 and 197 passing tests, with Flyway V27, 39 application tables, six system roles, 67 permissions, eight public Inventory GET routes and 56 business endpoints. Phase 6.6 authenticated run `P66-95F0A810E685` returned `RESULT PASS` and preserved eight fingerprints. The Task 5 release is `v0.5.0` at `PRIVATE-RELEASE-LEDGER`. The local Task 6 checkpoint is `PRIVATE-RELEASE-LEDGER`. Later changes remain in the working tree.

The source review covered the Inventory controllers and projections, posting and reservation services, batch registration, valuation math and evidence, actor and warehouse scope, unit and product lifecycle, location and warehouse lifecycle, audit, and the V1–V27 migration sequence. Verification uses isolated PostgreSQL for mutation schedules and persistent PostgreSQL for authenticated reads.

## Lock map

Locks below live through the outer transaction. Row write locks are JPA pessimistic write or SQL `FOR UPDATE`. Actor and batch share locks use the existing read-compatible row lock protocol. Catalog/unit coordination uses transaction advisory key `(941401,2)`.

| Path | Acquisition order and checks |
| --- | --- |
| Batch registration | Actor read lock → shared unit key → product write lock. Refresh product and recheck active warehouse scope. The product lock serializes exact batch lookup and insertion. Registration itself has no warehouse write lock. A composed posting must independently lock the warehouse and recheck scope. |
| Receipt and ordinary issue | Preliminary scope and source read → actor share → shared unit key → product write → applicable partner share → existing batch share → warehouse write → owned location write → existing valuation write lock → source header and line write → balance write. Recheck warehouse scope, source coordinate and posting identity. A missing pool is initialized after source admission while holding the warehouse lock. |
| Reservation create and release | Preliminary scope and balance coordinate → actor share → product write → optional batch share → warehouse write → location write → sales header and line write → balance write → reservation write for release or replay. Recheck scope, ownership and active reserved totals. Creation checks active product and location and confirmed sales status. Release can complete for an inactive product or location in an active warehouse. |
| Reservation consumption | Posting order through valuation, then sales header and line before issue header and line, balance and reservation. Verify issue source linkage, exact reserved quantity and immutable operation evidence. |
| Lifecycle writers | Product edits take category then unit coordination where applicable, followed by product. Conversion edits take the exclusive unit key. Warehouse/location edits take actor, warehouse, then location. Assignment changes take the target user before affected warehouses and inventory checks scope again after warehouse locking. |

Single-operation schedules do not prove deadlock freedom for future callers. Multi-line and multi-warehouse workflows must acquire their complete ordered lock set before source mutation and respect parent locks acquired by PostgreSQL foreign keys and document triggers. A caller must avoid acquiring the product before any unit coordination needed later in the same transaction.

## Transactions and integrity

The internal mutation services join a writable READ COMMITTED caller transaction. Business audit is mandatory in that same transaction. Posting stores coordinate quantities, valuation, immutable movement and conversion/value evidence together. Reservation-backed issue additionally writes the terminal reservation and operation evidence. Reconciliation uses a stable read transaction and a single aggregation statement for each result. Missing openings or legacy financial evidence remain unknown. Read projections do not write inventory or expose money through quantity or metadata routes.

| Persistence | Existing protection |
| --- | --- |
| `batches` | Per-product exact identifier and immutable protected dates from V25. |
| `stock_balances` | V4 nulls-not-distinct coordinate uniqueness, composite ownership, numeric precision and physical/reserved checks. |
| `stock_movements` | Unique key and source tuple, signed quantity checks, ownership constraints and append-only trigger. |
| `stock_reservations` | Quantity and ownership constraints, preserved identity, terminal-state immutability and row preservation. |
| `inventory_valuation_currency` and `inventory_valuations` | V26 pinned currency and pool foreign keys, composite primary key, nonnegative amount and zero-stock value check. |
| `stock_posting_evidence` and `stock_reservation_operations` | Immutable evidence, movement/reservation relationships, unique operation identity and consumption link. |

Cross-row invariants also depend on the service transaction protocol. Database owner privileges and least-privilege runtime role separation are deployment concerns. The audit does not certify arbitrary direct SQL writes.

## Finding I67-01 · Medium · batch coordination

`BatchRegistrationService.resolveOrRegister` previously locked the product without acquiring the shared unit key. In isolated PostgreSQL the regression held the exclusive unit advisory key on a separate connection and the registrar proceeded without waiting. The pre-fix targeted run failed with “Expected PostgreSQL lock was not observed.” This establishes the missing coordination edge, not a measured PostgreSQL deadlock. A composed receiving caller could hold the product before requesting the unit key, reversing the catalog writer's order.

The registrar now reuses the existing shared unit lock before product acquisition and verifies its caller uses a writable READ COMMITTED transaction. The regression observes the PostgreSQL blocker before committing the holding transaction. The posting and batch APIs, schema and valuation policy are unchanged.

## Regression coverage

Existing PostgreSQL tests cover nullable coordinates, batch identity and historical dates, reservation/source ownership, exact depletion, historical value and currency integrity, competing receipts and issues, reservation create/release/consume and replay, assignment and role revocation, lifecycle wait admission, append-only evidence, and atomic service and caller rollback. The existing route inventory assertion checks all eight GET mappings and guards against public stock writes.

The new receipt/consumption schedule holds the receipt transaction while the competing consumption blocks. It expects 120 units, zero reserved, 6,400,000 VND remaining, three movements with evidence, two reservation operation rows and five success audit records after replay. Authorization tests exercise expected grants and scope, including quantity-only financial denial and warehouse filtering before count and pagination.

Both new cases passed in the 36-case InventoryQueryIntegrationTests suite. The measured receipt/consumption schedule ran five service calls including the initial receipt, reservation creation, concurrent receipt, competing consumption and consumption replay. It committed four state changes and one replay without additional effects. The observed waiter completed after the receipt commit. The final assertions found no quantity, value, reserved quantity, movement, evidence or audit count discrepancy. This bounded schedule recorded zero unexpected failures, timeouts or deadlocks. Broader mixed-load stress and throughput evidence remains open.

| Regression group | Evidence |
| --- | --- |
| Balance, ownership and precision | PersistenceIntegrationTests verifies duplicate nullable coordinates, composite ownership, negative or excessive stock rejection and decimal precision. |
| Ledger and audit | PersistenceIntegrationTests observes SQLSTATE `55000` for movement and audit rewrites. InventoryQueryIntegrationTests verifies immutable conversion evidence and rollback at the balance, pool, movement, posting evidence and audit boundaries. |
| Replay and lifecycle | InventoryQueryIntegrationTests exercises conflicting and duplicate commands, conversion changes, rollback and lock waits involving product, warehouse, location and batch state. |
| Reservations | The integration suite verifies competing allocations, release-versus-consumption, duplicate create/release/consume, source ownership and caller rollback. |
| Financial reads | Tests cover authorized account access, quantity-only denial, inactive and unassigned warehouse exclusion, same-bearer assignment and role changes, paged scoped results, and reconciliation before and after transaction rollback. |

## Acceptance

Maven `clean verify` returned BUILD SUCCESS with 199 passing tests, including all 197 baseline tests, and zero failures, errors or skips. Finding I67-01 passed the new coordination regression. The schema remains at V27 with 39 application tables and the business API inventory remains at 56 endpoints.

**Phase 6.7 verdict — PASS.** The audit recorded one Medium finding, I67-01, and its correction passed regression. No unresolved material Critical or High findings were identified within the approved scope and tested schedules.

The rebuilt jar validated all 27 Flyway migrations and initialized Hibernate schema validation against persistent PostgreSQL 16.16. Preflight `P67-7AC9B43E2C71` confirmed V27, 39 application tables, six roles, 67 permissions, anonymous Inventory and Valuation HTTP 401, and eight unchanged empty table fingerprints. Final health returned HTTP 200 UP. The sanitized preflight log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase67-P67-7AC9B43E2C71.log`.

Authenticated run `P67-05CC3BB2C102` returned `RESULT PASS` against `http://127.0.0.1:8080` and persistent PostgreSQL `stockflow` at `localhost:5432`. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase67-P67-05CC3BB2C102.log`. Administrator `admin` (ID 20) authenticated with the expected inventory, batch, cost and warehouse grants. All eight endpoints were checked. Five list routes returned HTTP 200 with empty authorized pages and three missing detail routes returned HTTP 404. Zero active warehouses yielded an empty product-filtered valuation page. Explicit inactive warehouse requests returned HTTP 403, invalid parameters and financial selectors on non-financial routes returned HTTP 400, and applicable page field allowlists passed. Populated response contracts and financial authorization were verified in isolated PostgreSQL.

All eight persistent inventory fingerprints remained unchanged. Logout returned HTTP 200, the verification family was revoked, the revoked bearer returned HTTP 401 for batch and valuation reads, and final health returned HTTP 200 UP. The accepted baseline remains 27 migrations, 39 application tables, six roles, 67 permissions, eight public Inventory reads and 56 business endpoints.

The corrected production path is [BatchRegistrationService.java](../src/main/java/com/nguyentandung/stockflow/wms/inventory/application/BatchRegistrationService.java). In [InventoryQueryIntegrationTests.java](../src/test/java/com/nguyentandung/stockflow/wms/InventoryQueryIntegrationTests.java), `batchRegistrationCoordinatesWithUnitWriterBeforeLockingProduct` failed before the fix and passed after it. The independent `receiptAndReservationConsumptionSerializeTheirFinancialEffects` case verified exactly −1,600,000 VND in issue evidence, a remaining 6,400,000 VND pool and unchanged movement, posting evidence, reservation-operation evidence and audit counts on replay. Both tests ran against isolated PostgreSQL.

## Phase 6.8 readiness

Phase 6.7 acceptance clears the gate for final Task 6 verification. Phase 6.8 still requires complete integration verification, independent quantity and value reconciliation, final PostgreSQL concurrency and integrity review, representative performance benchmarks, an Inventory Postman collection, authenticated endpoint verification, final database and migration validation, documentation and repository hygiene review, and a release readiness assessment.

Deferred policies remain partial reservation operations, reservation expiry, operational batch expiry, near-expiry, FEFO, zero-cost receipts, return/transfer/adjustment/reversal valuation, legacy opening migration, public financial summaries and historical costs, document conversion snapshots and packaging-unit barcode links. Deployment still requires browser refresh/CSRF design, edge rate limits, least-privilege database roles, audited administrator recovery, token retention and release-image scanning. Already-admitted requests can finish under the existing authorization model.

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).

Final Task 6 verification passed. The 200-test suite preserved both Phase 6.7 regressions, and authenticated run `P68-5FCBCB5E0671` preserved all eight persistent inventory fingerprints. [Final acceptance and evidence](TASK6_FINAL_ACCEPTANCE_REPORT.md)
