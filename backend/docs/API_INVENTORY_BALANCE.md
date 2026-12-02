# Inventory balance and availability API

All three Phase 6.1 endpoints require an RS256 bearer session, the current effective `INVENTORY_READ` grant and active warehouse scope. ADMIN's global grant covers active, undeleted warehouses. Other callers see only assigned active, undeleted warehouses. Scope is resolved for each request and applied in PostgreSQL before selecting rows, counting pages or summing quantities.

| Method and path | Request | HTTP 200 data |
| --- | --- | --- |
| GET `/api/v1/inventory/balances` | Optional `productId` or `sku`, `warehouseId`, `locationId`, `batchId`, `minPhysicalQuantity`, `minAvailableQuantity`, pagination and sort | Page of balance views |
| GET `/api/v1/inventory/balances/{id}` | Positive numeric balance ID | One balance view |
| GET `/api/v1/inventory/availability` | Required `productId`, optional `warehouseId`, `locationId`, `batchId`, pagination and sort | Page of product/warehouse quantity totals |

Responses use `ApiResponse` with `success`, `message`, `data` and `timestamp`. A balance view has `id`, `productId`, `baseUnitId`, `warehouseId`, `locationId`, nullable `batchId`, `physicalQuantity`, `reservedQuantity` and `availableQuantity`. Each availability row has `productId`, `baseUnitId`, `warehouseId` and the same three quantity fields. Page data contains `content`, `page`, `size`, `totalElements` and `totalPages`. Totals count the filtered rows or groups regardless of the requested page.

## Filters and order

- IDs are positive integers. `sku` is a case-insensitive lookup of a single canonical catalog SKU using 1–80 letters, digits, periods, underscores or hyphens and an alphanumeric first character. Supplying both product selectors is invalid.
- Balance quantity thresholds are inclusive and use nonnegative decimals with up to 14 integer and six fractional digits.
- A location selector matches its persisted warehouse. A location or batch outside the caller's visible scope is handled like a missing selector. A batch selector requires at least one balance in the caller's active warehouse scope. The requested warehouse, location and batch then narrow the contributing rows. A visible location/warehouse mismatch or visible batch/product mismatch is rejected.
- Both lists use zero-based `page` (default 0) and `size` 1–100 (default 20). Use `sort=field,asc` or `sort=field,desc`. Balance sort supports `physicalQuantity`, `reservedQuantity` and `availableQuantity` with ID ascending as tie-breaker. Default balance order is warehouse, location, product, batch with null first, then balance ID. Availability defaults to warehouse ID and supports `warehouseId`, `physicalQuantity` and `availableQuantity`, with warehouse ID ascending for quantity ties.

## Quantity and lifecycle semantics

The balance coordinate is warehouse, owned location, product and nullable batch. Quantities are exact decimals in the product's base unit. Available quantity is physical minus reserved. Availability sums only matching scoped balances for one product and groups by warehouse. Location and batch filters narrow the sums within each warehouse. Aggregates can exceed the precision of a single balance value.

An existing zero balance returns a row with zero quantities. A valid product without matching stock returns an empty page, and a request beyond the last page returns empty content with the existing totals. Eligible warehouse scope governs visibility. Within that scope, referenced inactive products, inactive locations and expired batches can contribute stored stock. Arithmetic availability says how much physical stock is unreserved. Allocation eligibility requires separate lifecycle and expiry checks in later phases.

## Error and financial policy

| Status | Condition |
| --- | --- |
| 400 | Missing required argument, invalid identifier/quantity/paging/sort, unknown or repeated query parameter, conflicting product selectors, or incompatible visible ownership |
| 401 | Missing, invalid or revoked bearer |
| 403 | Effective permission absent or explicit warehouse outside active scope, including an absent warehouse ID |
| 404 | Missing product, or missing or hidden balance, location or batch |

Cost, price, value and cost-related sort/filter inputs are outside the quantity contract for every role. The SQL projects quantities and coordinates only. Reads produce no business-change audits, balance rows, reservations or movements. Assignment and effective grant changes apply to subsequent requests using the same token. Each admitted query uses one consistent database snapshot.

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).
