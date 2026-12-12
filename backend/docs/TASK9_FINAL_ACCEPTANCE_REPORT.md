# Task 9 final acceptance

## Verdict and counts

**PASS. Phases 9.0 through 9.9 are accepted.** The candidate is ready for separate v0.9.0 release approval.

The final clean Maven build (private evidence: `backend/logs/task9-phase99-clean-verify.log`) passed **390 tests**, retaining all 388 accepted cases, with zero failures, errors or skips. All 18 Task 9 routes are included in the 111 business endpoints and 131 v1 handlers. Persistent preflight verified Flyway V40 with 40 successful migrations, Hibernate validation, 43 application tables, six roles and 72 permissions. [Tested artifact and release plan](TASK9_RELEASE_MANIFEST.md) · Persistent preflight (private evidence: `backend/logs/task9-phase99-P99-6BD05307615F.log`)

## Integrated workflow

An isolated Purchasing receipt opened 100 units valued at 5,000,000 VND. Sales reserved 20. The journey created and edited both transfer and adjustment drafts, used an independent checker, and posted, replayed and reconciled the documents. A same-warehouse transfer preserved valuation. A cross-warehouse transfer preserved combined quantity and scale-12 value. An oversized decrease failed against available stock. A priced increase and valid decrease left **90 on hand, 20 reserved and 4,833,333.333333333333 VND** across the two warehouses. The tests also checked one-sided transfer replay denial, operational adjustment replay, financial redaction, blocked warehouse deactivation and unknown legacy evidence. The final build reran the Phase 9.7 six-role security audit and the Phase 9.8 PostgreSQL wait and rollback schedules. Integrated regression (private evidence: `backend/logs/task9-phase99-clean-verify.log`) · [Authorization matrix](AUTHORIZATION_MATRIX.md#phase-97-task-9-route-audit)

## Postman and performance

Static validation passed for all 18 route definitions, bearer configuration, environment variables, isolation guards, payloads and response assertions. Newman 6.2.3 then ran the same 18 routes plus two exact posting replays against the tested JAR on disposable PostgreSQL. All 20 HTTP executions and assertions passed. Database checks found one posting per family, four movements, two cancelled drafts and 102 total units. Both disposable sessions were revoked. The final run used a corrected Newman guard variable and fixture quantity assertion. Static validation (private evidence: `backend/logs/task9-phase99-postman-static.log`) · Executed Newman verification (private evidence: `backend/logs/task9-phase99-newman.log`)

Performance measurements use isolated PostgreSQL and MockMvc. The separate report records sample counts, median and P95 for posting, reconciliation, cursor paging and shared-pool contention, plus actual query plans and limitations. [Performance report](TASK9_PERFORMANCE_REPORT.md)

## Persistent evidence and release boundary

Authenticated run `P99-450875951548` ended in `RESULT PASS`. It matched the tested JAR and preserved all 25 business fingerprints, V34 claim and redemption state, both audit histories and V38/V40 posting evidence. The verification session was revoked and its bearer received HTTP 401 on posting and both reconciliation routes. Final health returned HTTP 200 `UP`. The loopback JVM used the existing process-local UTC override. Authenticated log (private evidence: `backend/logs/task9-phase99-P99-450875951548.log`)

Persistent business fixtures were empty. Successful economic workflows used isolated fixtures. Observed waits and performance describe bounded local fixtures. Historical repair is deferred. Publication and Task 10 require separate authorization. [API contract](STOCK_TRANSFER_ADJUSTMENT_API.md)
