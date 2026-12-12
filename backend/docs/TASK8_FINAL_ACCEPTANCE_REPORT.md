# Task 8 final integration and acceptance

## Baseline and scope

Phase 8.9 started at `PRIVATE-RELEASE-LEDGER` with Phases 8.0–8.8 accepted, 350 passing tests and persistent run `P88-2A8BFB448AA5`. The baseline includes Flyway V35, 41 application tables, six roles, 71 permissions, and 93 business endpoints. The 20 Task 8 endpoints are listed in the security audit. Accepted Phase 8.8 log (private evidence: `backend/logs/task8-phase88-P88-2A8BFB448AA5.log`) · [Route matrix](SALES_SECURITY_AUTHORIZATION_AUDIT.md#route-matrix)

## Verdict and persistent evidence

**PASS. Phases 8.0–8.9 are accepted.** Final `clean verify` passed 351 tests with zero failures, errors or skips, preserving all 350 accepted cases. The rebuilt JAR and the running loopback JAR match byte for byte at SHA-256 `EEF06F81F649775331C47A25F54B56F89DEA0464B1BDA4F010CC9533A4C2330A`. Final regression (private evidence: `backend/logs/task8-phase89-final-clean-verify.log`)

Authenticated run `P89-C4B9EBC07900` returned `RESULT PASS`. It confirmed administrator ID 20 and effective grants, the tested artifact, Flyway V35 and Hibernate validation, and expected authorization and validation responses. All 19 business fingerprints matched, including V26, V27, V31 and V35, along with separate V34 claim and redemption state. Logout revoked the verification session family, the bearer returned HTTP 401, and final health returned HTTP 200 UP. The persistent business dataset was empty. Sanitized authenticated log (private evidence: `backend/logs/task8-phase89-P89-C4B9EBC07900.log`)

## Integrated Sales and Purchasing evidence

The final isolated workflow covers a 60-unit Sales Order from draft through approval, a whole allocation and release, split allocations of 20 and 40 units, recipient-bound preselection, two approved Goods Issues, partial and exact fulfillment, and exact posting replay. It verifies scoped nonfinancial results for a Warehouse Manager, denied fulfillment and replay for an unassigned Storekeeper, and the administrator's authorized financial and trace views.

The fixture opens with 100 units valued at 5,000,000 VND. A posted purchase receipt adds 50 units and 4,000,000 VND. The 20-unit first issue leaves 130 units, 40 reserved and 7,800,000 VND. The 40-unit final issue leaves 90 units, zero reserved and 5,400,000 VND. The signed V26 movement deltas reconcile to a net decrease of 10 units and increase of 400,000 VND from opening. Frozen ordered commercial value is 7,200 VND. Historical issue cost is 3,600,000 VND. Exact replay, denied replay and fulfillment reads preserve the Inventory, document, replay and audit fingerprints.

The regression reuses the six-role and 20-route security coverage, S87-01 identifier validation, V27/V35 arbitration, rollback and I67-01 lock evidence, both shared-valuation orderings, and REPEATABLE READ summary/trace consistency. The initial Phase 8.9 run passed the integrated journey and captured the performance evidence. A later accepted test received HTTP 429 at fixture login because the Sales suite shared one source-address rate-limit bucket. The fixtures now use separate addresses through MockMvc. The production limiter and its dedicated tests retain their existing behavior. Initial run (private evidence: `backend/logs/task8-phase89-clean-verify.log`) · [Security audit](SALES_SECURITY_AUTHORIZATION_AUDIT.md) · [Concurrency audit](SALES_CONCURRENCY_TRANSACTION_AUDIT.md)

## Postman and loopback HTTP

Static validation matched all 20 route patterns against the Spring handler inventory, parsed the fixture request bodies, checked secret defaults and compiled the collection's JavaScript for syntax. The four anonymous GET definitions were executed separately over loopback HTTP with Python. The authenticated Postman runner and mutating collection folders were not executed through Postman. The integrated mutation evidence comes from the isolated Maven suite. [Collection guide](../postman/README.md#task-8-acceptance-collection) · Static validation (private evidence: `backend/logs/task8-phase89-postman-static.log`) · Executed HTTP probes (private evidence: `backend/logs/task8-phase89-postman-http.log`)

## Performance and query plans

PostgreSQL 16.16 used an analyzed fixture with 10,000 unrelated trusted postings, including linked reservations, movements and financial evidence, alongside empty, 60-line-history and 120-line-history orders. The 120 posted issue lines belong to a two-line Sales Order. Timings are milliseconds.

| Fulfillment request | MockMvc median | MockMvc p95 |
| --- | ---: | ---: |
| Split, before adding unrelated history | 22.992 | 24.056 |
| Empty, with deep history | 13.733 | 16.129 |
| Split, with deep history | 18.904 | 25.144 |
| Split, late reservation and issue traces | 20.666 | 24.403 |
| Split, scoped nonfinancial late traces | 21.669 | 24.457 |

Each row uses five warmups and 20 serial samples, including bearer handling, application processing, response serialization and parsing in the test harness. MockMvc excludes a network round trip. The separate loopback HTTP sample measured 7.314 ms median for health and 2.833–3.344 ms for anonymous denials. These network measurements exercise a different request path from authenticated fulfillment. The warm serial fixtures establish neither throughput nor an SLA. The before and after samples run in sequence using different transaction contexts, so their difference does not isolate the cost of historical volume. Final performance and plans (private evidence: `backend/logs/task8-phase89-final-clean-verify.log`) · Loopback timings (private evidence: `backend/logs/task8-phase89-postman-http.log`)

| Observed request | SQL issue aggregate | SQL reservation trace | SQL issue trace |
| --- | ---: | ---: | ---: |
| Empty | 0.028 | 0.085 | 0.056 |
| 60 posted issue lines | 1.718 | 0.356 | 0.866 |
| 120 posted issue lines, first page | 2.620 | 0.426 | 1.069 |
| 120 posted issue lines, late page | 2.520 | 0.152 | 0.903 |

These are individual `auto_explain` observations with actual rows and buffers. The split aggregate returned 120 rows with one loop and 2,792 shared buffer hits, using order-key lookups and one primary-key lookup per selected issue line. Each trace fetched 21 first-page rows including lookahead, and 10 final-page rows. The late reservation and issue plans hit 71 and 241 shared buffers. Aggregate results matched across cursor pages. Phase 8.6 previously observed a single scan of 10,198 issue lines per split aggregate and measured 5.542–13.249 ms. The different observed plan shapes show that the local timings depend on planner choices and conditions. No index change was warranted by this evidence. Phase 8.6 comparison (private evidence: `backend/logs/task8-phase86-acceptance-verify.log`)

## Release manifest and deployment limits

The release candidate scope comprises the accepted Sales and Goods Issue production code, V32–V35, the Task 8 regression suite, Phase 89 verifier, Task 8 Postman collection and environment, and the Task 8 API, policy, security, concurrency and acceptance documents. The approved S1–S15 decisions are recorded in the policy register. Exclude keys, credentials, local task briefs, generated binaries and runtime logs from release packaging. [Policy register](SALES_BUSINESS_RULES.md) · [Authorization matrix](AUTHORIZATION_MATRIX.md)

Public deployment still requires browser token and CSRF controls, edge rate limits, least-privilege database roles, administrator recovery procedures and deployment image scanning. The observed PostgreSQL schedules cover bounded contention. The performance measurements characterize the local fixture and software stack. Release publication requires separate authorization.
