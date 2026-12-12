# Task 11 performance report

## Phase 11.7 scope and method

The Phase 11.6 executable supplies the baseline. The harness starts a separate loopback application and a disposable PostgreSQL 16 database for each run, applies Flyway through V42, and uses isolated administrator sessions. The persistent development database is outside the benchmark. The fixture has a hot warehouse, eleven smaller warehouses, mixed units and batch tracking, duplicate product lines, reservations, valuation pools, historical ledger traffic and stocktaking attempts. The harness also creates and posts receipt and issue evidence via the application. [Harness](../scripts/verification/benchmark-phase117.ps1) · [Fixture](../scripts/verification/phase117-fixture.sql.txt)

Each workload uses five warm-ups and 30 sequential measured authenticated HTTP requests. The total time includes response consumption. Median and nearest-rank P95 describe that sample set. PostgreSQL statement counts, planning time, and execution time come from the isolated application's role in `pg_stat_statements`. Mean time to headers minus mean PostgreSQL execution and planning time approximates non-SQL overhead. It includes application processing, database transport, and local HTTP scheduling. It does not independently isolate JVM request time. Process CPU and peak sampled working set and private memory are process-level observations. A separate pass collects executed query plans with PostgreSQL `auto_explain`, with buffer metrics and per-node timing disabled. Plan collection is outside the latency samples.

The concurrency schedule holds the target warehouse row in another transaction while a genuine Goods Receipt posts. The harness observes an application backend waiting on that lock and queries the same inventory valuation while the writer is pending. It checks the old quantity and value before commit and the exact posted delta after commit. This schedule demonstrates the tested interaction on the same coordinate.

## Fixture and baseline observations

The host was Windows with an AMD Ryzen 7 4800H, 8 physical cores, 16 logical processors and 63.42 GiB RAM. Docker exposed 16 CPUs and 31.1 GiB RAM. The database ran PostgreSQL 16.16 and the Java 21 application used a 256–768 MiB heap. The accepted baseline JAR was `120DBFAA093CB3E0BFB6708EAC07896E52D4D2A79393B757BD5601351D1F547D`. Environment record (private evidence: `backend/logs/task11-phase117-baseline-environment.log`)

The measured fixture contained 12 warehouses, 24 locations, 240 products, 120 batches, 5,760 balances, 2,880 valuation pools, 9,602 scoped purchase orders plus 12 unscoped legacy reference headers, 19,202 purchase lines, 9,601 sales orders, 19,201 sales lines, 3,841 reservations, 10,122 movements, 1,200 stocktaking sessions and 7,200 coordinates. Before the timed concurrency schedule there were two Goods Receipts, one posted and one prepared, and one posted Goods Issue. The two real posting movements sit alongside 10,120 synthetic legacy movements. Warehouse 1 carries 6,000 seeded orders per family and 8,100 legacy movements. The deep movement page is reached through 30 actual cursor continuations of 100 rows each. Fixture counts (private evidence: `backend/logs/task11-phase117-baseline-fixtures.json`)

The baseline plan ran lateral receipt evidence 9,602 times and issue evidence 9,601 times even when a 50-row first page was requested. In the purchase plan the legacy evidence branch also repeated the Warehouse bitmap scan for every candidate. Broad Dashboard returned HTTP 503 in 27 of 30 samples. This baseline's Dashboard median and P95 include timed-out responses. Baseline timings (private evidence: `backend/logs/task11-phase117-baseline-timing.csv`) · Executed plans (private evidence: `backend/logs/task11-phase117-baseline-plans.log`)

The optimization limits order-header selection before evidence processing only for the ORDER projection when admission is based on creation date. It uses the same warehouse/order cursor tuple and overflow look-ahead. Posting-date cohorts and grouped or line projections still evaluate the complete eligible population. A separate source-presence set intersects candidate order and warehouse keys before invoking the existing receipt and issue validators. Header, line, legacy movement and fulfilled-reservation sources retain their prior eligibility. Source presence supplies no verification outcome by itself.

## Before and after

All timings are milliseconds. HTTP columns show median / nearest-rank P95. SQL columns show mean PostgreSQL execution per request, excluding planning. Calls are mean statements per request in the candidate, including authorization and transaction utility statements.

| Workload | Baseline HTTP | Candidate HTTP | Baseline SQL | Candidate SQL | Candidate calls |
| --- | ---: | ---: | ---: | ---: | ---: |
| purchase_broad | 3089.504 / 3316.005 | 31.83 / 38.398 | 3076.272 | 7.246 | 8 |
| sales_broad | 2593.95 / 2664.951 | 29.733 / 34.012 | 2538.621 | 4.606 | 8 |
| dashboard_broad | 11005.568 / 12246.646 | 4997.705 / 5184.402 | 8843.581 | 4897.113 | 16 |
| purchase_csv_9602 | 3904.737 / 4108.74 | 159.044 / 190.523 | 3861.571 | 126.863 | 8 |
| sales_csv_9601 | 2650.047 / 3244.096 | 176.631 / 187.758 | 2683.25 | 143.603 | 8 |
| purchase_narrow | 23.019 / 28.261 | 26.254 / 33.217 | 0.741 | 6.957 | 8 |
| sales_narrow | 23.87 / 29.332 | 19.219 / 25.755 | 0.707 | 1.448 | 8 |
| dashboard_narrow | 86.35 / 101.342 | 71.608 / 80.933 | 35.394 | 26.611 | 16 |
| inventory_broad | 24.726 / 27.058 | 24.221 / 26.732 | 6.688 | 6.608 | 8 |
| inventory_narrow | 17.199 / 19.817 | 16.2 / 19.373 | 0.436 | 0.414 | 8 |
| valuation_broad | 22.884 / 33.086 | 22.724 / 33.942 | 5.692 | 5.741 | 8 |
| warehouse_broad | 21.286 / 22.651 | 20.89 / 24.72 | 3.89 | 3.909 | 8 |
| batch_broad | 22.011 / 23.141 | 21.724 / 24.048 | 4.332 | 4.251 | 8 |
| stocktaking_broad | 25.153 / 28.384 | 24.973 / 27.786 | 8.331 | 8.346 | 8 |
| stocktaking_narrow_review | 33.135 / 38.635 | 31.924 / 35.085 | 16.014 | 15.874 | 8 |
| movement_narrow | 17.219 / 20.664 | 17.144 / 18.805 | 0.643 | 0.649 | 8 |
| movement_first | 46.08 / 48.756 | 47.039 / 52.484 | 28.978 | 29.637 | 8 |
| movement_after_3000 | 46.158 / 50.119 | 48.052 / 51.589 | 29.269 | 30.564 | 8 |
| movement_export_near_cap | 116.681 / 135.041 | 119.595 / 131.935 | 77.379 | 79.156 | 8 |
| movement_export_overflow | 101.537 / 111.282 | 102.88 / 109.471 | 79.054 | 80.159 | 8 |

Every candidate case returned its expected status in all 30 samples, including HTTP 413 for the 10,120-row historical movement export. Near-cap CSV responses were about 361 KB for orders and 652 KB for movements. Candidate database samples wrote no temporary blocks. The raw timing files include planning time, time to headers, HTTP mean, non-SQL residual, process CPU, peak sampled resident/private memory, response bytes, and PostgreSQL buffer counts. The candidate fixture counts matched the baseline file byte-for-byte. Candidate timings (private evidence: `backend/logs/task11-phase117-candidate-timing.csv`) · Candidate fixture counts (private evidence: `backend/logs/task11-phase117-candidate-fixtures.json`)

The candidate first-page purchase plan selected 51 headers including look-ahead, using the existing warehouse index and an incremental sort. A set join tested evidence presence before the lateral validator. Broad CSV reduced SQL execution from 3,862 to 127 ms for Purchasing and from 2,683 to 144 ms for Sales. Narrow Purchasing median increased from 23.0 to 26.3 ms as the set-based key check carries some fixed work. The 3,000-row continuation stayed near the first-page latency. No index migration was justified by these measurements. Candidate plans (private evidence: `backend/logs/task11-phase117-candidate-plans.log`)

Broad Dashboard returned all 30 successful responses after optimization, compared with three at baseline. Its candidate median is 5.00 s and P95 is 5.18 s. Two sampled Purchasing aggregate statements took 2.42 and 2.41 s, accounting for most remaining SQL time. Dashboard still makes 16 database statements per successful request on this fixture. Consolidating Dashboard's independent rollups would change more of the aggregation path and remains follow-up work.

The baseline valuation reader finished in 25.0 ms while the receipt waited on the deliberately held warehouse lock for 4.93 s. The candidate reader finished in 29.1 ms and the writer in 4.94 s. Each schedule observed one blocked app backend. The reader saw 2,000 units and 100,000 VND while the writer waited, then 2,005 units and 100,250 VND after commit. The phase regression also preserved repeatable-read and reporting authorization coverage. Baseline overlap (private evidence: `backend/logs/task11-phase117-baseline-concurrency.log`) · Candidate overlap (private evidence: `backend/logs/task11-phase117-candidate-concurrency.log`)

## Measurement limitations

These results describe one host, warmed fixtures, one sequential caller, and one controlled overlap. They do not establish production capacity, latency targets, cache-cold performance, or contention under sustained multi-user traffic. The legacy ledger volume is synthetic. The application-posted receipts and issue supply supported evidence, with substantially less posting density than the seeded order population. The near-cap CSV case exercises the row ceiling and records actual encoded bytes. The Phase 11.5 encoder regression independently verifies the 5 MiB byte boundary.
## Phase 11.8 evaluation

Final acceptance reuses the Phase 11.7 samples. Broad Purchasing and Sales remain at 32 and 30 ms median, with near-cap order CSV at 159 and 177 ms. Broad Dashboard returned all 30 samples successfully at 5.00 s median and 5.18 s P95. Narrow Purchasing moved from 23 to 26 ms. These are explicit limitations relative to the narrower workloads. No approved production latency threshold applies. Candidate Dashboard statement plans remained within the individual reporting statement budget in the measured successful run. The reported P95 is total local HTTP response time. Evidence remains specific to the controlled fixture and warm single-client workload.
