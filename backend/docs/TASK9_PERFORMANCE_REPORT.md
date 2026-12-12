# Task 9 performance report

## Fixture and method

The final clean verification ran the measured MockMvc requests against isolated PostgreSQL 16.16. The posting fixture starts with 100 on-hand units in one valued product pool and uses one source and one destination location in the same warehouse. Posting samples use pre-approved documents, with setup outside timing. The reconciliation document has 20 lines and 40 movements. Each page returns 20 movements and includes the full reconciliation. Contention pairs an adjustment with a Purchasing receipt for the same warehouse, product and balance.

Serial timings include bearer handling, application and database work, and response serialization and parsing. The contention timing covers both requests and includes the PostgreSQL wait-observation harness and commit. P95 uses the nearest-rank sample. These are local measurements without a network round trip. They establish neither production throughput nor a service-level target. Final build and measurements (private evidence: `backend/logs/task9-phase99-clean-verify.log`)

| Scenario | Warmups | Samples | Median ms | P95 ms |
| --- | ---: | ---: | ---: | ---: |
| Post single-line same-warehouse transfer | 5 | 20 | 60.114 | 78.662 |
| Post single-line adjustment | 5 | 20 | 55.122 | 65.873 |
| Reconcile 20 lines with first movement page | 5 | 20 | 17.510 | 18.492 |
| Reconcile 20 lines with late movement page | 5 | 20 | 17.014 | 18.672 |
| Adjustment and receipt pair on shared valuation | 2 | 10 | 175.541 | 215.071 |

## Query plans

`EXPLAIN ANALYZE` observations are individual SQL executions. The deep fixture has 1,200 target movements and 25,000 unrelated movements with V26 evidence.

| Query | Observed access | Actual rows | Shared buffer hits | Execution ms |
| --- | --- | ---: | ---: | ---: |
| Posting pool lock | Primary-key index scan with row lock | 1 | 3 | 0.060 |
| Posting balance lock | Sequential scan with row lock on small fixture | 1 | 2 | 0.034 |
| Supported reconciliation late page | Movement index `ix_stock_movements_4`, sort, limit | 20 | 5 | 0.069 |
| Deep full evidence query | Document-reference index `uq_stock_movements_2` | 1,200 | — | 3.913 |
| Deep cursor page | Limit with one lookahead row | 21 | — | 0.041 |

The plan and timing evidence supports retaining the existing schema and indexes for this release. Plan assertions and output (private evidence: `backend/logs/task9-phase99-clean-verify.log`)
