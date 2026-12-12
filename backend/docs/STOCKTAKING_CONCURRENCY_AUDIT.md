# Stocktaking concurrency audit — Phase 10.1

Stocktaking writes acquire the existing actor lock, then the active warehouse lock, then the count session lock where applicable. Scope writes first acquire the shared unit lock, ordered product locks and ordered batch share locks between the actor and warehouse locks. This ensures the foreign-key checks do not wait on a posting that already holds a product lock and is waiting for the warehouse. FULL creation rechecks its candidate coverage after acquiring the warehouse lock. Stocktaking takes no valuation pool, reservation, or balance write locks. It reads coordinate metadata and economic evidence while holding the warehouse lock. Accepted receipt, issue, transfer and adjustment posting take the warehouse lock before economic writes. The path introduces no reversal of I67-01. Warehouse locks are held for short database transactions only, never across the five-minute physical observation window.

The opening statement reads quantity, balance identity, and movement count from one statement snapshot. Observation checks those coordinate markers while holding the same warehouse lock. Latest status uses a read-only REPEATABLE READ snapshot. The movement count detects net-zero movement sequences. A different balance identity detects first creation. No ledger, reservation, or valuation writes occur in a count transaction.

The PostgreSQL schedule submits a counter's observation while an adjustment transaction holds the warehouse lock. It checks pg_blocking_pids before releasing the adjustment, then expects HTTP 409 and STALE. Additional cases exercise net-zero posting, first balance creation, and audit failure rollback. This schedule covers the exercised orderings. Recount and adjustment-handoff races belong to Phase 10.2.

See the implementation report for verified run results.

## Phase 10.2 lock and rollback evidence

Review and closure take actor, warehouse, and count session locks. Recount and draft creation also take the established I67-01, product, and batch locks before warehouse acquisition. Existing adjustment posting takes its own canonical resources, valuation pools, and document locks and checks the linked observation before economic writes. The shared warehouse lock serializes count review, adjustment generation, cancellation, and posting. A correction UUID can be claimed by only one committed request. The late conflict path checks current authorization and rolls back provisional draft, numbering, linkage, and audit.

The PostgreSQL duplicate schedule observes a lock wait while the first request has an uncommitted draft and link, then verifies identical receipts. Other cases exercise review independence, expiry and recount, cancellation and replacement, stale evidence, existing reservation rejection, and a failure injected between draft creation and link persistence.

## Phase 10.3 read consistency and query plans

Investigation and operational audit read in one REPEATABLE READ transaction per request. An isolated test pins a read snapshot while a concurrent writer commits a count observation and audit metadata. Both projections retain the original view inside that snapshot and see the committed changes in a subsequent request. Other tests compare business and audit fingerprints across read probes.

The isolated focused suite used PostgreSQL with 600 target count attempts, 600 target audit events, and 15,000 unrelated audit events. With limit 20, each plan returned 21 rows so the caller could detect another page. The late count page used existing stocktaking session and lineage indexes and took 0.187 ms in PostgreSQL. The entity-filtered audit page used the existing audit entity index and warehouse primary key and took 1.007 ms. These are representative single-plan execution times from local fixtures. General audit queries with sparse scope may scan more candidate events. Neither measured shape justified an index migration. Focused evidence (private evidence: `backend/logs/task10-phase103-focused.log`)
