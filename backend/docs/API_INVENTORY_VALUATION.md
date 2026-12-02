# Inventory valuation API

`GET /api/v1/inventory/valuations` requires a bearer session with effective `INVENTORY_READ` and `INVENTORY_COST_READ`. Both assigned and global warehouse access are limited to active, undeleted warehouses. Scope applies before filtering, counting and paging.

| Parameter | Contract |
| --- | --- |
| `warehouseId` | Optional positive ID. An explicitly selected warehouse outside current scope returns HTTP 403. |
| `productId` | Optional positive ID. A product with no authorized valuation yields an empty page. |
| `page` | Zero-based. Defaults to 0. |
| `size` | 1–100. Defaults to 20. |

The fixed order is warehouse ID then product ID, both ascending. Unknown, repeated and empty parameters return HTTP 400. Financial selectors and custom sort are unsupported. Invalid authentication returns HTTP 401. Missing financial or inventory permission returns HTTP 403.

HTTP 200 returns the standard API envelope with `content`, `page`, `size`, `totalElements` and `totalPages`. Each row contains `warehouseId`, `productId`, `physicalQuantity` in base units at six decimals, authoritative `inventoryValue` at 12 decimals, derived `averageCost` at six decimals and the pinned `currency`. The average uses HALF_UP and is zero for a persisted zero-quantity pool. Physical stock includes reserved quantity. A missing pool yields no row, even when balances exist. Unknown costs require reconciliation.

The endpoint returns one row per persisted warehouse/product pool. Count and page share a read-only REPEATABLE READ snapshot for one request. Separate page requests can observe later commits. Company-wide and warehouse monetary summaries, public reconciliation, and a historical financial movement route require separate approved API contracts. The existing seven inventory routes retain their quantity or metadata fields. [Valuation policy](INVENTORY_VALUATION_POLICY.md)

Authenticated run `P66-95F0A810E685` verified the product-filtered empty page with zero active warehouses, the HTTP 403 response for an explicit inactive warehouse and HTTP 401 after session revocation. Isolated PostgreSQL covered populated warehouse isolation and financial access. [Phase 6.6 acceptance](TASK6_IMPLEMENTATION_REPORT.md#phase-66-inventory-valuation-and-costing)

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).
