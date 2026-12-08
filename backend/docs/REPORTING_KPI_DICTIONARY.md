# Proposed KPI dictionary

All dashboard KPIs use REPORT_READ and their detailed report grants, active scoped warehouses and a single read snapshot. Unless a row specifies a window, use current snapshot state. Empty eligible counts are zero. A share with zero or unknown denominator is undefined. Unknown/contradictory evidence carries status and coverage, with no synthetic zero. Combined quantities are grouped by product and compatible base unit.

| KPI or measure | Source and calculation | Domain gate and evidence policy |
| --- | --- | --- |
| Stocked SKUs | Distinct product IDs with positive physical balance anywhere in scope. Zero-available SKU population is products with at least one persisted scoped balance, grouped per product before testing available = 0. | INVENTORY_READ. No-stock catalog products outside the population. Negative quantities remain discrepancies. |
| Warehouse distribution | Active authorized warehouses, owned location counts, per-product physical/reserved/available from scoped balance coordinates. Count location IDs distinct. | WAREHOUSE_READ, LOCATION_READ or INVENTORY_READ per measure. No utilization. |
| Current VND value | Sum each V26 warehouse/product pool exactly once. Coverage compares scoped balance product keys and physical totals against pools. MWA derives from exact value/physical. | INVENTORY_READ and INVENTORY_COST_READ. Missing pool differs from zero; suppress complete totals when coverage fails. Zero pool quantity follows the accepted average convention. |
| Movement trend | Count immutable movement IDs per business-time bucket and type. Signed quantity grouped by product/historical base unit. Count transfer documents separately from their legs. | INVENTORY_READ plus source read for identity and both transfer scopes. Unknown unit yields status, never current conversion. Money uses V26 only under separate financial gates. |
| Open / pending orders | Count distinct PO/SO IDs in DRAFT, PENDING_APPROVAL or CONFIRMED. Pending is the PENDING_APPROVAL subset; CANCELLED and COMPLETED excluded from open. | Matching PO/SO read. Use stored status. |
| Fulfillment and outstanding | Per line, frozen ordered less verified received/issued, then compatible grouping. Count PARTIAL purchase or PARTIALLY_ISSUED sales only under accepted evidence checks. Sales allocation capacity is outstanding less active reserved. | PO/SO read. Preserve unknowns and known negative discrepancies. Aging from confirmed timestamp only when available; otherwise unavailable. |
| Completed order trend | Distinct document completions attributable to verified final posted receipt/issue evidence, bucketed by posting time within the explicit range. | PO/SO read and relevant receipt/issue authority. Legacy completion lacking attributable time stays unclassified. |
| Ordered and posted value | Frozen commercial line quantity × approved historical price, separately from verified V26 acquisition or issue value. | PURCHASE_COST_READ or SALES_PRICE_READ for commercial terms; duplicate source links are discrepancies. Inventory issue valuation also requires Inventory read/cost gates. |
| Expiry | Distinct scoped positive-stock batch IDs. Expired if expiresOn < business date; expiring from business date through +horizon inclusive; null in unknown-expiry bucket. | BATCH_READ and INVENTORY_READ. Unknown expiry is neutral. No default horizon. |
| Stocktaking progress | Count sessions by closure/open status and mode. Count latest attempts with/without observations, explicit observed zero, stale or expired using stocktaking facts. Count prior attempts separately. | STOCKTAKING_READ. Expected and zero/nonzero variance counts require REVIEW; omit status-derived variance proxies for blind consumers. |
| Corrections and operational queues | Count open transfers/adjustments in DRAFT, PENDING_APPROVAL or CONFIRMED. Outstanding corrections are reviewed current nonzero variances without a completed valid correction, excluding cancelled sessions. | Transfer both scopes, adjustment READ, and count REVIEW for variance-derived queues. Prior cancelled replacements remain history only. |

Defer turnover, recognized revenue, profit, capacity utilization, low-stock, reorder, service-level target and forecast KPIs until reliable evidence and approved business semantics exist.

### Phase 11.1 projection decisions

Zero-availability filtering applies after the warehouse/product balance group is formed. Warehouse summaries describe distinct stocked SKUs and omit a combined quantity. Valuation values are emitted as decimal strings. Missing current pools and inconsistent quantity coverage withhold full value. A movement with unsupported historical unit evidence contributes its movement count without an invented unit or a verified signed quantity. Blind financial omission leaves the count, quantity and cursor unchanged.

## Phase 11.2 purchasing and sales measures

| Measure | Population and definition |
| --- | --- |
| Orders, open, partial, completed, cancelled | Count each scoped order once. Open comprises draft, pending approval and confirmed. Partial is a confirmed order with verified positive cumulative receipt or issue quantity and is a subset of open. Completed and cancelled reflect stored lifecycle status. |
| Ordered, posted and outstanding | Frozen base quantity per stable line. Posted uses verified receipt or issue evidence. Outstanding is ordered less posted for confirmed or completed orders with supported evidence. No compatible-unit assumptions are made across lines. |
| Reserved and allocation capacity | Sales only. Reserved is current supported active line reservation quantity in the order warehouse. Allocation capacity is outstanding less reserved. It measures remaining unallocated demand. |
| Commercial amount | Frozen entered quantity times the submitted unit price or cost. Draft terms are unapproved; cancelled orders require submission evidence to report frozen commercial terms. |
| Posting value | Purchasing uses verified receipt acquisition evidence and sales uses authoritative outbound V26 value. Exact values are given by currency. Commercial and posting values carry no recognition of revenue, expense or realized profit. |

An empty population returns an empty page. Supported zero is a numeric zero. `UNSUPPORTED` identifies legacy evidence, `MISSING` identifies absent required evidence, and `DISCREPANCY` takes precedence when accepted facts conflict. Nonverified fulfillment or monetary totals are omitted. Draft commercial evidence uses `NOT_APPLICABLE`. Date filters select the order cohort and cumulative fulfillment is evaluated at the query snapshot.

## Phase 11.3 operational measures

| Measure | Definition |
| --- | --- |
| Warehouse distribution | Count an active scoped warehouse even with no balances. Count stocked product IDs once and, with Location read, count each owned location once. Inactive and deleted locations form a subset. Quantities appear only by warehouse, product and its current balance base unit. |
| Batch expiry | Use business-local today in Asia/Ho_Chi_Minh. An expiry before today is expired, today through today plus the requested number of days is expiring, and a later date is outside the horizon. An undated batch has no expiry classification by age. Include zero-stock balance groups only by request. |
| Blind stocktaking coverage | Count each selected session and each latest attempt once. Observed includes explicitly counted zero. Uncounted includes expired, unobserved attempts. Prior attempts are excluded from current coverage. |
| Reviewer variance and stale observations | Use the immutable reviewed difference on the latest attempt and its historical base unit. Count zero and nonzero only when the observation is eligible. An open-session observation that fails the V42 current-evidence predicate is stale. Closed-session evidence is historical. Prior attempts count separately. |
| Correction status and history | Count owned and verified pending, completed, cancelled and replacement adjustment events, including history in session rollups. Count unverified owned evidence separately. An outstanding coordinate is a current reviewed nonzero variance in an open session without a verified completed correction. Cancelled replacements remain history and pending corrections can still be outstanding. |

Cross-product quantities and monetary correction values are excluded. A supported zero differs from no observation or no admitted fact.

## Phase 11.4 dashboard measures

| Dashboard measure | Calculation and evidence |
| --- | --- |
| Inventory and expiry | Count stocked SKUs, positive available SKUs, and known-zero available SKUs once across selected warehouses. An item must have a scoped balance to count as zero available. Count distinct positive-stock batch IDs once per expiry bucket. Sum each admitted V26 warehouse/product valuation pool once. Missing pool coverage is unavailable and a physical mismatch takes precedence as discrepancy. |
| Purchasing and sales | Open is draft, pending approval or confirmed. Partial is a verified confirmed order with positive posted fulfillment, counted once. Sales awaiting allocation means at least one eligible line has positive allocation capacity. Awaiting issue means at least one eligible line has an active supported reservation. The two queues may overlap. The evidence label on partial and queue measures describes coverage, and their integers count verified orders only. |
| Fulfillment coverage and completion | Coverage is verified confirmed/completed order count divided by the eligible order count, as a four-place decimal ratio. With no denominator it is undefined. Completed-in-period uses the latest verified posting on each completed order. Completed orders with unattributable history prevent an exact period total. Trend counts retain the verified subset. |
| Operational queues | Count supported transfer and adjustment drafts, pending approvals and confirmed documents. A transfer needs both active warehouse scopes and contributes once if either endpoint is selected. Stocktaking counts open sessions and latest coordinate progress. Reviewed correction counts use owned evidence from open sessions and exclude unsupported links from verified pending counts. |
| Trends | Count immutable admitted stock movements by stored type and business-local bucket; count orders by creation instant. Count a receipt or issue once at its verified posting instant. Count verified order completion at its final posting. Financial value change is signed V26 movement value with source-specific financial admission. It is inventory movement value, with no accounting recognition. |

The dashboard uses `VERIFIED`, `UNDEFINED`, `UNAVAILABLE`, `UNSUPPORTED`, and `DISCREPANCY` labels where a measure needs an evidence qualifier. An empty authorized population has zero counts. Unauthorized projections are omitted, including their evidence metadata.

## Phase 11.5 export semantics

CSV uses the matching detailed-report population and ordering over one authorized snapshot. Filtering, quantity and valuation calculations, business dates, lineage, and evidence classifications are shared with JSON. Blank cells indicate absent values. A supported numeric zero is written as a numeric zero. Output contains no synthetic subtotals, page markers or metadata rows. Financial and investigation headers follow the admitted projection, preserving separate warehouse, source, cost, and reviewer permissions.
