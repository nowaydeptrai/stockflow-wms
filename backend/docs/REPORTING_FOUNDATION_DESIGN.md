# Reporting foundation and gap analysis

## Reuse and gaps

| Area | Accepted source and reusable projection | Reporting gap |
| --- | --- | --- |
| Quantity and distribution | `stock_balances` and `InventoryQueryService` balance/availability queries. Warehouse and location ownership comes from persisted coordinates. | Product or warehouse grouped pages across the authorized selection, with distinct stocked SKU counts. |
| Current valuation | V26 `inventory_valuations`, one warehouse/product pool, and `InventoryValuationQueryService`. | Scoped group and grand totals with missing-pool coverage and separate consistency status. |
| Movement | V4 `stock_movements`, V26 `stock_posting_evidence`, V38 transfer and V40 adjustment evidence. Reuse `StockMovementQueryService` and document reconciliation. | Time-bounded grouped historical quantities with separate, authorized posting-value measures. |
| Purchase and sales | `PurchaseFulfillmentService` checks V4/V26/V31. `SalesFulfillmentService` checks V26/V27/V34/V35 alongside issues and reservations. | Set-oriented order, supplier, customer and warehouse rollups using the same evidence rules. Preserve line identity before grouping. |
| Warehouse and expiry | Warehouse/location reads and scoped batch reads backed by `batches` and balances. | Scoped distribution, dimension counts and explicit expiry-window summaries. |
| Stocktaking | V41 sessions and coordinates, V42 variance reviews, corrections and closures, and the existing investigation projection. | Latest-attempt progress, historical recount counts, and correction pipeline counts with blind-count controls. |
| Dashboard and export | Existing report grant, typed projections, metadata-only operational audit and repeatable-read query patterns. | KPI composition, bounded export and reporting-specific authorization tests. Operational audit remains the metadata drill-down. |

[Balance API](API_INVENTORY_BALANCE.md) · [Valuation API](API_INVENTORY_VALUATION.md) · [Movement API](API_STOCK_MOVEMENT.md) · [Purchase fulfillment](API_PURCHASE_FULFILLMENT.md) · [Sales fulfillment](API_SALES_FULFILLMENT.md) · [Stocktaking API](STOCKTAKING_API_DESIGN.md)

## Architecture and performance

Propose a reporting read module with typed projections alongside existing modules. Share scope, validated selectors and fact semantics. Use grouped SQL rather than calling one fulfillment service per order. Filter authorized facts first, deduplicate by stable keys, aggregate child rows before joins, and use one read-only REPEATABLE READ transaction for related results. Never lock inventory rows for reporting.

Candidate access paths are the V4 balance coordinate uniqueness and product/warehouse/time movement index, V41 coordinate movement and session indexes, the V26 valuation pool and posting evidence primary keys, V28/V32 warehouse indexes, V5–V8 order/line/source indexes, and V42 correction-coordinate and lineage indexes. Wide date ranges, sparse authorized scope, many optional predicates, and group/count scans can still be expensive. Value fan-out across locations and partial fulfillment splits create correctness and cost risks.

Start on V42 with no migration, cache, or precomputed tables. Benchmark EXPLAIN (ANALYZE, BUFFERS) and separately time authenticated application requests. Include empty, skewed multi-warehouse, dense and deep-history fixtures, exact fixture sizes, query counts, memory and export caps, and concurrent posting schedules. Use five warm-ups and at least 30 samples per repeatable latency case, with median and nearest-rank P95. Test late cursors and scope selectivity. No performance claim is made in Phase 11.0. Bring demonstrated index needs back for additive approval.

Task 11 sequence follows the master specification. Inventory and valuation 11.1, purchasing and sales 11.2, warehouse/batch/stocktaking 11.3, dashboard 11.4, filters and export 11.5, security 11.6, optimization 11.7, and final acceptance 11.8. Each phase is separately gated.
