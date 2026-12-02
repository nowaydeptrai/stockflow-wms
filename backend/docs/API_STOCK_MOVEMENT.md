# Stock movement and ledger reads

The stock ledger is `stock_movements`. Phase 6.5 provides one public quantity-only representation of its economic records, plus internal reconciliation. Neither API grants ledger mutation or exposes money.

| Method | Route | Successful response |
| --- | --- | --- |
| GET | `/api/v1/inventory/movements` | HTTP 200 with a page in the standard API envelope |
| GET | `/api/v1/inventory/movements/{id}` | HTTP 200 with one movement in the standard API envelope |

Both routes require a bearer session with effective `INVENTORY_READ`. Warehouse assignment and active warehouse predicates apply before query filtering, counting and paging. Global warehouse access still excludes inactive and deleted warehouses. In-scope history remains available for inactive products and locations, historical batches and retired definitions. Session permission and assignment changes take effect on subsequent requests under the existing admission policy.

## List parameters

- Optional positive `productId`, `warehouseId`, `locationId` and `batchId`. An explicitly denied warehouse returns 403. A missing or hidden location or historical batch used in an ownership check returns 404. A visible location paired with another warehouse or visible historical batch paired with another product returns 400.
- Optional `movementType` from RECEIPT, ISSUE, TRANSFER_OUT, TRANSFER_IN or ADJUSTMENT. Optional `direction` is IN or OUT and follows the sign of quantity.
- Optional `postedFrom` and `postedBefore` are ISO 8601 timestamps with offsets and microsecond precision. Supply both or neither. The interval is half-open, at most 366 days and must have a positive duration. Offset values compare as instants. Omitting both leaves the time filter unbounded.
- Optional `sourceType`, `sourceId` and `sourceLineId`. A header ID requires a type, and a line ID requires both. Source type follows the existing document enum. The matching source read grant is required for explicit source filtering.
- Optional `postingKey` is an exact case-sensitive key up to 160 characters. At least one source read grant is required. Only allowed source types can match.
- Zero-based `page` defaults to 0. `size` defaults to 20 and accepts 1–100. `sort` accepts `postedAt,desc` by default or `postedAt,asc`. Movement ID breaks ties in the same direction. Count and page data share a repeatable-read transaction for one request. Separate pages can observe different committed states.

## Response and security

The page contains `content`, `page`, `size`, `totalElements` and `totalPages`. A movement includes `id`, `productId`, `warehouseId`, `locationId`, nullable `batchId`, `movementType`, `direction`, signed base-unit `quantity` and `postedAt`. `postedAt` is the immutable recorded creation timestamp. There is no distinct business timestamp or commit ordering guarantee. IDs are historical references. Current descriptive catalog fields and actor details are outside the response contract.

`sourceType`, `sourceId`, `sourceLineId` and `postingKey` are visible only with the existing read grant for the corresponding purchase order, goods receipt, sales order, goods issue, stock transfer or stock adjustment. Source records can be polymorphic legacy references. A returned ID is evidence stored on the movement. It does not assert current document existence. The nullable `reservationBacked` flag is available only for issues with posting evidence and requires `GOODS_ISSUE_READ`, `SALES_ORDER_READ` and `INVENTORY_RESERVE`. It represents the immutable link through V27. Reservation creation and release never create ledger rows.

`conversion` supplies `originalQuantity`, `originalUnitId`, `baseUnitId`, `definitionId`, `definitionVersion`, `factor` and `direction` from immutable evidence. It is null for legacy rows without evidence. A documented identity conversion appears only when the recorded evidence says IDENTITY. The stored signed movement quantity gives the original converted base-unit result. No current master conversion is recomputed.

Unit costs, value deltas, balances and valuation money are omitted for all roles and cannot be filtered or sorted. Missing authentication returns 401. Insufficient effective permission and denied explicit warehouse or source selectors return 403. Missing and out-of-scope detail IDs both return 404. Invalid, unknown or repeated parameters return 400. Authorized no-match lists return HTTP 200 and empty results. Detail accepts no query parameters.

Internal reconciliation is documented separately. [Transaction design](INVENTORY_TRANSACTION_DESIGN.md)

Phase 6.5 acceptance passed. Authenticated persistent run `P65-43A9A209C7F3` verified the empty movement list, missing detail, inactive warehouse denial and rejection of financial selectors. Isolated PostgreSQL regressions verified populated movement history, warehouse scope and financial field omission. [Implementation report and sanitized log path](TASK6_IMPLEMENTATION_REPORT.md#phase-65-stock-movements-and-ledger-queries)

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).
