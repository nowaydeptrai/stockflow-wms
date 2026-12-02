# Task 6 inventory performance results

Phase 6.8 ran `python -B backend/scripts/benchmarks/benchmark-task6.py` against a network-isolated PostgreSQL 16.16 container with migrations V1–V27 applied. The fixture held 20 warehouses, 100 locations, 100 batches, 10,000 balances, 1,000 active reservations and operation records, 40,000 movements and posting-evidence rows, and 2,000 valuation pools. Scoped page cases selected four warehouses. The fixture's independently expected reconciliation returned 20 units and 1,000,000 VND, with complete evidence.

Each query ran five discarded warm-ups and 40 measured EXPLAIN ANALYZE executions. Times are PostgreSQL executor milliseconds. The nearest-rank P99 equals the sample maximum at this sample size. The raw plans are in ignored `backend/logs/benchmark-task6.json`.

| Case | Min | Mean | P50 | P95 | P99 / max |
| --- | ---: | ---: | ---: | ---: | ---: |
| Balance page | 0.242 | 0.438 | 0.353 | 1.070 | 1.487 |
| Balance detail | 0.049 | 0.088 | 0.075 | 0.195 | 0.253 |
| Availability | 0.101 | 0.193 | 0.173 | 0.352 | 0.455 |
| Batch page | 0.425 | 0.841 | 0.651 | 1.869 | 3.316 |
| Batch detail | 0.060 | 0.124 | 0.099 | 0.234 | 0.655 |
| Movement date-filtered page | 0.235 | 0.446 | 0.402 | 0.713 | 0.973 |
| Movement detail | 0.047 | 0.089 | 0.074 | 0.155 | 0.304 |
| Movement count | 0.095 | 0.174 | 0.154 | 0.258 | 0.423 |
| Movement source lookup | 0.064 | 0.230 | 0.083 | 0.235 | 4.955 |
| Valuation page | 0.100 | 0.167 | 0.153 | 0.292 | 0.434 |
| Valuation count | 0.133 | 0.394 | 0.195 | 1.123 | 5.252 |
| Reservation reconciliation | 0.055 | 0.223 | 0.105 | 0.211 | 4.126 |
| Quantity and value reconciliation | 0.187 | 0.311 | 0.301 | 0.479 | 0.575 |

All 520 measured SQL statements completed. The balance page used coordinate uniqueness and incremental sort. Batch pages scanned 100 batches and probed the balance batch index. Movement filtering used the product/warehouse/time index and joined evidence after the page limit. A source lookup used the unique source tuple. The valuation primary key served the scoped page and count. Reconciliation used existing balance, movement, evidence and valuation indexes. These sample plans did not justify an index migration.

The final Maven suite also timed 20 committed service transactions, 12 receipts and eight issues, on a shared coordinate and pool. Median was 102.392 ms and P95 was 147.601 ms. Two separate requests were rejected as expected and there were zero unexpected failures. The sample reconciled to four units and eight VND. It measured committed transaction latency. HTTP latency, sustained throughput and reservation-specific latency distributions remain unmeasured. Production-scale capacity remains unestablished and no formal production SLA has been verified. SQL fixtures were synthetic and populated directly in the disposable container. The golden scenario and concurrency regressions used application service entry points.
