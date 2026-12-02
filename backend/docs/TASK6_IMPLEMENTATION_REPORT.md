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

## Phase 6.3 atomic stock posting, ledger and valuation

The verified local and GitHub checkpoint was `PRIVATE-RELEASE-LEDGER` on `main`, with `v0.5.0` still at `PRIVATE-RELEASE-LEDGER`. The initial persistent database was PostgreSQL 16.16, Flyway V25, 35 application tables, six roles and 67 permissions. It held no batches, balances, reservations, movements or active warehouses. Untracked task briefs were preserved.

The user approved default VND with one configurable inventory currency, strictly positive base-unit receipt cost, 12-decimal authoritative value and HALF_UP proportional issue value, six-decimal immutable movement costs, and exact full depletion. The implementation derives the current average from the authoritative value and population quantity. After full depletion, the next receipt establishes a new average. Date-bearing batches fail closed pending operational expiry rules. Zero-cost receipts, returns, transfers, adjustments, reversal and reservation transitions remain unavailable.

`StockPostingService.receive` and `issue` accept a confirmed receipt or issue source line in a caller-owned writable READ COMMITTED transaction. Command fields are the warehouse, source header and line, original unit and positive original quantity. The locked source supplies the product, owned location, batch, canonical quantity and authorized receipt cost. The source invokes no document workflow or public controller. The existing scope, role and catalog grants are reused.

V26 adds `inventory_valuations`, `stock_posting_evidence` and `inventory_valuation_currency` without migrating business rows or duplicating the ledger. The valuation row reconciles to the sum of physical balances. A positive legacy opening without valuation is rejected. The first successful write pins one currency across all locations and warehouses. The existing null-safe balance uniqueness remains the first-row backstop. `stock_movements` retains the derived posting key and source uniqueness. The new immutable evidence stores exact applied conversion input and rule metadata, currency and the 12-decimal signed value delta. Identical retries return the stable original movement ID and quantity. Conflicts fail before a new movement. Movement, evidence, valuation, balance and quantity-only audit share the same commit.

Implemented lock order is actor, shared unit advisory key, product, applicable partner, existing batch, warehouse, owned location, valuation key, source header and line, then balance. Warehouse scope and locked resource identities are rechecked. Scope is enforced before a replay result. The engine consumes an existing line batch relationship. A future caller needing new batch creation must coordinate registration and source preparation in the surrounding transaction. Future multi-line document operations must acquire the complete globally ordered lock set. [Posting contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md) · [Approved valuation rules](INVENTORY_VALUATION_POLICY.md)

Added the posting service, JDBC posting adapter, moving average arithmetic, V26 migration, unit tests and posting integration scenarios in the PostgreSQL inventory suite. Updated the existing persistence inventory assertion to cover the three new tables.

### Isolated PostgreSQL evidence

The posting suite exercised approved receipts and ordinary issues through the internal service. It reconciled balances and ledger quantities to the warehouse pool, verified reserved quantity protection, checked exact depletion and restart, and replayed old conversion and valuation evidence after newer changes. Independent connections observed lock waits for competing receipts, issues, equivalent and conflicting replays, product/warehouse/location changes, batch registration and unit-conversion retirement. Fault injection at balance, valuation, movement, evidence and audit boundaries rolled back the transaction before a successful retry. Caller rollback also removed coordinated batch registration, stock changes and audit. No posting REST route was added.

A disposable V25 migration rehearsal seeded one legacy balance with 7.125000 physical, zero reserved and a 9.750000 coordinate cost. Applying V26 preserved all three values and created zero rows in the valuation, evidence and currency tables. Separate posting tests rejected an unvalued positive opening balance.

The final isolated sample timed 20 committed transactions on one warehouse/product/coordinate with 12 receipts and eight issues. Median was 42.757 ms and nearest-rank P95 was 46.508 ms. Two additional requests were rejected as expected and there were zero unexpected sample errors. These are local application transaction samples including commit, excluding fixture setup and HTTP. Indexed lookups use the existing balance and posting constraints and the new warehouse/product and movement primary keys. Independent PostgreSQL lock-wait tests verified coordination without estimating production capacity.

The final `.\mvnw.cmd clean verify` completed with **185 passing tests, zero failures, errors or skips**. It retained the 171 baseline cases and added 12 isolated posting integration tests and two arithmetic tests. The final build includes the currency pin and locked document version check.

### Persistent compatibility and acceptance

The verified jar connected to persistent PostgreSQL 16.16, validated all 26 Flyway migrations, applied V26 and initialized Hibernate with schema validation enabled. SQL confirmed 38 application tables, six roles and 67 permissions. Batches, balances, movements, reservations, valuation, posting evidence and currency rows remained at zero. The loopback backend finished at HTTP 200 UP.

Authenticated run `P63-CA5E44B31573` returned **RESULT PASS** against the backend at `http://127.0.0.1:8080` and persistent PostgreSQL `stockflow` at `localhost:5432` on V26. Login and identity returned HTTP 200 for `admin`, ID 20, with effective inventory, batch, financial read and global warehouse grants. Balance list, availability and batch list returned HTTP 200 with authorized empty pages. Both missing-resource detail checks returned HTTP 404. The response envelopes matched their allowlists, financial selectors returned HTTP 400, and inactive warehouse access returned HTTP 403. Populated response field protection was verified in isolated PostgreSQL.

Logout returned HTTP 200, the same bearer then returned HTTP 401, and PostgreSQL confirmed revocation of the new verification session family. Before and after fingerprints matched for all seven inventory tables, which each contained zero rows. Final backend health was HTTP 200 UP. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase63-P63-CA5E44B31573.log`. The earlier run `P63-84490A1A0DE7` timed out and remains recorded as a failed verification attempt.

V26 introduced three application tables.

| Table | Purpose |
| --- | --- |
| `inventory_valuation_currency` | Pins one configurable inventory currency across all valuation pools and posting evidence. |
| `inventory_valuations` | Holds authoritative inventory value at 12 decimals and reconciled physical quantity per warehouse and product. |
| `stock_posting_evidence` | Preserves immutable movement-linked conversion and replay inputs, currency and signed value delta. |

**Final Phase 6.3 baseline.** 185 tests passed with zero failures, errors or skips. PostgreSQL has 26 successful Flyway migrations, 38 application tables, six system roles and 67 permissions. The API exposes five public Inventory and Batch read endpoints and 53 combined business endpoints. Isolated PostgreSQL verified stock posting, valuation, replay, concurrency, rollback and reservation protection.

**Phase 6.3 verdict — PASS.** The internal posting foundation is ready for Phase 6.4 integration with reservation state transitions and reservation-backed posting under the same transaction and lock protocol. Operational expiry rules, zero-cost receipts, foreign exchange, transfers, adjustments, returns and reversals remain deferred. Phase 6.4 has not started. All Phase 6.3 changes remain unstaged, and no commit, push or tag was created.

## Phase 6.4 stock reservation management

The checkout remained on `main` at the published intermediate checkpoint `PRIVATE-RELEASE-LEDGER`. Phase 6.3 code and evidence were present as unstaged changes, with the 185-test and authenticated V26 baseline verified. Persistent `stockflow` on PostgreSQL 16.16 had 26 successful migrations, 38 application tables, six roles, 67 permissions and no inventory rows at inspection.

V12 `stock_reservations` supplies a bigint identity, balance and sales-line foreign keys with composite product consistency, positive `numeric(20,6)` original quantity, current status, optional `expires_at`, audit metadata and version. Warehouse, location and batch derive from the stored balance. There are indexes by balance, source line and status/expiry. There was no durable operation identity or independent partial quantity. V27 adds `stock_reservation_operations` for a UUID-keyed append-only action, reservation, actor, timestamp and unique consumption movement link. It protects existing reservation coordinates and source line ownership and retains terminal history without rewriting data.

Internal create and full release use scoped, source-bound commands. Creation requires an existing eligible balance and a confirmed sales line with sufficient balance availability and uncommitted line demand. Release can resolve commitments against an inactive product or location or a cancelled source within an active warehouse. It leaves the original reservation quantity intact. Full consumption checks the linked issue line and runs the original posting mechanism with a single joint physical/reserved update. It commits state, movement, conversion and valuation evidence, reservation evidence and audit together. No new public endpoints or permissions were introduced. Partial operations, expiry processing and dated-batch operational policy remain deferred.

Reservation reconciliation reports stored reserved quantity and the sum of ACTIVE reservations, including legacy timed rows. Reservation writes reject a discrepancy. No repair is performed. The original quantity determines remaining quantity while ACTIVE, and terminal outcomes reduce it to zero. Create and release preserve physical quantity, valuation and ledger history. Consumption applies the approved current warehouse/product VND-default valuation policy.

Phase 6.4 changed the inventory application and JDBC writer code, added V27 and extended the PostgreSQL inventory and migration suites. The existing masked read verifier can run against V27 using `-Phase 64`. No sales or issue workflow or stock history query was added. [Posting integration contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

### Isolated query sample

In a disposable PostgreSQL 16 database loaded through V27, `EXPLAIN (ANALYZE, BUFFERS)` used 1,000 balances and 12,000 reservations, including 4,000 ACTIVE rows. The sales-line quantity lookup used its existing index and took 0.241 ms with 17 shared buffer hits. One balance reconciliation used existing balance and reservation indexes and took 0.171 ms with 17 hits. The owned reservation row lock used the reservation primary key and took 0.076 ms with four hits. These are single SQL execution samples excluding planning, HTTP and application commit time. The concurrency suite observes lock waits with independent transactions. No new performance index was needed.

### Regression and isolated reservation verification

`.\mvnw.cmd clean verify` returned BUILD SUCCESS with **191 tests passed, zero failures, errors or skips**. The 185 previous cases remained, and six new PostgreSQL cases exercised receipts followed by scoped reservations and exact full release or issue. They checked ordinary issue protection, source ownership, scope and permission rejects, conflicting and repeated requests, replay of concurrently duplicated actions, release versus consumption, reservation creation versus ordinary issue, caller rollback and reconciliation. The historical protection test rejects mutation and deletion of terminal history and reparenting of a referenced source line. The final suite also retains the earlier warehouse/location deactivation and posting rollback tests. Separate Phase 6.4 fault injection at every reservation-specific persistence boundary and every lifecycle interleaving were outside this run.

### Persistent verification and acceptance

The tested jar connected to persistent PostgreSQL 16.16, validated and applied V27, and initialized Hibernate with schema validation enabled. Preflight run `P64-459173F95B5D` confirmed 27 successful Flyway migrations, 39 application tables, six system roles and 67 permissions. All eight inventory table fingerprints matched and were empty. Backend health returned HTTP 200 UP. The preflight log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase64-P64-459173F95B5D.log`. The five Inventory and Batch read routes and 53 combined business endpoints are unchanged.

Completed authenticated run `P64-1A3C069C32C3` returned **RESULT PASS** against `http://127.0.0.1:8080` and persistent PostgreSQL `stockflow` at `localhost:5432` on V27. Administrator `admin`, ID 20, authenticated and had the expected inventory, batch, financial read and global warehouse grants. Balance list, availability and batch list returned HTTP 200 with allowlisted fields and empty scoped results. Both missing-resource detail checks returned HTTP 404. The inactive warehouse selector returned HTTP 403, while invalid paging and financial selectors returned HTTP 400. The unimplemented public reservation mutation returned HTTP 404. Isolated PostgreSQL tests provide the populated response and reservation mutation evidence.

Logout returned HTTP 200, the revoked bearer returned HTTP 401, and PostgreSQL confirmed revocation of the new verification session family. All eight inventory table fingerprints matched and each table remained empty. Final health was HTTP 200 UP. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase64-P64-1A3C069C32C3.log`.

**Final Phase 6.4 baseline.** 191 automated tests passed, including all 185 baseline tests, with zero failures, errors or skips. The project has 27 successful Flyway migrations, 39 application tables, six system roles, 67 permissions, five public Inventory and Batch read endpoints and 53 combined business endpoints. V27 introduced `stock_reservation_operations`, which preserves append-only replay evidence for creation, full release and full consumption and links consumption to the committed posting evidence. Isolated PostgreSQL verified these operations, reconciliation, atomic reservation-backed posting, competing transactions and caller rollback. Persistent verification exercised authenticated reads and inventory preservation.

**Phase 6.4 verdict — PASS.** The reservation foundation is ready for Phase 6.5 to build on. Partial release and consumption, automatic and manual expiration, operational batch expiry and near-expiry rules, and return, transfer, adjustment and reversal policies remain deferred. Future document workflows must integrate the same transaction and lock protocol. Existing production-hardening requirements remain open. Phase 6.5 has not started. Changes remain unstaged, and no commit, push or tag was created.

## Phase 6.5 stock movements and ledger queries

Local and remote `main` still pointed to `PRIVATE-RELEASE-LEDGER` at inspection. The accepted Phase 6.3 and 6.4 work and user task briefs remained in the working tree. Persistent PostgreSQL 16.16 at localhost:5432 held V27 with 39 application tables, six roles, 67 permissions and zero rows in all eight inventory tables. The accepted Phase 6.4 authenticated run was `P64-1A3C069C32C3`.

The existing append-only `stock_movements` table remains the ledger. Its ID, coordinate, type, signed quantity, polymorphic source IDs, unique posting key, actor, six-decimal cost and `created_at` are stored at posting. There is no independent business timestamp or stored balance-after field. Composite location/warehouse and batch/product foreign keys preserve ownership. The posting key and source/type tuple are independently unique. V26 evidence supplies original unit, base unit, quantity, conversion definition/version, factor and the immutable 12-decimal value delta. V27 links a reservation-backed issue once by unique movement ID. Create and release actions contribute no economic movement. Legacy records without evidence expose unknown conversion details.

`GET /api/v1/inventory/movements` and `GET /api/v1/inventory/movements/{id}` add two quantity-only routes. `INVENTORY_READ` and active warehouse scope apply before both page and count. Historical inactive product and location references remain visible in-scope. A source grant is required to reveal or filter its stored identifiers. Reservation trace requires the issue, sales and reservation grants. Detail hides absent and inaccessible movements behind HTTP 404. The interval is half-open with offset-bearing, microsecond-precision inputs. Posting timestamp and ID determine stable order within a read snapshot. [Stock movement API](API_STOCK_MOVEMENT.md)

Internal warehouse/product reconciliation uses one read statement and the same warehouse scope. It compares physical, reserved/ACTIVE reservation, ledger and valuation quantities. A verified opening and complete evidence are required to state that ledger history reconciles. Detectable differences are discrepancies. Missing necessary evidence yields insufficient history, and no correction is written. Phase 6.6 still requires an approved financial projection on immutable 12-decimal applied value and six-decimal ledger cost with separate authorized access. Existing expiry, reservation, financial and document workflow deferrals remain in effect.

Added the stock movement controller, query service, DTOs and JDBC projection, its API documentation, and scoped PostgreSQL regressions. Extended the existing verification script to accept `-Phase 65`. V27 remains the latest migration. Public Inventory routes total seven and combined business endpoints total 55.

### Isolated query plans

Disposable PostgreSQL 16 fixtures held 30,000 movement rows and 15,000 posting-evidence rows across 20 products and four warehouses. The sampled two-warehouse product and timestamp range matched 109 movements. An initial join-before-page query took 2.208 ms with 253 shared buffer hits and scanned the evidence table. Selecting the 20 authorized page rows before joining took 0.219 ms with 145 hits and used 20 evidence primary-key probes. The existing movement product/warehouse/time index served the page and count. The scoped count ran in 0.137 ms with 82 hits, scoped detail in 0.058 ms with nine hits and exact posting-key lookup in 0.036 ms with three hits. These are individual SQL samples, excluding planning, HTTP and application transaction time. The fixture has no reservation-operation rows; the populated link was verified in the integrated tests. No index or schema migration was added.

### Regression and populated history

`.\mvnw.cmd clean verify` returned BUILD SUCCESS with **194 tests passed, zero failures, errors or skips**. Three PostgreSQL Testcontainers cases extended the 191-test baseline. The integrated scenario used real receipt, ordinary issue and reservation-backed issue services. It verified the six-decimal signed quantity, unchanged replay, source and key lookups, no duplicate movements from reservation lifecycle actions, direct conversion evidence after a definition update, reservation-backed trace, financial field omission, immutable historical rows and unchanged read-side inventory state. Reciprocal evidence survived definition retirement in a separate multi-batch, multi-location and multi-warehouse case. Scoped reconciliation covered complete history, exact depletion, legacy/incomplete evidence, discrepancy and unauthorized warehouse cases. The legacy fixture used direct inserts solely to verify historical visibility and missing evidence. It checked half-open bounds, equal timestamp ordering, pagination totals, and same-bearer assignment and role revocation.

The initial run caught an incorrectly scoped reconciliation fixture. The corrected test grants that fixture its explicit warehouse assignment. Production scope rules were preserved. The final run includes the page-first query optimization and microsecond timestamp validation.

### Persistent verification and acceptance

Completed authenticated run `P65-43A9A209C7F3` returned `RESULT PASS` against the rebuilt backend at `http://127.0.0.1:8080` and persistent PostgreSQL `stockflow` at `localhost:5432`. It verified Flyway V27 with 27 successful migrations, 39 application tables, six system roles and 67 permissions. The sanitized log is at `C:\Users\PC\Desktop\stockflow-wms\backend\logs\task6-phase65-P65-43A9A209C7F3.log`. Run `P65-9486090D6E2C` recorded the earlier preflight.

Administrator login and identity both returned HTTP 200 for `admin` (ID 20), and the expected inventory, batch, financial and warehouse grants were present. All seven public Inventory APIs were checked. Balance, availability, batch and movement lists returned HTTP 200 with empty authorized results and passed their page field allowlists. Missing balance, batch and movement details returned HTTP 404. Requests for an inactive warehouse were denied with HTTP 403, including the movement list. Invalid pagination, an unpaired movement date bound, and financial sort and filter selectors returned HTTP 400. Anonymous inventory access returned HTTP 401.

All eight fingerprints remained unchanged for `batches`, `stock_balances`, `stock_movements`, `stock_reservations`, `inventory_valuations`, `stock_posting_evidence`, `inventory_valuation_currency` and `stock_reservation_operations`. Each table had zero rows. Populated history, scoped movement detail and financial field omission on populated responses were exercised in isolated PostgreSQL. Logout returned HTTP 200, the verification session family was revoked, the revoked bearer returned HTTP 401 and final backend health returned HTTP 200 UP.

**Phase 6.5 verdict — PASS.** The accepted baseline is 194 passing tests with zero failures, errors or skips, 27 migrations, 39 application tables, six system roles, 67 permissions, seven public Inventory APIs and 55 combined business endpoints. Existing deferred policies remain open. Phase 6.6 has not started.

## Phase 6.6 inventory valuation and costing

The Phase 6.5 gate was satisfied by authenticated run `P65-43A9A209C7F3`. The log confirms preserved inventory fingerprints, session revocation, revoked bearer HTTP 401 and final health HTTP 200 UP. The repository checkpoint was `PRIVATE-RELEASE-LEDGER`, with the accepted Task 5 release at `PRIVATE-RELEASE-LEDGER` and later inventory phases in the working tree.

Phase 6.6 adds `GET /api/v1/inventory/valuations`, taking the count to eight public Inventory reads and 56 combined business endpoints. The route requires effective `INVENTORY_READ` and `INVENTORY_COST_READ`. The existing matrix grants cost reads to ADMIN and ACCOUNTANT and seeded global operational warehouse rights to ADMIN only. Scope, filters, count and page run in one read-only snapshot. The seven existing Inventory read contracts and catalog sale-price protection are preserved. No grants or migrations were added. [Inventory valuation API](API_INVENTORY_VALUATION.md)

The V26 warehouse/product primary key remains the sole valuation identity. Its authoritative `numeric(26,6)` physical quantity includes reserved units and its `numeric(40,12)` value includes every location and batch in the warehouse. The current average is derived at six decimals. The singleton currency configuration pins VND by default and uses foreign keys from both valuation and posting evidence. The immutable `stock_movements.unit_cost` is the six-decimal snapshot, and `stock_posting_evidence.value_delta` stores the signed 12-decimal applied value. Partial issues use HALF_UP at 12 decimals. Full depletion removes the exact remaining value and the next receipt starts a new average.

Internal financial reconciliation distinguishes detectable quantity/value differences from incomplete opening, pool or historical evidence. Its one SQL statement aggregates signed quantity and immutable value history, sums physical balances and reads the pool. It uses the same financial permission and active warehouse scope as the public read. A missing pool never becomes a synthetic zero-valued row. Public summaries and financial movement history require separately approved contracts.

### Isolated query plan sample

A disposable PostgreSQL 16 schema used 40,000 pools, 320,000 movements and 320,000 matching evidence rows across 20 warehouses and 2,000 products. The two-warehouse page (size 20, offset 100) used the valuation primary key and took 0.089 ms. Count of 4,000 scoped rows used an index-only scan and took 0.864 ms. One pool lookup took 0.040 ms. Reconciliation over eight movements took 0.245 ms with eight evidence primary-key probes and a synthetic composite balance index. The production balance schema has a product index and warehouse-leading coordinate uniqueness. These samples exclude HTTP and application time and do not establish production capacity. No index migration was introduced.

### Deferred work

Public financial summaries, historical movement-cost endpoints, supplier and customer returns, transfers, internal relocation, adjustments, reversals, zero-cost receipts, unsupported legacy openings, operational batch expiry boundaries, near-expiry rules, FEFO allocation, partial reservation release and consumption, and automatic reservation expiry remain deferred.

Phase 6.7 needs to audit transaction boundaries and cross-service lock order under concurrent posting, reservation creation, release and consumption. It also needs to verify replay protection, source ownership, warehouse and product lifecycle coordination, financial authorization, ledger and evidence immutability, database constraints, quantity and value reconciliation, atomic rollback and existing production-hardening requirements.

### Isolated valuation evidence

The new PostgreSQL scenario posted 100 units at 50,000 VND and 50 units at 60,000 VND across two locations and two batches, for a shared pool of 150 units and 8,000,000 VND. A 40-unit issue applied exactly 2,133,333.333333333333 VND, and the two remaining location issues applied 3,200,000.000000000000 VND and 2,666,666.666666666667 VND. The pool reached zero quantity and value. A subsequent 20 units at 70,000 VND established a 1,400,000 VND pool. The historical 53,333.333333 VND unit cost and applied issue value stayed unchanged. The second warehouse held a separate 7,000,000 VND pool. The same bearer lost visibility after warehouse assignment removal and received HTTP 403 after role removal.

A second PostgreSQL case held an in-flight higher-cost receipt and reservation-backed issue in one transaction. The concurrent financial reconciliation returned the old committed 5,000,000 VND pool with no discrepancy. Caller rollback restored the reservation and original value. Committed retry applied exactly 1,600,000 VND once at the updated average and reconciled 120 units and 6,400,000 VND. The preserved Phase 6.3 and 6.4 tests exercise writer lock waits, duplicate postings, competing issues, reservation release and evidence/audit rollback. The rounding unit test also covers a proportional value below half of the 12-decimal quantum, exact residual depletion and overflow rejection.

### Regression and persistent acceptance

`.\mvnw.cmd clean verify` finished with BUILD SUCCESS. All 194 baseline tests remain, with 197 passing in total and zero failures, errors or skips. The original batch fixture required expiry and was corrected to exercise supported undated batches. The exact route inventory test now includes the eighth Inventory GET while continuing to check API package and controller dependencies.

The rebuilt backend connected to PostgreSQL 16.16 at `localhost:5432/stockflow`, validated all 27 Flyway migrations and initialized Hibernate with schema validation. Preflight `P66-184931102BA8` confirmed V27, 39 application tables, six roles, 67 permissions, eight unchanged empty inventory tables, anonymous valuation HTTP 401 and final HTTP 200 UP. The sanitized preflight log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase66-P66-184931102BA8.log`.

Authenticated run `P66-129B0846CA26` returned `RESULT FAIL`. Administrator `admin` (ID 20) authenticated with the expected grants and the eight Inventory read routes passed their empty-list or missing-detail checks. The verifier then submitted an empty warehouse filter during the positive scoped valuation check because the database has zero active warehouses. The run revoked its session family, received HTTP 401 when it reused the bearer, preserved all eight fingerprints and finished with HTTP 200 UP. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase66-P66-129B0846CA26.log`.

The corrected verifier omits `warehouseId` when no active warehouse exists and asserts an empty product-filtered page. It retains the explicit warehouse and product check when an active warehouse exists. Inactive warehouse denial, invalid selector and page-size checks, and revocation checks run independently of that branch. Every HTTP check requires its exact expected status, and transport errors fail verification.

Authenticated regression run `P66-95F0A810E685` returned `RESULT PASS` at `http://127.0.0.1:8080` against persistent `stockflow` at `localhost:5432`. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase66-P66-95F0A810E685.log`. Login and identity returned HTTP 200 for `admin` (ID 20) with the expected grants, including `INVENTORY_READ` and `INVENTORY_COST_READ`. All five lists returned HTTP 200 with empty pages and passed field allowlists. The three missing detail requests returned HTTP 404. The product-filtered valuation page was empty, inactive warehouse requests returned HTTP 403, and unsupported selectors and invalid page sizes returned HTTP 400. Populated financial authorization, warehouse isolation and quantity-only response contracts were verified in isolated PostgreSQL.

All eight persistent inventory tables remained empty with unchanged fingerprints. Logout returned HTTP 200, the verification session family was revoked, the revoked bearer returned HTTP 401 for batch and valuation reads, and final health returned HTTP 200 UP.

**Phase 6.6 verdict — PASS.** The accepted baseline is 197 passing tests, including all 194 prior tests, with zero failures, errors or skips, 27 Flyway migrations, 39 application tables, six system roles, 67 permissions, eight public Inventory read endpoints and 56 combined business endpoints. The documented audit can proceed in Phase 6.7.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-phase63-read-local.ps1 -Phase 66
```

## Phase 6.7 concurrency, idempotency and security audit

The Phase 6.6 authenticated acceptance baseline was confirmed using `P66-95F0A810E685`. A fresh read-only catalog check confirmed persistent PostgreSQL 16.16 on `localhost:5432/stockflow`, V27, 39 application tables, six roles, 67 permissions and zero active warehouses.

The audit reproduced one missing coordination edge in batch registration. The existing product lock was acquired without the shared unit key used by posting. Registration now takes that key before the product lock and validates its writable READ COMMITTED caller transaction. The new regressions verify actual PostgreSQL blocking and atomic valuation during receipt versus reservation consumption. The public API inventory, schema and costing policy remain at their accepted contracts. [Inventory concurrency and security audit](INVENTORY_SECURITY_CONCURRENCY_AUDIT.md)

Maven `clean verify` passed 199 tests, including all 197 baseline tests, with zero failures, errors or skips. Preflight `P67-7AC9B43E2C71` passed after Flyway and Hibernate validation. All eight inventory fingerprints matched and final health returned HTTP 200 UP. The log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase67-P67-7AC9B43E2C71.log`.

Authenticated run `P67-05CC3BB2C102` returned `RESULT PASS` against `http://127.0.0.1:8080` and persistent `stockflow` at `localhost:5432`. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase67-P67-05CC3BB2C102.log`. Administrator `admin` (ID 20) had the expected grants. All eight read routes passed, including the zero-active-warehouse valuation case, inactive scope rejection and field allowlists. All eight fingerprints matched, the verification session family was revoked, the revoked bearer returned HTTP 401, and final health was HTTP 200 UP.

**Phase 6.7 verdict — PASS.** The accepted baseline is 199 passing tests with zero failures, errors or skips, 27 successful migrations, 39 application tables, six system roles, 67 permissions, eight Inventory read endpoints and 56 business endpoints. The isolated regressions verified the I67-01 correction and receipt/consumption replay. No unresolved material Critical or High findings were identified within the approved audit scope. The final Task 6 integration, reconciliation, benchmark and release checks remain for Phase 6.8. [Audit and Phase 6.8 readiness](INVENTORY_SECURITY_CONCURRENCY_AUDIT.md)

## Phase 6.8 final integration and acceptance

The golden Testcontainers scenario reconciled to 20 units and 1,600,000 VND after exact depletion and a fresh receipt. It verified six movements with evidence, four reservation operations, ten business audit records and replay without duplicate effects. Maven `clean verify` preserved all 199 prior tests and passed 200 with zero failures, errors or skips. V27, 39 application tables, six roles, 67 permissions, eight Inventory reads and 56 business endpoints remain current.

Preflight `P68-C3A69225B2E4` confirmed Flyway and Hibernate validation. Authenticated run `P68-5FCBCB5E0671` returned `RESULT PASS` for administrator `admin` (ID 20), all eight read routes, zero-active-warehouse handling, validation, authorization and field checks. The eight inventory fingerprints matched. The verification session family was revoked, the revoked bearer returned HTTP 401, and final backend health was HTTP 200 UP. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase68-P68-5FCBCB5E0671.log`.

**Phase 6.8 verdict — PASS. Task 6 overall verdict — PASS.** The final report records the integrated and persistent evidence, performance limits, static Postman validation and future workflow contracts. No unresolved material Critical or High findings were identified within the approved Task 6 scope. Task 6 is ready for an authorized v0.6.0 release and for Task 7 development. [Final acceptance](TASK6_FINAL_ACCEPTANCE_REPORT.md)
