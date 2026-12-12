# Task 7 purchasing performance

The SQL benchmark runs `python backend/scripts/benchmarks/benchmark-task7.py` against a network-isolated PostgreSQL 16 container, with all migrations applied. It loads realistic ownership relationships, mixed document states and correlated posting records, analyzes the fixture, and verifies the deep-order reconciliation before measuring. Fixture-only replay digests exist to support query shapes and are unsuitable for API replay. The script records JSON execution plans in the ignored `backend/logs/task7-phase78-benchmark.json`.

SQL measurements use `EXPLAIN (ANALYZE, BUFFERS)`. PO and receipt lists measure count and page separately. Header and line reads are separate bounded queries without per-line queries in these store methods. Fulfillment aggregates the full linked history and, when authorized, runs a trace count and a bounded page. The read benchmark measures these SQL statements independently. It excludes authorization, application work and network round trips.

The Phase 7.5 historical MockMvc sample used 20 requests after five warm-ups, with one PO line and three posted lines. Median was 19.55 ms and p95 was 24.63 ms. The Phase 7.8 MockMvc workload measures four-line posting requests and shared-pool request pairs. The latter reports elapsed wall time for both requests. These timings include application and database work. Direct service transaction and network HTTP latency require separate instrumentation.

## SQL measurements

The Windows development host ran a disposable PostgreSQL 16.16 Docker container with 16 warehouses, 8,000 purchase orders, 32,000 PO lines, 12,058 receipts, 48,232 receipt lines, 38,632 movements and matching V26 rows, 9,658 V31 records, 256 balances and 256 valuation pools. The deep order includes 60 receipts and 240 verified receipt lines. Five warm-ups and 40 measured samples ran per statement, with zero measured errors. Execution plans and samples (private evidence: `backend/logs/task7-phase78-benchmark.json`)

| SQL statement | Median ms | p95 ms |
| --- | ---: | ---: |
| PO scoped count | 3.440 | 3.894 |
| PO supplier-filtered page, offset 100 | 1.706 | 2.760 |
| PO detail header | 0.122 | 0.360 |
| PO detail lines | 0.087 | 0.212 |
| Receipt scoped count | 7.955 | 14.569 |
| Receipt scoped page, offset 100 | 9.136 | 11.784 |
| Receipt detail header | 0.070 | 0.099 |
| Receipt detail lines | 0.080 | 0.142 |
| Fulfillment aggregate, deep order | 49.091 | 59.771 |
| Trace count, deep order | 32.949 | 37.365 |
| Trace page, offset 100 | 43.364 | 50.037 |

List plans used warehouse indexes and the filtered PO page combined supplier and warehouse indexes. Detail paths used ownership and line indexes. Some list counts scanned line tables to check for unsupported legacy snapshots. The measured deep-history plans scanned all 38,632 movements and 48,232 receipt lines in some branches despite using receipt ownership and evidence indexes elsewhere. Trace count and page each recomputed history, and the financial aggregate evaluated V31 JSON membership once per returned history row. These are concrete scaling costs even with bounded responses. The measured join and SQL statement counts do not show a per-line application lookup pattern. Endpoint query counts including authorization were not instrumented. No query rewrite or index migration was adopted without a comparable verified alternative and supported workload target.

## MockMvc posting measurements

The disposable application test used one PO, one location and balance coordinate, and 55 successful four-line receipts sharing a valuation pool. It verified 220 physical units, authoritative value 26,400 VND and exactly 55 replay rows after all requests. Fixture preparation is outside the measured windows. Debug logging was enabled and the posting history grew during the run, so these measurements characterize the test workload only.

| Workload | Warm-ups | Samples | Median ms | P95 ms | Unexpected errors |
| --- | ---: | ---: | ---: | ---: | ---: |
| Single four-line MockMvc request | 5 | 20 | 282.164 | 383.028 | 0 |
| Concurrent pair sharing one pool, pair wall time | 5 | 10 | 543.490 | 616.851 | 0 |

The pair fixture launches two requests together. The benchmark does not prove that each pair overlapped at a specific lock. Observed lock waits are covered by Phase 7.7's deterministic tests. These figures establish no SLA or production capacity. Maven evidence (private evidence: `backend/logs/task7-phase78-acceptance-build.log`)
