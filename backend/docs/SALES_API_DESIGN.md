# Proposed Task 8 API

Phase 8.1 draft routes, Phase 8.2 lifecycle routes and Phase 8.3 allocation routes are implemented. Later routes remain design proposals. Effective authorities are checked at service boundaries with active warehouse scope. Write responses omit protected financial fields unless the caller separately holds the document read grant and relevant financial grants. Reject unsupported body fields, sort keys and filters. Use stable sorting with an ID tie-break, zero-based pages, default 20 and maximum 100. Scope before counting, sorting and joining.

| Method and path relative to /api/v1 | Proposed authority and behavior | Phase |
| --- | --- | --- |
| GET /sales-orders and GET /sales-orders/{id} | SALES_ORDER_READ. Scoped filters for warehouse, customer, status, exact code and created range. | 8.1 |
| POST /sales-orders | SALES_ORDER_CREATE plus SALES_PRICE_WRITE for priced lines. Customer, warehouse, requested date, note, entered lines and price; return 201 and Location. | 8.1 |
| PATCH /sales-orders/{id} | SALES_ORDER_UPDATE and price-write authority where price basis changes. Exact expected version; stable add, edit and remove line operations. Check both warehouses on reassignment. | 8.1 |
| POST /sales-orders/{id}/submit | SALES_ORDER_UPDATE plus UNIT_READ and PRODUCT_READ for snapshot verification. | 8.2 |
| POST /sales-orders/{id}/approve | SALES_ORDER_APPROVE and current operational eligibility; no commercial edits. | 8.2 |
| POST /sales-orders/{id}/cancel | SALES_ORDER_CANCEL and reason. Add existing reservation grants if releasing active rows; check no open issue and zero verified fulfillment. | 8.2, 8.3 |
| GET /sales-orders/{id}/reservations | SALES_ORDER_READ and INVENTORY_RESERVE. Bounded order-owned allocation view; expose handles for authorized warehouse operations. | 8.3 |
| POST /sales-orders/{id}/reservations | SALES_ORDER_READ and INVENTORY_RESERVE. One source line ID, balance ID, positive base amount and required operation UUID. Return the durable operation result with 200 for first or identical replay. | 8.3 |
| POST /sales-orders/{id}/reservations/{reservationId}/release | Same grants. Required operation UUID and server-derived whole-row release of a scoped order-owned allocation. Same 200 semantics. Financial history excluded. [Allocation contract](SALES_RESERVATION_INTEGRATION_DESIGN.md#phase-83-readiness). | 8.3 |
| GET /goods-issues and GET /goods-issues/{id} | GOODS_ISSUE_READ. Scoped warehouse, customer, source order, code, status and created range. Resolve sensitive allocation or movement details only under applicable grants. | 8.4 |
| POST /goods-issues | GOODS_ISSUE_CREATE. Confirmed source order, optional actual issue time, note and entered lines specifying reservation and source-line IDs. Validate order and allocation authority through the approved scoped preselection workflow. Return 201 and Location. | 8.4 |
| PATCH /goods-issues/{id} | GOODS_ISSUE_UPDATE, exact version, owned draft line changes. Source order fixed. Recheck allocation authority for affected lines. | 8.4 |
| POST /goods-issues/{id}/submit | GOODS_ISSUE_UPDATE, catalog reads and applicable allocation grants. Enforce current snapshot and acknowledge exact disclosed packaging differences. | 8.4 |
| POST /goods-issues/{id}/approve | GOODS_ISSUE_APPROVE. Verify current eligibility and preserve the frozen terms. | 8.4 |
| POST /goods-issues/{id}/cancel | GOODS_ISSUE_UPDATE for draft or GOODS_ISSUE_APPROVE for pending/confirmed. Version and reason required; terminal posted documents reject. | 8.4 |
| POST /goods-issues/{id}/post | GOODS_ISSUE_READ, GOODS_ISSUE_COMPLETE, INVENTORY_RESERVE and SALES_ORDER_READ; first posting also uses UNIT_READ/PRODUCT_READ. Strict Idempotency-Key UUID and original integer version. Return 200 on original or identical authorized replay. | 8.5 |
| GET /sales-orders/{id}/fulfillment | SALES_ORDER_READ. Per-line ordered, verified issued and outstanding base quantities with quantity evidence state. Allocation details require INVENTORY_RESERVE, trace requires GOODS_ISSUE_READ, movement IDs require INVENTORY_READ. Trace pages never narrow totals. | 8.6 |

**Implemented inventory:** Ten Sales Order routes and 83 combined business routes in Phase 8.3. One fulfillment route and eight Goods Issue routes remain proposals.

The approved amendment allows WAREHOUSE_STAFF with the required scoped GI creation/update authority to prepare a linked issue from an existing authorized preselected allocation. Exact visibility and preselection mechanics await 8.3/8.4 design review. No general reservation access or mutation grant follows.

Malformed requests, invalid IDs, fractional versions, invalid pagination and unsupported finance selectors return 400. Invalid, missing or revoked sessions return 401. Missing authority and explicit out-of-scope warehouse selectors return 403. Invisible or missing documents and subordinate IDs return 404. Stale version, frozen/state conflict, over-issue, competing claims, unknown or incomplete operational evidence and UUID mismatch return 409. Eligibility and insufficient stock business validation return 422, following the existing Inventory behavior. Use generic conflict responses where another document or operation might be inaccessible.

Sales commercial DTOs expose frozen entered price and approved historical commercial fields only with SALES_PRICE_READ. Price write authority does not imply read or vice versa. Independently authorize cost of goods issued with INVENTORY_COST_READ and applicable document/trace read. Omit unavailable money or financial status fields without altering nonfinancial classification. No gross profit, financial sorts, raw operation records or direct balance mutation routes. [Policy register](SALES_BUSINESS_RULES.md)

## Phase 8.1 request and response contract

- List accepts `warehouseId`, `customerId`, `status`, `code`, `createdFrom`, `createdBefore`, `page`, `size` and `sort`. Sort uses `createdAt`, `code` or `status` with an explicit `asc` or `desc`. Default is `createdAt,desc`. Creation time bounds are inclusive lower and exclusive upper. List returns `content`, `page`, `size` and scoped `totalElements`.
- Create accepts `warehouseId`, `customerId`, optional `requestedDeliveryOn` and `note`, plus optional draft `lines`. A new line requires `productId`, `orderUnitId`, positive entered `quantity` and explicit positive `unitPrice`. Price authorization is independent of document create and applies to every new line. Empty drafts can be prepared without setting a price. Creation returns 201 with Location.
- PATCH requires a nonnegative exact integer `version`. Optional header fields follow the create names. `clearRequestedDeliveryOn` and `clearNote` cannot be combined with setting the same field. Use `lines` entries with an owned `id` to modify existing lines, without an ID to add, and `removeLineIds` to remove unreferenced lines. Header changes and line writes share one version increment. Sales price, unit and product changes require price-write authority. A quantity-only change rejects conversion drift and leaves the old snapshot intact. Changing customer on a priced order also requires price-write authority.
- Detail returns `order` and `lines`, including stable line IDs, entered `quantity`, `baseQuantity`, entered and base unit IDs, direction, factor and conversion identity/version where applicable. `unitPrice` and currency require SALES_ORDER_READ and SALES_PRICE_READ. Unknown or server-owned fields are rejected. Each line-change batch is limited to 200 entries, notes are limited to 2,000 characters and code filters to 60.
- Positive sales price uses up to 14 integer digits and six fractional digits. The stored price is per entered unit. This phase exposes no revenue calculation, invoice total, or Inventory cost. The approved commercial multiplication precision remains 12 fractional digits where later used.
- Task 8 JSON body identifiers, including line ID lists and allocation identifiers, require exact signed 64-bit integers and must be positive. Decimal numeric tokens are rejected before lookup. [Phase 8.7 security audit](SALES_SECURITY_AUTHORIZATION_AUDIT.md)

## Phase 8.2 lifecycle requests

Submit and approve accept only `version`. Cancel accepts `version` and a nonblank `reason` of up to 500 characters. Versions are exact nonnegative signed 64-bit integers. Success returns HTTP 200 and advances the order version once. Sales prices and currency still require document read plus sales price read. All three routes require active scoped warehouse access.

Submit requires SALES_ORDER_UPDATE, UNIT_READ and PRODUCT_READ. It accepts DRAFT and verifies the current snapshot before freezing terms in PENDING_APPROVAL. Approve requires SALES_ORDER_APPROVE, accepts PENDING_APPROVAL and rechecks customer, product, unit and conversion eligibility. It preserves the submitted terms, moves the order to CONFIRMED and creates no reservation.

Cancel requires SALES_ORDER_CANCEL and accepts DRAFT, PENDING_APPROVAL or CONFIRMED. Open linked issues, completed or posted evidence and unreconciled reservations reject cancellation. An otherwise eligible confirmed order releases supported whole reservations using SALES_ORDER_READ and INVENTORY_RESERVE in the same transaction. Inactive customer or product alone does not block cancellation.

Lifecycle commands return 400 for invalid versions or reasons, 401 for invalid authentication, 403 for missing authority, 404 for absent or invisible orders, 409 for stale versions, state, conversion drift or business dependency conflicts, and 422 for operational master-data ineligibility or incomplete draft terms.

## Phase 8.3 allocation requests

All allocation routes require SALES_ORDER_READ, INVENTORY_RESERVE and active authorized order scope. GET reservations accepts optional `salesOrderLineId`, `page` and `size` (default 20, max 100). Results are ordered by reservation ID. The page includes `content`, `page`, `size` and `totalElements`. Rows expose `id`, `salesOrderLineId`, `balanceId`, `warehouseId`, `locationId`, `productId`, nullable `batchId`, `baseQuantity` and `status`.

POST reservations requires one `salesOrderLineId`, `balanceId` and positive `baseQuantity` (14 integer digits and six fractional digits maximum). POST reservations/{reservationId}/release accepts no body and resolves the whole quantity from the owned reservation. Both require a single non-nil UUID in `Idempotency-Key`. They return HTTP 200 with `operationId` and the original `reservation` projection on success or authorized identical replay. They do not accept a document version or release reason. A new mutation requires CONFIRMED. Open linked DRAFT, PENDING_APPROVAL or CONFIRMED issues block first release. No financial fields appear.

Malformed input returns 400, unauthenticated access 401, missing grants 403, missing or foreign resources 404, conflicting UUIDs, state, issue blockers or unsupported evidence 409, and insufficient availability or line capacity 422. An exact authorized retry can replay after the corresponding reservation state or order lifecycle has changed.

## Phase 8.4 Goods Issue routes

Seven Goods Issue routes provide scoped reads, draft writes and lifecycle transitions. The eighth route provides allocator-only preselection at POST /api/v1/sales-orders/{orderId}/reservations/{reservationId}/preselection. The three Phase 8.3 allocation route shapes and grants are preserved. [Goods Issue API](GOODS_ISSUE_API.md)

Phase 8.5 introduces authorized whole-reservation Goods Issue posting with transactional V35 document replay. The posting contract specifies existing permissions, Inventory lock coordination and evidence boundaries. [Goods Issue posting contract](GOODS_ISSUE_POSTING_CONTRACT.md)

Phase 8.6 documents the authorized read-only Sales Order fulfillment, evidence and trace contract. [Sales fulfillment API](API_SALES_FULFILLMENT.md)
