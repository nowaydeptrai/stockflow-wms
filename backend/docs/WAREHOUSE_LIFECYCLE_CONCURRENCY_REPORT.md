# Warehouse lifecycle and concurrency report

## Scope and result

Phase 5.4 audited WarehouseService and LocationService, the exact PostgreSQL dependency queries, warehouse scope and assignments, Task 4 lock ordering, document triggers, inventory relations and append-only audit. It retains the ten warehouse/location routes and the independent location states under a warehouse. No production guard defect requiring a code or migration change was identified in the exercised scenarios. V24 remains current.

## Existing guards

| Guard | Blocking data | Preserved data |
| --- | --- | --- |
| Warehouse deactivation | Positive on-hand or reserved balance, an ACTIVE reservation joined through a balance in the warehouse, or an open receipt, issue, adjustment or either transfer endpoint on the header. | Locations, dormant assignments, zero balances, historical movements and completed/cancelled documents. |
| Location deactivation | Positive on-hand or reserved balance, an ACTIVE reservation joined through a balance at the location, or an open receipt, issue, transfer or adjustment line referencing the location. Checks both transfer endpoints. | Zero balances, historical movements and closed document lines. Other locations in the same warehouse remain independent. |

Open means DRAFT, PENDING_APPROVAL or CONFIRMED. A warehouse-only document with no line can block warehouse deactivation while it has no location-specific impact. An ACTIVE reservation still counts after its expiry time until the recorded state changes. Neither guard mutates inventory, reservations, documents, location ownership or assignments.

Database ownership constraints enforce (location_id, warehouse_id) on balances, movements and document lines. Transfer lines enforce both location/warehouse pairs. Batch/product and product tracking FKs protect the inventory dimension. Movements and audit rows reject UPDATE, DELETE and TRUNCATE, and completed documents and lines are protected by triggers. FKs preserve historical links when records exist. The APIs expose lifecycle transitions and preserve identities. [Inventory persistence and lock contract](INVENTORY_READINESS_CONTRACT.md)

An inactive parent gates operational location use but preserves each child status. Global administrative reads can still inspect the state. Location writes, including activation, require an active parent. Reactivating a parent preserves independently inactive locations.

## Transaction and concurrency assessment

- Warehouse/Location write transactions use READ COMMITTED. Warehouse metadata and status mutation takes the actor read lock before the warehouse row lock. Location mutation reuses that warehouse lock and then locks the owned location row for existing records. Visibility is rechecked after the warehouse lock, and business audit uses the same transaction. Optimistic versions and uniqueness still apply.
- Task 3 assignment mutation holds the applicable administration and target user locks, then affected warehouse rows by ascending ID. This places scope changes and warehouse writes in one ordering. The warehouse writer rechecks visible scope after waiting. An already-admitted writer can complete if it takes the warehouse lock first. Role and permission revocation applies to subsequent requests.
- Task 4 catalog coordination takes category advisory lock (941401, 1) before unit (941401, 2) and product row as applicable. Unit conversion and barcode writes share the relevant unit or product lock. Future posting must participate in those locks and warehouse/location locks, then enforce ordering around documents, valuation, balances and reservations.
- Existing PostgreSQL tests cover duplicate registration, concurrent stale and status edits, warehouse deactivation racing location creation/activation, assignment admission racing deactivation and assignment revocation while a scoped writer is waiting. The new lock-wait test uses separate authenticated HTTP/JPA transactions, observes PostgreSQL blocking via pg_blocking_pids, and verifies that the waiting location edit rejects a parent that became inactive and succeeds after a parent activates. There were no unexpected deadlocks in the tested scenarios.
- New isolated tests verify that stock in one location does not block an empty sibling or an independent warehouse, and a draft header with no lines blocks its warehouse but not a specific location. They preserve the balance and cancelled receipt. A separate rollback test transitions both location and warehouse and forces rollback, then verifies both statuses, versions and append-only audit counts. Existing tests cover reserved stock, active reservations, each open document type, historical lines/movements, both transfer endpoints and dormant assignments.

## Query assessment

Run `python backend/scripts/archive/task5/benchmark-phase54.py` from the repository root with Docker and the cached postgres:16 image. The script loads all current migrations in a network-isolated disposable PostgreSQL instance and extracts the guard SQL directly from both repositories. It checks results on five warm executions per case, then records EXPLAIN ANALYZE with buffers. The seed has 64 warehouses, 512 locations, 10,240 balances, 5,000 active reservations and 2,000 draft receipt headers and lines. No synthetic stock was written to the persistent database.

| Scope and case | Result | Measured PostgreSQL execution |
| --- | --- | ---: |
| Warehouse blocked by stock | true | 0.258 ms |
| Warehouse with zero balances and no active dependencies | false | 2.066 ms |
| Location blocked by stock | true | 0.226 ms |
| Location with zero balances and no active dependencies | false | 0.337 ms |

These are single warm EXPLAIN samples, useful for plan comparison rather than HTTP latency or production capacity. Each guard issues one EXISTS statement and materializes no entity graph. Blocked cases short-circuit the remaining branches. The warehouse balance predicate used uq_stock_balances_1; the location predicate used ix_stock_balances_1. The unblocked path used indexed receipt header or receipt item lookup. Location reservation checks used ix_stock_reservations_2. The unblocked warehouse reservation branch scanned 5,000 active reservation rows while joining to warehouse-filtered balances. Empty issue, adjustment and transfer fixture tables used sequential scans. This sample does not justify a new index. Review broader document and reservation distributions in Phase 5.5. Full plans are in backend/logs/task5-phase54-dependency-plans.json.

## Verification boundary

The full regression passed 160 tests with zero failures, errors or skips. Disposable authenticated run W54-D335FE378C25 passed lifecycle, scope, audit, cleanup and final health checks. It created no inventory or document fixtures.

**Phase 5.4 acceptance** PASS. Persistent run W54-76BA5077A266 returned RESULT PASS against http://127.0.0.1:8080 and stockflow PostgreSQL at localhost:5432 on V24 using admin ID 20. The absolute sanitized log is C:\Users\PC\Desktop\stockflow-wms\backend\logs\task5-phase54-live-W54-76BA5077A266.log. The persistent HTTP run confirmed creation, warehouse and location transitions, independent child status preservation, inactive-parent write restrictions, stale warehouse and location version rejection, assigned reads, cross-warehouse denial, read-only denial, and same-bearer assignment revocation. The verifier confirmed that preexisting warehouse and location records were preserved and final health returned HTTP 200 UP.

Read-only PostgreSQL reconciliation found warehouse fixtures 22 and 23, locations 7 through 9 and viewer 33 inactive. It confirmed six warehouse, nine location and two assignment audit events by administrator 20, zero fixture assignments and zero unrevoked refresh sessions for both administrator 20 and viewer 33. Both revoked bearers returned HTTP 401.

Positive stock, ACTIVE reservations, open documents, sibling and warehouse dependency isolation, historical reference preservation, concurrent status changes, warehouse activation/deactivation lock waits and atomic lifecycle/audit rollback were verified in isolated PostgreSQL tests. The persistent HTTP run used only dedicated master-data and access fixtures. The accepted baseline is 160 passing automated tests with zero failures, errors or skips, 48 combined catalog, warehouse and location endpoints, 24 Flyway migrations, 35 application tables, six system roles and 67 permissions. Phase 5.4 required no production application code, schema or permission change.

## Findings and boundaries

No critical, high or medium lifecycle defect was reproduced. The material gaps were evidence for sibling isolation, location metadata write lock waits in both parent directions and combined lifecycle/audit rollback. The new tests cover these cases. The warehouse reservation plan is a scaling observation. Future operational writers have yet to prove lifecycle, reservation and valuation race protection. Role revocation still cannot cancel transactions that already passed admission. Phase 5.5 must run integrated acceptance, broader scoped performance checks, Postman and release verification. [Task 5 implementation report](TASK5_IMPLEMENTATION_REPORT.md)

## Phase 5.5 performance follow-up

The isolated Phase 5.5 workload used 50,000 reservations with 500 ACTIVE. The clear warehouse guard used the existing reservation status index and joined 500 candidates against 50 scoped balances. The measured SQL median/P95 was 0.222/0.283 ms for the clear warehouse guard and 0.127/0.169 ms for the clear location guard. The original Phase 5.4 individual SQL samples remain 2.066 and 0.337 ms. Higher active cardinality, skew and cold-cache behavior remain unmeasured. No additional index or migration was justified by this workload. [Methods and plans](TASK5_FINAL_ACCEPTANCE_REPORT.md#isolated-postgresql-performance)
