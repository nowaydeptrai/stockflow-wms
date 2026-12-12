# Task 10 final acceptance report

**Verdict: PASS.** Phase 10.4 was approved against the Phase 10.3 baseline of 406 passing tests, Flyway V42 and authenticated run P103-FE5B6132DAAA.

## Integrated acceptance

The isolated PostgreSQL journey starts with a 100-unit Goods Receipt at 50,000 per unit. A blind FULL count opens before a further 10 units arrive at 72,000 per unit. The observation waits on the receipt's warehouse lock, then rejects the stale window. Recount observes 105 against the new expected 110. Independent review records a five-unit decrease, an exact draft-generation retry returns the original link, and the existing adjustment lifecycle approves, posts, and replays the correction. A TARGETED count independently confirms 105 with zero variance. The final valuation is 5,460,000, with a 52,000 moving average and an exact negative 260,000 valuation movement. Investigation and audit reads retain all evidence. Focused journey (private evidence: `backend/logs/task10-phase104-focused.log`)

The regression suite also carries forward omitted coordinates, counted zero, expiry, stale posting, cancellation and replacement, reservation conflict, cost authority, cross-warehouse isolation, post-wait authorization, immutable legacy evidence, and transaction rollback. Task 10 uses the existing posting and audit engines and retains I67-01.

## Verification and release

The full clean regression passed 408 tests with zero failures, errors, or skips, retaining all 406 accepted cases. Both Phase 10.4 tests passed. The complete Newman suite passed 19 requests and 19 assertions against the tested JAR, including all 13 Task 10 routes, login, logout, three revoked-bearer requests and health. The collection exercised persistent-safe reads and rejections. Successful economic workflows used the isolated Maven fixtures.

Independent authenticated run P104-F623EE63FC58 used a separate verification session. It matched the tested JAR and verified Flyway V42, Hibernate, all 25 business fingerprints, V34 claim/redemption state, both audit histories, V38 and V40 posting evidence, and all six stocktaking fingerprints. Its session family was revoked, its bearer returned HTTP 401, and final health returned HTTP 200 UP. Authenticated evidence (private evidence: `backend/logs/task10-phase104-P104-F623EE63FC58.log`) · Clean verify (private evidence: `backend/logs/task10-phase104-clean-verify.log`)

| Verified inventory | Count |
| --- | ---: |
| Passing tests | 408 |
| Task 10 routes | 13 |
| Business endpoints | 124 |
| API v1 handlers | 144 |
| Flyway migrations | 42 |
| Application tables | 48 |
| Seeded roles | 6 |
| Permissions | 76 |

The accepted artifact is approved for v0.10.0 publication. [Performance report](TASK10_PERFORMANCE_REPORT.md) · [Release manifest](TASK10_RELEASE_MANIFEST.md)

## Known limitations and launch dependencies

Supplier returns, customer returns, and posted-document reversal remain deferred. Their exclusion from v1.0.0 is conditional on an approved operational exception process or separately approved implementation. A Stock Adjustment cannot stand in for return fulfillment or document reversal effects. Browser-session security, deployment hardening, recovery, retention, and production capacity validation remain later roadmap work. The process-local JVM UTC workaround remains in use with the persistent PostgreSQL development instance. Historical discrepancies remain available for investigation and are not automatically repaired.
