# Task 10 performance report

## Method and fixtures

Phase 10.4 uses Spring MockMvc against isolated PostgreSQL 16 Testcontainers. Application timings use `System.nanoTime` around a single authenticated request, including the Spring pipeline, service, SQL and response parsing. Fixture setup, approvals around the timed operations, and session creation are outside the timed request. Median is the midpoint of the two central samples for even sample counts. P95 uses nearest rank. A clean Maven run is the acceptance measurement.

The write fixture begins with one warehouse, product, location, valuation pool, and a 100-unit receipt. It runs 15 one-line TARGETED counts, drafts, and confirmed negative adjustments, each removing one unit. The first three mutation samples warm the fixture. The read fixture uses a completed single-attempt count with one correction and a warehouse with 15 sessions and 90 stocktaking audit events. Five reads warm each timed read path. All requests verify their expected status and the write scenario ends at 85 units with value 4,250,000.

The separate query-plan fixture uses 600 target attempts, 600 target audit events and 15,000 unrelated audit events. Late count pagination starts after row 500. The entity-filtered audit and count plans each request 21 rows to support a 20-row page with look-ahead. The late count page used existing count scope and lineage indexes at 0.181 ms. The entity-filtered audit page used the existing audit entity index at 1.301 ms. Each figure is one PostgreSQL plan execution and excludes application overhead.

## Observed contention and limitations

The integrated acceptance schedule holds a Goods Receipt transaction open while a count observation waits for its warehouse row lock. The test confirms the blocker with `pg_blocking_pids`, commits the receipt, and observes a stale-window HTTP 409 before recount. The pair duration includes posting, wait detection, scheduling and observation response. It does not measure lock wait alone.

These results describe local fixtures and small warm sample sets. They do not measure network latency, cache-cold production workloads, sustained throughput, or tail latency under production contention. The sparse-scope audit case can examine more candidate events than the entity-filtered fixture. The exercised lock schedules establish specific serialized outcomes. No index migration was justified by the measured plans.

## Acceptance measurements

| Scenario | Warm-ups | Samples | Median ms | P95 ms |
| --- | ---: | ---: | ---: | ---: |
| one-line-correction-draft | 3 | 12 | 87.803 | 133.462 |
| one-line-linked-adjustment-post | 3 | 12 | 63.598 | 75.892 |
| single-attempt-investigation | 5 | 20 | 27.587 | 33.898 |
| scoped-audit-first-page | 5 | 20 | 18.588 | 23.481 |

The forced receipt and observation pair completed in 193.411 ms. PostgreSQL confirmed the warehouse lock wait before release.

Focused evidence (private evidence: `backend/logs/task10-phase104-focused.log`) · Clean verification (private evidence: `backend/logs/task10-phase104-clean-verify.log`)
