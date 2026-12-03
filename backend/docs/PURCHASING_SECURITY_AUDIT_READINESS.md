# Phase 7.6 security audit readiness

Phase 7.5 passed. This plan covers only the security verification defined in task7.md §40. Implementation and any defect fixes await separate authorization.

## Route and authority inventory

Role abbreviations: A = ADMIN, M = WAREHOUSE_MANAGER, K = STOREKEEPER, S = WAREHOUSE_STAFF, C = ACCOUNTANT, V = VIEWER. The table lists default grants, not direct role checks. All operations require current authentication and active warehouse scope. Only A is seeded with global warehouse scope. Conditional catalog grants UNIT_READ and PRODUCT_READ are seeded for all six system roles and still apply to custom roles.

| # | Method and route | Effective permission and default roles |
| --- | --- | --- |
| 1 | GET /api/v1/purchase-orders | PURCHASE_ORDER_READ: A, M, K, C |
| 2 | GET /api/v1/purchase-orders/{id} | PURCHASE_ORDER_READ: A, M, K, C |
| 3 | POST /api/v1/purchase-orders | PURCHASE_ORDER_CREATE: A. Adding priced lines also needs PURCHASE_PRICE_WRITE: A, plus catalog resolution grants |
| 4 | PATCH /api/v1/purchase-orders/{id} | PURCHASE_ORDER_UPDATE: A. Price/basis changes also need PURCHASE_PRICE_WRITE: A. Catalog grants apply when resolving line quantities or units. A warehouse move requires both scopes |
| 5 | POST /api/v1/purchase-orders/{id}/submit | PURCHASE_ORDER_UPDATE: A, plus catalog resolution grants |
| 6 | POST /api/v1/purchase-orders/{id}/approve | PURCHASE_ORDER_APPROVE: A |
| 7 | POST /api/v1/purchase-orders/{id}/cancel | PURCHASE_ORDER_CANCEL: A |
| 8 | GET /api/v1/purchase-orders/{id}/fulfillment | PURCHASE_ORDER_READ: A, M, K, C. Trace requires GOODS_RECEIPT_READ: A, M, K, S, C. Movement identity also requires INVENTORY_READ: all six |
| 9 | GET /api/v1/goods-receipts | GOODS_RECEIPT_READ: A, M, K, S, C |
| 10 | GET /api/v1/goods-receipts/{id} | GOODS_RECEIPT_READ: A, M, K, S, C |
| 11 | POST /api/v1/goods-receipts | GOODS_RECEIPT_CREATE: A, M, K, S. Line conversion resolution also requires UNIT_READ and PRODUCT_READ |
| 12 | PATCH /api/v1/goods-receipts/{id} | GOODS_RECEIPT_UPDATE: A, M, K, S. Line conversion resolution also requires UNIT_READ and PRODUCT_READ |
| 13 | POST /api/v1/goods-receipts/{id}/submit | GOODS_RECEIPT_UPDATE: A, M, K, S, plus catalog resolution grants |
| 14 | POST /api/v1/goods-receipts/{id}/approve | GOODS_RECEIPT_APPROVE: A, M |
| 15 | POST /api/v1/goods-receipts/{id}/cancel | Draft requires GOODS_RECEIPT_UPDATE: A, M, K, S. Pending and confirmed require GOODS_RECEIPT_APPROVE: A, M |
| 16 | POST /api/v1/goods-receipts/{id}/post | GOODS_RECEIPT_READ plus GOODS_RECEIPT_COMPLETE: A, M, K. First posting also needs UNIT_READ and PRODUCT_READ, replay uses stored evidence |
| 17 | POST /api/v1/inventory/batches | BATCH_MANAGE: A, M, with explicit active warehouse context |

PURCHASE_COST_READ is seeded for A and C and adds money only alongside authorized document reads. Purchase order result data in posting/replay additionally requires PURCHASE_ORDER_READ. Purchasing finance rights are independent of product price rights and INVENTORY_COST_READ. Receipt and batch grants authorize no pricing changes.

## Verification plan and gaps

- **Authentication and scope.** Exercise every route with valid, expired, missing and revoked sessions, custom roles missing one required grant, and active, inactive, unassigned and global warehouse contexts. Populate two warehouses with overlapping product/source data. Test cross-warehouse identifiers, inherited supplier and warehouse relationships, and scoped counts before filtering/pagination. Verify assignment and role removal using the same bearer. Test lock-wait rechecks where the operation shares warehouse locks. Preserve the documented limit for requests already admitted before revocation.
- **Document integrity.** Map tests to P1–P5 and P8–P10. Attempt cross-order line, batch and location substitution, supplier overrides, stale versions, post-submission changes, direct status tampering and cancellation by an unauthorized state role. Verify zero over-receipt tolerance, legacy exclusion, correct document scope after draft warehouse changes, and absence of mutation or audit on rejected requests.
- **Price and financial controls.** Test P6 and P7 with one-grant custom roles as well as the defaults. Exercise direct and indirect price writes via unit, product, supplier and conversion basis, request overrides, selectors, nested response fields, response/error bodies, audit payloads and logs. Compare nonfinancial fulfillment bodies, counts and statuses before and after a finance-only discrepancy. Probe any earnings or value disclosure through validation text or conflicts. Prior cases establish redaction for selected scenarios. Exhaustive grant permutations and route-by-route side-channel checks remain planned.
- **Batch and replay.** Under P11 and approved Option A, test both batch manager roles, lost scope, exact retries and conflict messages. Verify an unstocked batch remains absent from general reads, including for global admin, while its authorized ID can prepare a receipt. Under P12 test first posting and replay with each document grant missing, stale/revoked roles, revoked warehouse assignment, and financial rights changed between requests. Compare same-warehouse and inaccessible cross-warehouse UUID conflicts for response equivalence. Verify audit uniqueness and integrity and no leaked token, price or other document identity. Existing tests cover selected grant, replay and scope cases. Cross-route comparisons and combined revocation/lock-wait schedules remain open.
- **Inventory regressions.** Recheck the eight existing reads, including BATCH_READ plus scoped balance visibility, movement source-field visibility under source read permissions, unrelated balance/availability scoping, and valuation requiring INVENTORY_READ plus INVENTORY_COST_READ. Check unsupported selectors, paginator totals and omission of monetary fields from nonfinancial views. Preserve I67-01 and Phase 7.4 rollback and replay tests.
- **Evidence gate.** Reuse accepted run P75-473C6023DF57 for Phase 7.5. Phase 7.6 needs its own populated isolated PostgreSQL audit matrix, full regression, and applicable persistent read-only masked-auth evidence. Persistent stockflow has zero active warehouses, so it cannot supply populated cross-warehouse or monetary evidence. Hold V31, roles/grants and ledger semantics constant. Further findings require reproduction before patching.

The acceptance review found no new demonstrated defect. The scope, pricing, replay, legacy, expiry and trace restrictions above are the starting control expectations, with coverage gaps to resolve in the audit. Phase 7.7 remains separately gated.

Phase 7.6 is authorized. Its actual endpoint and grant inventory, finding register and verification evidence are maintained in the [purchasing security audit report](PURCHASING_SECURITY_AUDIT_REPORT.md).
