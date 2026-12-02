# Task 6 implementation report

## Phase 6.0 scope and release checkpoint

Phase 6.0 delivers the inventory persistence assessment and four design contracts. The scope is documentation and verification. Runtime code, permissions, migrations and inventory quantities received no Phase 6.0 changes.

Local `main`, the local remote-tracking ref `origin/main`, remote `refs/heads/main` and the local and remote peeled `v0.5.0` tag point to `PRIVATE-RELEASE-LEDGER`. The remote annotated tag object is `PRIVATE-RELEASE-LEDGER`. Remote refs were verified with `git ls-remote` against the configured GitHub origin. The index was empty. The working tree already held script moves, README/report/Postman documentation edits, Python cache ignore rules and untracked `task5.md` and `task6.md`. These changes were preserved.

The working copy uses `backend/scripts/verification` for consolidated Task 4 and 5 live verifiers, `backend/scripts/benchmarks` for consolidated benchmarks and `backend/scripts/archive/task4` and `task5` for legacy phase tools. The root-level counterparts are removed in the working copy. The live Task 5 verifier creates lifecycle fixtures, so Phase 6.0 uses its credential and revocation pattern independently of those fixture scenarios. The accepted Task 5 persistent evidence is run `W55-4361F033D9EE`, admin ID 20, V24, HTTP 200 UP and verified session revocation. Task 5 Postman evidence is static validation of 64 requests. [Task 5 acceptance](TASK5_FINAL_ACCEPTANCE_REPORT.md) · [Readiness contract](INVENTORY_READINESS_CONTRACT.md)

## V24 persistence assessment

The following assessment combines persistent PostgreSQL catalog inspection with Flyway DDL and JPA mappings. All listed tables have bigint identity `id` primary keys. Auditable mappings have created/updated times and user FKs unless called out. Header and line conventions follow the second table. Quantities, unit costs and unit prices below are `numeric(20,6)` unless indicated. Index entries below describe access paths in addition to indexes backing the stated primary and unique constraints.

| Table / entity | Actual constraints, lifecycle and access |
| --- | --- |
| `products` / Product | Unique SKU, base unit and optional category FKs and indexes. Unique (id, track_batch) supports dependent composite FKs. Minimum, optional maximum, reference cost and sale price enforce nonnegative/order and non-NaN checks. Expiry requires batching and the expiry flag trigger prevents changes. ACTIVE/INACTIVE, soft delete and version. ProductRepository supports SKU and row lock paths. Dependent stock, conversion and document records constrain lifecycle changes. |
| `units` / Unit | Unique code, ACTIVE/INACTIVE, soft delete and version. Product base units and both conversion endpoints reference it. UnitRepository supplies lifecycle lookup/dependency queries and the transaction advisory lock. |
| `unit_conversions` / UnitConversion | Optional product and two required unit FKs. Endpoints differ and factor is positive non-NaN `numeric(24,12)`. Null-safe ordered pair uniqueness and null-safe unordered expression uniqueness per product or global. Endpoint indexes. ACTIVE/INACTIVE and version, with pair resolution by `UnitConversionRepository.findPair`. Posting snapshots are absent. |
| `warehouses` / Warehouse | Unique stored and canonical code, ACTIVE/INACTIVE, soft delete and version. Scope anchor for assignments, locations and operational stock/documents. WarehouseRepository supplies canonical lookup, row lock and deactivation blocker queries. |
| `locations` / Location | Required warehouse FK, unique stored and canonical code per warehouse, unique (id, warehouse_id) for composite ownership FKs. ACTIVE/INACTIVE, soft delete and version. LocationRepository supplies scoped lookup, ownership row lock and blockers. Flat location model. |
| `batches` / Batch | Product FK and generated true `requires_batch` enforcing (product_id, track_batch). Unique (product_id, batch_number) and (id, product_id). Manufacture/expiry check and `batches_validate_expiry` trigger. No status, version or warehouse dimension. `BatchRepository.findByProduct_IdAndBatchNumber`. Referenced by balances, movements and applicable document lines. |
| `stock_balances` / StockBalance | Product, warehouse, location and optional batch FKs. (location_id, warehouse_id), (batch_id, product_id) and (product_id, generated has_batch) enforce ownership and tracking. Unique (id, product_id) and `uq_stock_balances_1` on (warehouse_id, location_id, product_id, batch_id) with NULLS NOT DISTINCT. On-hand, reserved and average cost are nonnegative and non-NaN, with reserved bounded by on-hand. Location, batch and product indexes and warehouse-leading unique key. Version, no status or persisted available quantity. StockBalanceRepository finds the full coordinate. Reservations reference the balance. |
| `stock_reservations` / StockReservation | Balance, sales item and product FKs and (stock_balance_id, product_id) and (sales_order_item_id, product_id) composite consistency. Positive non-NaN quantity, optional expiry, version and ACTIVE/RELEASED/FULFILLED/EXPIRED status check. Indexes on (status, expires_at), balance, sales item and product. `findByStockBalance_IdAndStatus` and `findActiveByStockBalanceId`. No transition trigger or independent operation identity. |
| `stock_movements` / StockMovement | The ledger. Required actor and coordinate FKs plus the same ownership/tracking composites as the balance. Nonzero signed quantity by movement type and nonnegative unit cost, both non-NaN. Positive polymorphic reference IDs with the existing reference type check. Unique posting key and unique (ref_type, ref_id, ref_line_id, movement_type). Product/warehouse/created time, warehouse, location, batch and actor indexes. No mutable status/version. `stock_movements_append_only` rejects UPDATE, DELETE and TRUNCATE. `StockMovementRepository.findByPostingKey`. |
| `audit_logs` / AuditLog | Actor FK, created time, action, entity type/ID and before/after JSONB. Entity/time and actor indexes. Append-only statement trigger, no status/version. `AuditLogRepository.findById` and transactional audit append infrastructure. |
| Warehouse valuation | No distinct table or JPA mapping. Location/batch average cost and immutable movement unit cost are the existing stock-cost fields. |

Operational headers have unique code, audit actors, status and optimistic version via `BusinessDocument`. Their lifecycle trigger requires DRAFT at insert, allows DRAFT → PENDING_APPROVAL → CONFIRMED → COMPLETED or cancellation from any of the first three states, and rejects changes/deletes of completed headers. Lines inherit an identity mapping without version or status. Each line trigger locks old/new headers by ID and prevents modification of completed lines. Each line references its header and product. Where applicable, lines also have individual master FKs and carry the same batch/product/tracking constraints as stock balances.

| Table / entity | Additional constraints, indexes and references |
| --- | --- |
| `purchase_orders` / PurchaseOrder | Supplier FK/index and unique (id, supplier_id) referenced by receipts. No direct warehouse/location. `PurchaseOrderRepository.findByCode`. |
| `purchase_order_items` / PurchaseOrderItem | Positive quantity, nonnegative unit cost, both non-NaN. Unique (id, purchase_order_id, product_id), header/product indexes. Receipt lines may reference it. |
| `sales_orders` / SalesOrder | Customer FK/index and unique (id, customer_id) referenced by issues. No direct warehouse/location. `SalesOrderRepository.findByCode`. |
| `sales_order_items` / SalesOrderItem | Positive quantity, nonnegative unit price, both non-NaN. Unique (id, sales_order_id, product_id) and (id, product_id), header/product indexes. Issue lines and reservations may reference it. |
| `goods_receipts` / GoodsReceipt | Warehouse/supplier FKs and optional PO with composite supplier consistency. Unique (id, warehouse_id) and (id, purchase_order_id); warehouse, supplier and PO indexes. |
| `goods_receipt_items` / GoodsReceiptItem | Composite header/warehouse, owned location and optional header/PO and (PO item, PO, product) references. PO and line IDs paired by check. Positive quantity and nonnegative unit cost, non-NaN. Indexes for header, warehouse, location, batch, product, PO and PO item. |
| `goods_issues` / GoodsIssue | Warehouse and optional customer/sales order, with customer required when order is present and composite order/customer consistency. Unique (id, warehouse_id) and (id, sales_order_id); warehouse, customer and sales order indexes. |
| `goods_issue_items` / GoodsIssueItem | Receipt-equivalent ownership checks against issue and sales order, including paired optional sales order and line IDs. Positive quantity and nonnegative unit cost, non-NaN. Header, warehouse, location, batch, product, sales order and sales item indexes. |
| `stock_transfers` / StockTransfer | Both warehouse FKs/indexes, unique (id, source_warehouse_id, destination_warehouse_id). |
| `stock_transfer_items` / StockTransferItem | Composite header plus both warehouse IDs; composite location/warehouse FK at each endpoint. Distinct location IDs and positive non-NaN quantity. Header, product, batch and both warehouse/location endpoint indexes. |
| `stock_adjustments` / StockAdjustment | Warehouse FK/index, unique (id, warehouse_id), required reason, optional paired approval actor/timestamp and actor FK/index. |
| `stock_adjustment_items` / StockAdjustmentItem | Composite header/warehouse and owned location. Nonnegative, non-NaN system/count quantities. Header, product, warehouse, location and batch indexes. |

Receipt, issue, transfer and adjustment have existing mappings and lifecycle dependency queries. No dedicated repositories exist for their headers or lines, or for purchase or sales lines. Existing warehouse/location blockers check positive physical stock, active reservations and open operational documents. The movement foreign keys preserve master references while the polymorphic movement source needs service validation. Receipt and issue lines can omit their source-order pair under the nullable composite keys even on a header linked to an order. The future workflow must decide when that linkage is mandatory. Adjustment approval column pairing validates consistency if supplied. It does not establish posting authorization. The complete source definitions are V2–V12 and V18–V24 plus the current domain mappings. [Data dictionary](DATA_DICTIONARY.md) · [Entity mappings](ENTITY_MAPPING.md)

## Required future corrections and decisions

| Finding | Required follow-through |
| --- | --- |
| High · warehouse valuation is absent | Before the first physical writer, add the minimal warehouse/product authoritative valuation persistence and uniqueness after approving monetary scale, currency, value basis and opening reconciliation. Existing balance uniqueness needs no replacement. |
| High · historical conversion and complete posting-equivalence evidence are absent | Persist immutable applied conversion and command facts before non-base posting or any replay contract that depends on them. Prefer the minimum source or posting snapshot proven by the workflow. Evaluate separate value-delta evidence if rounding prevents exact reconstruction from ledger cost. |
| High · reservation status membership alone permits unsafe transitions | Enforce legal transitions and reconciliation transactionally before exposing writers. Add durable action identity, remaining-quantity or action-history persistence only if the approved workflow needs it. |
| High · polymorphic sources and one movement per line/type | Verify source existence, ownership, lifecycle and complete committed leg set in the service. Existing keys suffice for the single-posting pattern. Revisit constraints only if approved split posting or a future source requires it. |
| Medium · batch identity and expiry metadata can be edited at database level | Approve canonical matching and historical immutability before mutation support. Profile and reconcile stored identifiers before adding any canonical uniqueness or database protection. |
| Medium · scoped query and reconciliation access paths | Use existing indexes initially. Introduce new indexes only after plans and representative measurements demonstrate need. |

Decisions gating future functionality include inactive-product and expired-stock resolution, expiry date/timezone policy, historical inactive-warehouse visibility, batch registration authority, reservation timing and partial behavior, opening and zero-stock value, currency and rounding, acquisition-cost composition, transfers, returns, adjustments and reversal valuation. The PostgreSQL JDBC process timezone used for development verification does not set a business expiry timezone.

## Roadmap and acceptance criteria

| Phase | Entry and exit criteria |
| --- | --- |
| 6.1 · Balances and availability | Implement proposed quantity reads after approval. Demonstrate scoped filters, null batch identity, deterministic paging, aggregate isolation and absence of financial leakage. |
| 6.2 · Batch and expiry | Settle history, identity and expiry decisions. Prove scope, date validation and concurrent uniqueness in PostgreSQL. |
| 6.3 · Posting and valuation | Approve costing precision and justified persistence changes. Prove atomic stock/valuation/ledger/audit and source-state updates, duplicate handling, balance creation and lock compatibility. |
| 6.4 · Reservations | Approve lifecycle, terminal actions and source authorization. Prove reconciliation and release/expiry/consumption races. |
| 6.5–6.6 · History and valuation reads | Expose one scoped history model, protect financial projections and prove warehouse-level costing against independent expected values. |
| 6.7–6.8 · Concurrency and integration | Verify supported lock schedules, failure recovery, financial and access boundaries, full isolated stock workflows and approved non-destructive live checks. |

[Business rules](INVENTORY_BUSINESS_RULES.md) · [API design](INVENTORY_API_DESIGN.md) · [Transaction design](INVENTORY_TRANSACTION_DESIGN.md) · [Valuation policy](INVENTORY_VALUATION_POLICY.md)

## Phase 6.0 verification

| Check | Actual result |
| --- | --- |
| Maven regression | `.\mvnw.cmd clean verify` from the backend directory. BUILD SUCCESS, 160 tests, zero failures, errors or skips. Integration tests used isolated PostgreSQL 16.16 containers. Task 3 authentication and authorization, Task 4 catalog and pricing, and Task 5 warehouse and location regression coverage all passed as part of the suite. |
| Persistent database | Read-only catalog and row-count queries against `stockflow` at port 5432 on PostgreSQL 16.16. Confirmed 24 successful Flyway records through V24, 35 application base tables (excluding Flyway history), six system roles and 67 permissions. Balances, reservations, movements and batches each had zero rows at inspection. |
| Persistent Flyway and Hibernate | Started the freshly verified jar against `jdbc:postgresql://localhost:5432/stockflow` with Flyway validation and Hibernate `ddl-auto=validate`. Flyway validated all 24 migrations and reported no migration necessary. Hibernate initialized its JPA entity manager factory successfully. The first launch hit PostgreSQL's rejection of the JVM timezone alias `Asia/Saigon`; the retry used process-local UTC without changing application or PostgreSQL configuration. |
| HTTP health and anonymous security | `GET /actuator/health` returned 200 UP on the loopback backend. Anonymous `GET /api/v1/auth/me` returned 401. |
| Existing administrator | A local `Read-Host -AsSecureString` prompt supplied the credential directly to the loopback verification process. The current login and identity endpoints verified administrator ID 20, username `admin`, the ADMIN role and the effective global warehouse grant. Authenticated product and warehouse reads succeeded. The verification revoked its new session through logout and confirmed the same bearer returned 401. No password or token was printed or saved. |
| Final persistent state | Read-only SQL confirmed one revoked and zero unrevoked administrator session rows created during the live verification window. Balance, reservation, movement and batch counts were still zero. Final backend health was HTTP 200 UP. |

**Phase 6.0 verdict — PASS.** The accepted Task 5 baseline was reproduced and the five foundation documents are complete. Proposed interfaces, persistence corrections and writer guarantees remain design requirements for their respective later phases. Phase 6.1 is pending.

## Phase 6.1 inventory balance and availability

Local and remote `main` and the peeled `v0.5.0` release tag still resolve to `PRIVATE-RELEASE-LEDGER`. The Phase 6.0 documents and post-Task 5 script moves were present as working-tree changes. Phase 6.1 preserves those changes and adds its implementation without staging or publishing.

Implemented `GET /api/v1/inventory/balances`, `GET /api/v1/inventory/balances/{id}` and `GET /api/v1/inventory/availability`. The controller validates the parameter allowlist and returns quantity-only DTOs. The service requires the existing effective `INVENTORY_READ` grant, resolves active warehouses once with `WarehouseAccessService` and checks selector ownership. A read-only REPEATABLE READ transaction keeps scope, counts, page data and aggregates consistent. The JDBC adapter binds values, allowlists order expressions and projects columns directly without loading entity graphs. The balance page joins only the product base-unit relation. Availability aggregates balances directly and counts distinct warehouse groups for the selected product. No reservation join can multiply quantities.

Available quantity is the exact physical-minus-reserved difference in the product base unit. Availability groups by product and warehouse after authorization and filtering. A zero balance remains visible within scope, and valid products with no balance produce empty pages. Absent and hidden balance IDs both return 404. Existing inactive-product, inactive-location and expired-batch balances remain visible within active warehouse scope. Their arithmetic availability is independent of eligibility for a later stock operation. The three routes accept quantity selectors only and omit all financial fields even for administrators. [API contract](API_INVENTORY_BALANCE.md)

### Query plan sample

Ran PostgreSQL `EXPLAIN (ANALYZE, BUFFERS)` after `ANALYZE` against a disposable PostgreSQL 16 container initialized from V1–V24. The fixture contained 12,000 balances across 12 warehouses, 300 locations and 40 products. The scope contained three warehouses. The selected product had 300 candidate balances, of which 75 were in scope. These are single SQL execution samples excluding planning time and application/HTTP overhead.

| Query shape | PostgreSQL execution | Observed plan |
| --- | ---: | --- |
| Balance ID outside scope | 0.137 ms | Index lookup by ID with warehouse filter, 7 shared buffer hits |
| Balance content page (product and minimum physical quantity) | 0.400 ms | Warehouse-leading coordinate index, incremental sort, 49 hits |
| Filtered balance count | 0.597 ms | Product bitmap scan and scope/quantity filter, 173 hits |
| Availability content page | 0.532 ms | Product bitmap scan, warehouse filter and hash aggregation, 173 hits |
| Availability group count | 0.495 ms | Product bitmap scan and distinct warehouse count, 173 hits |

Query count is bounded independently of page size. Out-of-range pages skip content retrieval after the count. Group count and aggregate retrieval scan the qualifying set separately. Large warehouse sets, deep offsets and broader data distributions were outside this sample. Existing indexes were sufficient for the measured shapes. No migration or index was added.

### Changed files

- Added `InventoryQueryController`, `InventoryQueryService`, `InventoryQueryModels`, and `InventoryQueryRepository` in the inventory module.
- Added `InventoryQueryIntegrationTests`. Extended `SecurityIntegrationTests` so its route inventory admits exactly the three approved GET routes and continues checking that production controllers delegate to application services.
- Added `API_INVENTORY_BALANCE.md` and updated this report, `INVENTORY_BUSINESS_RULES.md`, `INVENTORY_API_DESIGN.md`, `AUTHORIZATION_MATRIX.md`, `INVENTORY_READINESS_CONTRACT.md`, `DATABASE_DESIGN.md` and `PROJECT_STRUCTURE.md`.

### Automated regression

`.\mvnw.cmd clean verify` from `backend` returned BUILD SUCCESS with **166 tests passed, zero failures, errors or skips**. The 160 baseline tests remain in the suite and six isolated PostgreSQL Testcontainers inventory tests exercise fractional and zero stock, nullable-batch uniqueness, reservations in balance fixtures, scoped product/location/batch totals, paging and filtering, warehouse and financial isolation, same-bearer revocation and data preservation. These fixtures exercise the read model directly through PostgreSQL and the HTTP API.

The first build attempt found the Phase 6.0 verification JVM holding the previous jar open on Windows. The identified verification JVM was stopped for the retry. The first completed suite then found the existing security architecture test fixed at 68 routes and three API packages. The test now verifies the 71 route total and the exact three GET-only inventory paths without removing the existing architectural checks. The subsequent complete suite passed.

### Persistent authenticated verification

The verified jar ran on `http://127.0.0.1:8080` against `jdbc:postgresql://localhost:5432/stockflow` on PostgreSQL 16.16. Flyway validated all 24 migrations and reported V24 current. Hibernate initialized with `ddl-auto=validate`. Read-only schema checks found 35 application tables, six system roles and 67 permissions.

Run `I61-09A846C66562` returned **RESULT PASS**. The masked local PowerShell prompt verified the existing administrator ID 20 and effective inventory and global warehouse grants. Balance list and existing-product availability returned HTTP 200 with empty pages. Detail by missing ID returned 404, invalid paging and financial selectors returned 400, and an inactive warehouse selector returned 403. The new session was revoked through logout and the same bearer returned 401. Final health was HTTP 200 UP.

Persistent inventory had zero balances, batches, reservations and movements before and after the run. There were no active warehouses. Populated responses, quantity precision, positive assigned-warehouse access, financial field omission on populated data and same-bearer assignment and permission revocation were verified against isolated PostgreSQL fixtures. The live run used the established masked-login workflow inline and created no new verifier file. Its absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase61-I61-09A846C66562.log`.

### Carry-forward requirements

Phase 6.2 still needs batch identity, expiry and metadata authorization decisions before exposing batch resources. Phase 6.3 still needs authoritative warehouse valuation, approved monetary precision, immutable posting evidence and implementation of the coordinated writer protocol. V24 and the Phase 6.0 domain guarantees remain the persistence baseline.

**Phase 6.1 verdict — PASS.** The authorized read-only scope passed the full regression and applicable persistent checks. The working tree contains only unstaged Phase 6.1 changes alongside the preexisting edits. Phase 6.2 remains pending.

## Phase 6.2 batch and expiry management

The starting checkout still pointed to `PRIVATE-RELEASE-LEDGER` for local `main`, `origin/main` and peeled `v0.5.0`. The Phase 6.0/6.1 work and script reorganization were present in the working tree. PostgreSQL started at V24 with 35 application tables, six roles and 67 permissions and no batch or stock rows or active warehouses.

`batches` maps to the existing `Batch` entity with bigint identity ID, required product, exact per-product `batch_number` (varchar 100), optional `manufactured_on` and `expires_on`, timestamps and optional audit actors. Unique (product_id, batch_number) serves exact lookup, and unique (id, product_id) backs compound foreign keys. A generated tracking flag requires product batch tracking. V24 already enforced expiry requirements and manufacture/expiry ordering. Neither a status nor an optimistic version is used. Reservations reference the batch through their balance. Balances, movements, receipt/issue lines, transfers and adjustments reference batch/product directly. Purchase and sales order lines have no batch column.

V24 allowed an update to valid new date values even when stock history used the batch. V25 adds a trigger rejecting changes to batch ID, product, exact number or dates, alongside non-updatable JPA mappings. No existing row is rewritten. A referenced batch remains protected from deletion by foreign keys. Corrections and public mutations are outside this phase.

Two GET routes read batch metadata with current `BATCH_READ` and a qualifying active-warehouse balance association. An existence predicate deduplicates batches in list results and counts. Unstocked and inaccessible batches return the same detail 404 as missing rows. Responses omit financial data and inventory totals. Exact batch matching keeps original case, whitespace, punctuation and leading zeros. Stored dates can be sorted. No business timezone, expiry-day boundary, near-expiry threshold or operational action policy has been approved. The reusable comparison takes an explicit business date and the existing balance/availability arithmetic is preserved. [Batch metadata API](API_BATCH_MANAGEMENT.md)

The internal `BatchRegistrationService` joins a caller transaction and requires effective `BATCH_MANAGE` plus warehouse scope. It takes the actor and product locks, validates present eligibility and dates, resolves identical metadata or rejects conflicts, and audits only new registration. Database uniqueness remains the final guard. `BatchRules` provides track/null, ownership and date checks that future writers can use with protected masters. Phase 6.3 still needs receiving authority, approved expiry policy, lock-order integration and atomic tests for registration with stock, ledger and valuation. [Transaction design](INVENTORY_TRANSACTION_DESIGN.md)

### Batch query sample

Single PostgreSQL 16 `EXPLAIN (ANALYZE, BUFFERS)` executions in a disposable database used 2,000 batches, 12,000 balances, six warehouses, 18 locations and 20 products. Scope covered two warehouses. The sampled product had 100 batches, of which 34 were visible.

| Query | Execution time | Observed access |
| --- | ---: | --- |
| Exact product and batch number | 0.038 ms | Batch identity unique index, six shared buffer hits |
| Scoped detail | 0.125 ms | Batch ID and balance batch indexes, six hits |
| Scoped expiry-sorted page | 0.534 ms | Indexed semi-join and sort, 329 hits |
| Scoped count | 0.743 ms | Indexed semi-join, 329 hits |

These are SQL execution samples excluding planning and HTTP overhead. The sample supports keeping the existing indexes. Unfiltered larger populations and other warehouse distributions were outside the sample.

### Phase 6.2 files

- Added `BatchRules`, `BatchRegistrationService`, `V25__protect_batch_history.sql` and `API_BATCH_MANAGEMENT.md`. Updated the Batch mapping and existing inventory query controller, models, service and repository.
- Extended inventory integration tests and the existing route inventory and migration count assertions. Updated the affected inventory design, authorization, mapping, schema and project structure docs.

### Automated verification

`.\mvnw.cmd clean verify` from `backend` completed with BUILD SUCCESS and **171 passing tests, zero failures, errors or skips**. The suite retained all 166 baseline tests and added five PostgreSQL Testcontainers batch tests. They verified scoped and deduplicated metadata, same-bearer assignment and role revocation, absence of financial fields and public mutation routes, exact identity and date validation, immutability and reference retention, one registration and one audit from competing transactions, rollback of batch and audit, and rejection after a concurrent product deactivation. Lock waits were observed with `pg_blocking_pids`. Populated tests used isolated fixtures and did not execute stock posting.

### Persistent verification

The rebuilt loopback backend connected to PostgreSQL 16.16 at `jdbc:postgresql://localhost:5432/stockflow`. Flyway validated 25 migrations and applied V25 to the existing V24 schema. Hibernate initialized with schema validation enabled. Read-only checks confirmed the enabled metadata trigger, 35 application tables, six roles and 67 permissions.

Run `B62-DA9CB682C17B` returned **RESULT PASS**. The registered administrator ID 20 authenticated through a masked local prompt. The live batch page returned HTTP 200 with an empty result and accepted expiry-date sorting. Missing batch detail returned 404, an inactive warehouse selector returned 403, invalid ID, page size and financial selectors returned 400, and public registration returned 405. Logout revoked the verification session and the same bearer returned 401. Final health was HTTP 200 UP. The empty persistent batch, balance, reservation and movement counts were unchanged. Populated and assigned-warehouse cases were verified in isolated PostgreSQL. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase62-B62-DA9CB682C17B.log`.

**Phase 6.2 verdict — PASS.** Source, migration, tests and documentation remain unstaged alongside the preexisting changes. The Task 5 release refs remain at `PRIVATE-RELEASE-LEDGER`. Phase 6.3 is pending.
