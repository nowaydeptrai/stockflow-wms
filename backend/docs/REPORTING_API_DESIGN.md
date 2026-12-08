# Proposed reporting API

All paths are GET under `/api/v1/reports`. This inventory is provisional. Use existing detailed routes for drill-down, subject to their own authorization. Require `REPORT_READ` plus the grants below.

| Path | Proposed selectors | Projection and additional access |
| --- | --- | --- |
| /inventory/quantities | warehouseId, productId or sku, categoryId, locationId, batchId, availabilityStatus, groupBy | Product/base-unit groups or warehouse distinct SKU counts. `INVENTORY_READ`. Catalog/warehouse label and dimension filters require their matching read grants. |
| /inventory/valuations | warehouseId, productId or sku, groupBy | Warehouse/product pools or warehouse VND totals, coverage and evidence status. `INVENTORY_READ` and `INVENTORY_COST_READ`. No location or batch selectors. |
| /inventory/movements | warehouseId, productId, locationId, batchId, movementType, direction, postedFrom, postedBefore, groupBy, includeFinancial | Signed product/unit groups, movement counts and authorized references. `INVENTORY_READ`; source selectors and links require source reads. Opt-in money also requires `INVENTORY_COST_READ` and source financial permissions where applicable. |
| /purchasing | warehouseId, supplierId, productId, status, dateBasis, from, to, groupBy, includeFinancial | Order status and fulfillment measures. `PURCHASE_ORDER_READ`, with supplier/product access for their selectors. Receipt trace additionally requires `GOODS_RECEIPT_READ`. Monetary fields require `PURCHASE_COST_READ`. |
| /sales | warehouseId, customerId, productId, status, dateBasis, from, to, groupBy, includeFinancial | Order, issue and allocation measures. `SALES_ORDER_READ`, with customer/product access for selectors. Issue trace requires `GOODS_ISSUE_READ`; reservation trace retains Inventory and reservation grants. Commercial and ledger values have separate gates. |
| /warehouses, /batches, /stocktaking | warehouseId plus applicable product, batch, horizon or count-mode/status filters | Scoped distribution, expiry or count progress. Require `WAREHOUSE_READ` and the relevant `LOCATION_READ` or Inventory grants per measure, `BATCH_READ` plus `INVENTORY_READ` for expiry, or `STOCKTAKING_READ` for counts. Reviewer-only variance sections. |
| /dashboard | warehouseId, from, to, bucket | Small nested authorized KPI sections with explicit evidence status. Same grants as their detailed reports. Unauthorized sections omitted. |
| /exports/{report} | Same filters and sort as the approved report, no page cursor | Synchronous CSV in 11.5, with the same report/domain/financial grants and warehouse bounds. No new export grant proposed. |

## Request and response conventions

Use the existing success envelope for JSON and a typed `data` with generatedAt, rows and nextCursor. Grouped results may include explicitly scoped totals and evidence coverage computed independently of page size. Default 50 rows, max 100. Proposed single warehouse selector or implicit authorized set, up to 16 distinct allowlisted query keys, one value per key, max 100 characters per SKU/status/dimension token and 512 per cursor. Exact positive int64 IDs, bounded enum values and allowlisted group/sort fields. Sort groups by stable IDs and deep ledger rows by posting timestamp plus movement ID. Bind cursor to sort and canonical filter set, recheck live scope on every request, and reject cursor/filter mismatch. Separate pages may observe later commits.

Require both bounds on movement history, max 90 days. Wider commercial/dashboard windows max 366 business days when filtered; dashboard trend max 90 daily or 12 monthly buckets. Expiry horizon explicit 0–366 days with no default. Current snapshots take no date range. Propose database statement timeout 5 s and request budget 10 s for JSON; JSON payload limit 1 MiB. Return 400 for invalid/repeated filters or forbidden cursor syntax, 401 for missing/revoked session, 403 for missing grants or denied explicit warehouse, 404 for missing or hidden owned detail selector, 413 for report/export size limits and 503 for timeout. Reject unauthorized money-related selectors before querying. Scope first and omit unauthorized sections entirely.

## Export proposal for 11.5

Allowlisted reports only. Standard UTF-8 comma-separated CSV with deterministic columns, quote/escape delimiters and quotes, ISO dates/offset timestamps, plain decimal quantities and VND amounts, safe fixed attachment filenames and no-store. Preserve literal textual identifiers including leading zeros in CSV bytes. Spreadsheet auto-typing varies; document text import for identifier columns. Escape formula-leading text, including whitespace/control-prefixed formula markers, and test round trips. Keep actual numeric fields typed by the report and formatted as numbers. Cap at 10,000 rows, 5 MiB and 20 s request time with a 10 s statement timeout. Preflight cap+1 and buffer up to the byte cap in the same scoped snapshot before sending headers; reject overflow with 413 without emitting a partial CSV. No XLSX, persistence or background jobs without separate approval.

## Phase 11.1 inventory routes

The three Inventory GET routes are implemented on V42. Group tokens are uppercase. Quantity defaults to PRODUCT and returns one warehouse/product/base-unit row. WAREHOUSE returns stocked SKU counts and omits cross-product quantities. Valuation defaults to PRODUCT and returns one warehouse/product pool with physical pool quantity, value, average cost and evidence coverage. WAREHOUSE returns exact VND value only if every scoped valuation key is covered and consistent. It omits mixed-product quantities and averages. Money uses plain decimal strings for client-side precision. An absent pool is ABSENT, and a quantity mismatch is DISCREPANCY. Known zero pools remain zero.

Movement defaults to DETAIL, descending by posting time and ID. PRODUCT groups by warehouse, product and historical base unit; WAREHOUSE counts movements without summing unlike quantities. Use ISO offset timestamps at microsecond precision and a half-open interval of up to exactly 90 days, including earlier historical ranges. Missing immutable unit evidence is UNSUPPORTED. Inconsistent conversion is DISCREPANCY. The API omits unverified signed quantities and never guesses a historical unit. A transfer leg is omitted unless the transfer source grant, directional ownership and both active warehouse scopes are established.

For DETAIL, authorized source type, document ID and line ID allow drill-down through existing routes. No source/posting-key selector is exposed in this reporting slice. includeFinancial=true requires INVENTORY_COST_READ. Receipt and purchase values additionally require PURCHASE_COST_READ with the source read grant. Restricted source values are omitted, including grouped value for any group containing such evidence. Nonfinancial rows are identical regardless of opt-in. Verified values come from V26 value_delta. Movement batch selectors with no admitted matching history return empty rows.

The response is data.generatedAt, data.rows and nullable data.nextCursor. Reuse the cursor with identical filters and grouping. Quantity and valuation sort by warehouse/product/unit keys as applicable. Each query checks current grants and scope and runs read-only at REPEATABLE READ, with a five-second PostgreSQL statement budget inside the ten-second transaction. Page size is 1–100, default 50. Rows contain bounded projections without user-controlled free text. No export endpoint is part of 11.1.

## Phase 11.2 order reports

`GET /api/v1/reports/purchasing` and `GET /api/v1/reports/sales` return the standard read-only report page (`asOf`, `rows`, and optional `nextCursor`). `groupBy` accepts `ORDER` (default), `LINE`, `WAREHOUSE`, and `SUPPLIER` for purchasing or `CUSTOMER` for sales. Partner summaries are per warehouse. The stable ordering is warehouse, then order or partner, then line when applicable. Limit defaults to 50 and is capped at 100. The cursor binds the normalized selectors and projection; warehouse scope is resolved again on each request.

Both accept `warehouseId`, `productId`, `status`, `includeFinancial`, and their corresponding `supplierId` or `customerId`. A product filter selects orders containing that product and retains their complete authorized line populations. `dateBasis=CREATED_AT` selects the creation date, with optional `from` plus `to`. `dateBasis=POSTED_AT` requires both dates and source read access. It selects orders with a verified receipt or issue in the window and returns each selected order's cumulative fulfillment as of the query snapshot. Dates are `yyyy-MM-dd`, from inclusive and to exclusive in Asia/Ho_Chi_Minh, at most 366 days apart. Invalid selectors or mismatched cursors return HTTP 400.

Line rows identify the original order and line, product, and frozen base unit. Their quantity fields are `ordered`, `posted`, `outstanding`, and, for sales, `reserved` and `allocationCapacity` when supported. Summary rows count documents once with no incompatible unit rollups. See the KPI dictionary for statuses and evidence. Explicit financial requests expose independently authorized `commercial` and `postingValue` objects with evidence, currency, and exact decimal-string amount when verified. A request with no permitted financial projection returns HTTP 403. Financial authorization can omit either object independently. All rows are read in a bounded read-only PostgreSQL repeatable-read snapshot. An unfiltered report can evaluate the full authorized order cohort. A selective warehouse, date range, or partner filter reduces that work. Query timeout returns HTTP 503.

## Phase 11.3 operational reports

| GET path | Selectors and projection |
| --- | --- |
| `/api/v1/reports/warehouses` | `warehouseId`, optional `productId`, and `groupBy=WAREHOUSE\|PRODUCT`. Warehouse rows include stocked SKU count and, when authorized, owned location and inactive-location counts. Product rows return physical, reserved and available quantities at warehouse/product/base-unit grain. |
| `/api/v1/reports/batches` | `warehouseId`, `productId`, `batchId`, required `horizonDays` 0–366, `expiryStatus` and `includeZeroStock`. One row per scoped balance-backed warehouse/product/batch. Expiry statuses are `EXPIRED`, `EXPIRING`, `OUTSIDE_HORIZON` and `UNDATED`. |
| `/api/v1/reports/stocktaking` | `warehouseId`, `sessionId`, `mode=FULL\|TARGETED`, `status=OPEN\|COMPLETED\|CANCELLED`, `groupBy=SESSION\|COORDINATE\|WAREHOUSE`, `includeVariance` and `includeCorrections`. Latest coordinates underpin progress. Opt-in reviewer sections add variance and, with adjustment read access, correction status and historical event counts. |

All three support `limit` and the existing `nextCursor` contract. Warehouse and stocktaking default to their first grouping. Pages use the existing report envelope, a bounded read-only repeatable-read transaction, and stable warehouse/product/unit, warehouse/product/batch, or warehouse/session/coordinate keys as applicable. Batch cursors are bound to the business date and must be restarted after local midnight. Out-of-scope explicit warehouses return 403. A within-route product, batch or session selector without admitted facts yields an empty detail population.

Only balance-backed batches appear, so an undated or zero-stock row confirms an authorized balance. Zero stock is excluded by default. The expiry date may be omitted on an undated row. Inactive product references are retained and labeled. Inactive locations in active warehouses remain in physical totals. Location counts, when authorized, include retained inactive and deleted location references as inactive.

Stocktaking defaults to blind progress. It returns session lifecycle and observed quantities only at coordinate grain, including explicit observed zero. The default omits expected values, reviewed variances, freshness, prior attempts and correction status. Strict selectors offer no variance, expected-quantity, or correction filters or sorts. Reviewer coordinate rows can expose frozen expected and reviewed variance in the recorded base unit. The latest attempt can be stale independently of its observed quantity. Correction status and history counts use scoped, owned adjustment provenance. Detailed investigation and financial evidence remain available through their existing separately authorized routes. These three reports contain no monetary fields.

## Phase 11.4 dashboard

`GET /api/v1/reports/dashboard` returns a typed `data` object with `generatedAt` and authorized `inventory`, `expiry`, `purchasing`, `sales`, `operations`, and `trends` sections. The optional `warehouseId` narrows facts. Transfer admission still checks both endpoints against the caller's active scope, even when only one selected warehouse contributes a leg. No unauthorized section or field is returned. Correction counts require `includeCorrections=true` and separate reviewer and adjustment authority. Queue totals are fixed-size counts by state, with detailed documents available under their existing permissions.

Provide `horizonDays` from 0 through 366 for expiry. Without the horizon, expiry is omitted. Provide both `from` (inclusive) and `to` (exclusive) as business-local dates in Asia/Ho_Chi_Minh for trends. `bucket=DAY` is the default and is limited to 90 days. `MONTH` admits at most 12 calendar buckets and a 366-day window. The first and last buckets are clipped to the requested window. Without the dates, the response contains current measures only. Day and month filters affect trend series and completed-in-period metrics. Open, partial, allocation, and queue metrics describe current snapshot state. IDs and flags use the standard strict report parsing rules.

`includeFinancial=true` requests separately authorized V26 current value and V26 signed inventory-value change per bucket. No commercial order amounts appear in this response. The financial metric omits its amount when facts are unsupported, incomplete, or contradictory. A trend bucket containing any source with unavailable financial authorization omits its value-change field. Monetary amounts are decimal strings and counts are integers. Counts of movements are by stored type, with no aggregate quantities across products. Absent movement-type keys in an admitted bucket represent zero movements of that type. Receipt, issue, and completed-order trend counts include verified attributable evidence only.

Read-only REPEATABLE READ covers all authorized sections together. HTTP 400 covers invalid selectors, HTTP 403 covers missing report authority or a denied explicit warehouse, and HTTP 503 covers a reporting query timeout. Each section has fixed cardinality or a bounded bucket count. No cross-request cache is used.

## Phase 11.5 CSV exports

`GET /api/v1/reports/exports/{report}` accepts the following fixed names. Each uses the corresponding JSON route's selectors, grouping, evidence rules, and ordering.

| Export name | Detailed projection |
| --- | --- |
| `inventory-quantities` | `/inventory/quantities` |
| `inventory-valuations` | `/inventory/valuations` |
| `inventory-movements` | `/inventory/movements` |
| `purchasing` | `/purchasing` |
| `sales` | `/sales` |
| `warehouses` | `/warehouses` |
| `batches` | `/batches` |
| `stocktaking` | `/stocktaking` |

Exports reject `limit` and `cursor` with HTTP 400. Unknown report names return HTTP 404. Interactive JSON routes still use a page size of 1–100 (default 50) and their existing keyset cursors. Both formats use the same strict identifiers, dates, filter allowlists and fixed tie-breakers.

A successful export uses `text/csv;charset=UTF-8`, a fixed attachment filename matching the allowlisted name, and `Cache-Control: no-store`. It contains a header followed by CRLF-delimited data rows. It uses comma delimiters, double-quoted fields when required and doubled embedded quotes. Null and omitted cell values are blank. IDs are emitted as plain text digits, amounts and quantities as plain decimals, dates as ISO local dates and timestamps as ISO offset timestamps. Column order is fixed within each report grouping; optional money, location and linked-source column groups appear only when the admitted rows expose those fields. Reviewer and correction columns require the corresponding authorized opt-in. No customer-supplied value is used in download headers or filenames.

Literal Unicode and leading zeros are preserved in CSV bytes. To retain identifiers and high-precision decimals in a spreadsheet, import those columns as text. Spreadsheet auto-detection can strip leading zeros or round long numbers. Potentially executable text is prefixed with an apostrophe, including formula markers after leading whitespace or control characters. Signed numeric fields remain numeric. The export does not use spreadsheet formulas to preserve identifiers.

One repeatable-read snapshot selects up to 10,001 rows, then buffers and checks the complete CSV before sending download headers. HTTP 413 applies above 10,000 data rows or 5 MiB of encoded CSV, with the header and line endings included in the byte cap. HTTP 503 applies on timeout. The statement budget is 10 seconds inside a 20-second export transaction. An empty admitted population returns a header-only CSV.

## Phase 11.6 security clarification

Inventory cursors distinguish an omitted SKU from SKU text and follow the case-insensitive catalog lookup. Restart pagination sequences created with an explicit SKU before the Phase 11.6 correction. A cursor carries no permission or warehouse authority. Every new report or CSV request resolves current authorization. An already admitted repeatable-read snapshot can complete under its pinned view when authorization changes concurrently.
## Phase 11.7 order report execution

An ORDER page filtered by creation date can select its scoped order headers before evaluating fulfillment. The same sort, cursor, row cap and evidence logic still apply. Posting-date admission, grouped reports and line-level projections retain their full source populations. Source presence narrows the work before validation without substituting for receipt, issue or reservation evidence.
## Acceptance evidence

The isolated Phase 11.8 journey reconciles the detailed reports, Dashboard and CSV with independently calculated quantities, valuation, fulfillment, expiry and reviewed count variance. It exercises scoped transfer visibility, financial redaction and blind count exports. [Final acceptance](TASK11_FINAL_ACCEPTANCE_REPORT.md)
