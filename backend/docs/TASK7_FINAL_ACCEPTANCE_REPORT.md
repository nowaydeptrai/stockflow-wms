# Task 7 final acceptance

## Phase decisions

| Phase | Verdict | Accepted scope |
| --- | --- | --- |
| 7.0 | PASS | Purchasing foundation and approved policies |
| 7.1 | PASS | Scoped PO draft management |
| 7.2 | PASS | PO submission, approval and cancellation |
| 7.3 | PASS | Standalone batch registration and receipt lifecycle |
| 7.4 | PASS | Atomic posting and durable replay |
| 7.5 | PASS | Scoped fulfillment and historical reconciliation |
| 7.6 | PASS | Authorization and security audit |
| 7.7 | PASS | Concurrency and transaction audit |
| 7.8 | PASS | Final integration, regression, benchmarks, static Postman validation and authenticated persistent verification |

Overall Task 7 is **PASS**. The v0.7.0 candidate is ready for separate publication authorization. This acceptance concerns continued development within the approved scope.

## Approved policy and API inventory

P1–P12 govern single-warehouse source ownership, multiple partial receipts with zero over-receipt, draft-only editing, versioned transitions, guarded cancellation, immutable order and receipt conversion snapshots, positive frozen order-derived base cost, separate purchase financial grants, transactional business-year numbering, active warehouse scope, unsupported legacy classification, standalone batch registration, and immutable durable replay. Taxes, discounts, freight and landed cost are outside the approved price basis. [Approved policy register](PURCHASING_FOUNDATION_DESIGN.md)

| Base path | Approved routes |
| --- | --- |
| `/api/v1/purchase-orders` | GET and POST collection. GET and PATCH detail. POST submit, approve and cancel. GET fulfillment. |
| `/api/v1/goods-receipts` | GET and POST collection. GET and PATCH detail. POST submit, approve, cancel and post. |
| `/api/v1/inventory` | POST batches. GET balance list and detail, availability, batch list and detail, movement list and detail, and valuations. |

These 25 routes plus 48 other business routes total 73. The registry remains six system roles and 69 permissions. Purchase financial read and write permissions are separate from document access and Inventory valuation. Fulfillment trace and movement references require their corresponding read grants. Posting and replay enforce current receipt grants and warehouse scope. P76-01 fractional-version coercion was fixed and remains covered. I67-01 unit-before-product ordering remains covered. Phase 7.7 found no new production defects. [Authorization audit](PURCHASING_SECURITY_AUDIT_REPORT.md) · [Concurrency audit](PURCHASING_CONCURRENCY_TRANSACTION_AUDIT.md)

| Migration | Effect |
| --- | --- |
| V28 | PO warehouse and currency, conversion snapshots, scoped index and purchase financial permissions |
| V29 | Guard submitted PO commercial terms and lines |
| V30 | Receipt ownership and snapshots, submitted receipt guards |
| V31 | Immutable document operation evidence with unique receipt and UUID |

Flyway V31 reports 31 successful migrations and 40 application tables. Prior migration history is preserved.

## Integrated evidence

- The accepted zero-opening scenario posts 60 of 100 units at 50,000 VND, leaving 40 outstanding and value 3,000,000 VND. Replay has no added effect, a 50-unit excess rejects, and the final 40 complete the order at 100 units and 5,000,000 VND. Two successful movements and matching V26/V31 records remain.
- The accepted weighted-average scenario adds 50 units at 80,000 VND to 100 units valued at 5,000,000 VND. The resulting 150 units carry 9,000,000 VND with a 60,000 VND average.
- The accepted changed-packaging case freezes ten cartons at 12 units and 120,000 VND per carton. Five reviewed cartons at 24 units fulfill all 120 base units at 10,000 VND per base unit, for 1,200,000 VND of acquisition value.
- Accepted multi-line evidence exercises independent duplicate-product source lines, splits, shared coordinates, batches, locations, opposing line orders, transaction failures and rollback. Historical acquisition values come from immutable receipt evidence. Current Inventory value is reconciled separately with signed ledger effects. Unsupported history remains classified and no corrective records are inferred.
- Phase 7.8 exercised an authenticated draft edit, PO approval, tracked batch registration, two receipt lifecycles, partial then full posting, unchanged replay, and Inventory balance, availability, movement and valuation reads. The five-unit order reconciled to 600 VND across fulfillment, balance, pool and immutable movements, with two V31 rows and two successful receipt posting audits.

See the [implementation report](TASK7_IMPLEMENTATION_REPORT.md) and [performance report](PURCHASING_PERFORMANCE_REPORT.md) for final verification.

Full Maven Wrapper clean verify returned BUILD SUCCESS with 274 passing tests, zero failures, errors or skips. All 272 accepted cases are preserved. The purchasing suite ran 72 cases. The new cases cover the cross-module authenticated journey and a 55-receipt four-line MockMvc workload. No existing test or production source was changed in Phase 7.8. Final Maven log (private evidence: `backend/logs/task7-phase78-acceptance-build.log`)

## Postman

The collection and local environment under `backend/postman` cover 17 purchasing/batch routes, all eight Inventory reads and explicit verification-session cleanup. Static checks covered JSON, route inventory, variable references and JavaScript syntax. The collection requires explicit opt-in and a separate disposable backend for purchasing mutation requests. The local environment ships with blank secret values. Postman CLI and Newman were unavailable, so the collection was not executed during this review.

## Persistent verification and release

Authenticated run `P78-C8710DC2A96A` returned `RESULT PASS`. The repository-relative sanitized log is `backend/logs/task7-phase78-P78-C8710DC2A96A.log`. Administrator login and identity returned HTTP 200 for ID 20 with the expected effective grants. Scoped PO, Goods Receipt and Inventory lists returned HTTP 200 with empty results. Missing details, fulfillment and posting for a missing receipt returned HTTP 404. Invalid inputs and a missing posting UUID returned HTTP 400. Explicit inactive warehouse filters returned HTTP 403, and anonymous requests returned HTTP 401. All 13 original business fingerprints and V31 replay state matched. Logout returned HTTP 200, the verification session family was revoked, revoked bearer requests returned HTTP 401, and final health returned HTTP 200 UP. Preflight `P78-217C8B9E37D5` remains separate. Sanitized authenticated log (private evidence: `backend/logs/task7-phase78-P78-C8710DC2A96A.log`)

The persistent database had zero active warehouses and empty fingerprinted tables. Populated purchasing, posting and reconciliation ran in disposable PostgreSQL. The running loopback build matched the tested Maven artifact across all 435 application and dependency entries by SHA-256. Boot evidence confirmed 31 Flyway migrations and successful Hibernate schema validation. The 274-test result was reused because tested sources and migrations were unchanged.

The 50 candidate paths include the Task 7 purchasing and receipt services, Inventory integration and batch adapter, necessary CORS integration, V28–V31, tests, documentation, the Task 7 collection and local environment, verifier and reproducible benchmark script. They exclude credentials, keys, session tokens, runtime logs, generated outputs, temporary benchmark artifacts, unrelated changes and the local `task5.md`, `task6.md` and `task7.md`. A private-key and JWT pattern scan returned zero candidate-file matches. The comparison points are v0.6.0 `PRIVATE-RELEASE-LEDGER` and Phase 7.4 `PRIVATE-RELEASE-LEDGER`. The latter remains HEAD. Git diff check passed and the index is empty. Release publication awaits separate authorization.

Supplier returns, posted receipt cancellation, reversals, amendments and reopening, short close, standalone receipts, inline batch registration, expiry and FEFO policies, zero-cost receipts, FX, tax and landed costs, unsupported legacy adoption and public-deployment hardening remain deferred.
