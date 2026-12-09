# Frontend API coverage

Through final Phase 12.12, **134/134 business endpoints and 14/14 administration endpoints are integrated**. The six original authentication operations retain the accepted browser-adapter mapping. Source reconciliation confirms 160 unique current handlers including the six browser adapters. This is integration coverage, not a claim of 160 independent UI end-to-end tests. See [final acceptance](TASK12_FINAL_ACCEPTANCE_REPORT.md) for new production-build journeys and inherited evidence.

The baseline matrix covers all 154 v1 handlers across 33 controllers, including 134 business, 14 administration and six authentication handlers. Phase 12.1 adds six browser authentication handlers below, bringing the total to 160. Each row is one HTTP method and path. The heading supplies the screen and the scope and validation underneath apply to each row in that group. All paths below start with `/api/v1`. The backend applies effective grants and stored ownership on every request.

GET collections use documented filter/sort allowlists and the endpoint's page or cursor contract. Detail routes bind positive int64 IDs and check parent ownership. Writes apply each request DTO's constraints, exact decimal and int64 rules, and backend lifecycle checks. Financial inputs and projections have independent gates. See the [authorization matrix](../../backend/docs/AUTHORIZATION_MATRIX.md), [API standards](../../backend/docs/API_STANDARDS.md), [business rules](../../backend/docs/BUSINESS_RULES.md), [Postman collections](../../backend/postman/README.md) and the linked domain contracts.

## Account and session

**Scope** Session. **Validation and projection** Credentials and token format per auth contract. Validate safe return URL, clear session on password change.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `POST /auth/login` | Sign in | Public, rate-limited |
| `POST /auth/refresh` | Renew session | Public, rate-limited |
| `POST /auth/logout` | Sign out current session | Authenticated session |
| `POST /auth/logout-all` | Revoke all sessions | Authenticated session |
| `GET /auth/me` | Load current identity and grants | Authenticated session |
| `POST /auth/change-password` | Change password | Authenticated session |

## Browser account and session

**Scope** Current browser session. **Validation** Exact origin, Fetch Metadata and nonce on cookie mutations. Legacy /auth/me supplies current identity. See the [browser contract](../../backend/docs/API_AUTHENTICATION.md#phase-121-browser-adapter).

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /auth/browser/csrf` | Bootstrap browser CSRF proof | Same-origin fetch |
| `POST /auth/browser/login` | Sign in and replace browser session | CSRF proof and credentials |
| `POST /auth/browser/refresh` | Restore or renew | CSRF proof and refresh cookie |
| `POST /auth/browser/logout` | Revoke current family | CSRF proof, cookie identifies family |
| `POST /auth/browser/logout-all` | Revoke all account sessions | CSRF proof, bearer and matching cookie |
| `POST /auth/browser/change-password` | Change password and revoke sessions | CSRF proof, bearer and matching cookie |

## Categories

**Scope** Company. **Validation and projection** Code, parent eligibility, no cycles, status dependencies.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /categories` | Browse categories | CATEGORY_READ |
| `GET /categories/{id}` | Open detail | CATEGORY_READ |
| `GET /categories/tree` | Browse active tree | CATEGORY_READ |
| `POST /categories` | Create categories record | CATEGORY_MANAGE |
| `PUT /categories/{id}` | Update record | CATEGORY_MANAGE |
| `PATCH /categories/{id}/status` | Change status | CATEGORY_MANAGE |

## Units and conversions

**Scope** Company. **Validation and projection** Unit codes, valid distinct conversion pair and exact positive factor; quantity resolver uses the documented product/unit context. Product-scoped reads and quantity preview add PRODUCT_READ. Product-scoped writes add PRODUCT_UPDATE.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /units` | Browse units | UNIT_READ |
| `GET /units/{id}` | Open detail | UNIT_READ |
| `POST /units` | Create units record | UNIT_MANAGE |
| `PUT /units/{id}` | Update record | UNIT_MANAGE |
| `PATCH /units/{id}/status` | Change status | UNIT_MANAGE |
| `GET /unit-conversions` | Browse unit conversions | UNIT_READ |
| `GET /unit-conversions/{id}` | Open detail | UNIT_READ |
| `POST /unit-conversions` | Create unit conversions record | UNIT_MANAGE |
| `PUT /unit-conversions/{id}` | Update record | UNIT_MANAGE |
| `PATCH /unit-conversions/{id}/status` | Change status | UNIT_MANAGE |
| `GET /unit-conversions/quantity` | Preview conversion | UNIT_READ |

## Products

**Scope** Company. **Validation and projection** SKU, references, lifecycle and units. Cost read INVENTORY_COST_READ, write PRODUCT_COST_UPDATE. Sale price read PRODUCT_PRICE_READ, write PRODUCT_PRICE_UPDATE.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /products` | Browse products | PRODUCT_READ |
| `GET /products/{id}` | Open detail | PRODUCT_READ |
| `GET /products/sku/{sku}` | Lookup by SKU | PRODUCT_READ |
| `POST /products` | Create products record | PRODUCT_CREATE |
| `PUT /products/{id}` | Update record | PRODUCT_UPDATE |
| `PATCH /products/{id}/status` | Change status | PRODUCT_DELETE to deactivate / PRODUCT_UPDATE to reactivate |

## Products / Barcodes

**Scope** Company. **Validation and projection** Preserve literal digits and leading zeros. Validate uniqueness, unit ownership and immutable identity on PUT.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /products/{productId}/barcodes` | Browse barcodes | PRODUCT_READ |
| `POST /products/{productId}/barcodes` | Create barcodes record | PRODUCT_UPDATE |
| `PUT /products/{productId}/barcodes/{barcodeId}` | Update record | PRODUCT_UPDATE |
| `PATCH /products/{productId}/barcodes/{barcodeId}/status` | Change status | PRODUCT_UPDATE |
| `GET /products/barcode` | Lookup by barcode | PRODUCT_READ |

## Suppliers

**Scope** Company. **Validation and projection** Code, contact limits, status and reference eligibility.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /suppliers` | Browse suppliers | SUPPLIER_READ |
| `GET /suppliers/{id}` | Open detail | SUPPLIER_READ |
| `POST /suppliers` | Create suppliers record | SUPPLIER_MANAGE |
| `PUT /suppliers/{id}` | Update record | SUPPLIER_MANAGE |
| `PATCH /suppliers/{id}/status` | Change status | SUPPLIER_MANAGE |

## Customers

**Scope** Company. **Validation and projection** Code, contact limits, status and reference eligibility.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /customers` | Browse customers | CUSTOMER_READ |
| `GET /customers/{id}` | Open detail | CUSTOMER_READ |
| `POST /customers` | Create customers record | CUSTOMER_MANAGE |
| `PUT /customers/{id}` | Update record | CUSTOMER_MANAGE |
| `PATCH /customers/{id}/status` | Change status | CUSTOMER_MANAGE |

## Warehouses and scope selector

**Scope** Warehouse visibility. **Validation and projection** Code and lifecycle constraints; picker uses active warehouses only.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /warehouses` | Browse warehouses | WAREHOUSE_READ |
| `GET /warehouses/{id}` | Open detail | WAREHOUSE_READ |
| `POST /warehouses` | Create warehouses record | WAREHOUSE_MANAGE + WAREHOUSE_ACCESS_GLOBAL |
| `PUT /warehouses/{id}` | Update record | WAREHOUSE_MANAGE (global for inactive) |
| `PATCH /warehouses/{id}/status` | Change status | WAREHOUSE_MANAGE + WAREHOUSE_ACCESS_GLOBAL |

## Warehouse / Locations

**Scope** Parent warehouse. **Validation and projection** Bind nested ID to stored parent; active parent for writes; check location lifecycle.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /warehouses/{warehouseId}/locations` | Browse locations | LOCATION_READ |
| `GET /warehouses/{warehouseId}/locations/{locationId}` | Open detail | LOCATION_READ |
| `POST /warehouses/{warehouseId}/locations` | Create locations record | LOCATION_MANAGE |
| `PUT /warehouses/{warehouseId}/locations/{locationId}` | Update record | LOCATION_MANAGE |
| `PATCH /warehouses/{warehouseId}/locations/{locationId}/status` | Change status | LOCATION_MANAGE |

## Inventory / Balances, availability and batches

**Scope** Active. **Validation and projection** Validate authorized warehouse and coordinate selectors; batch requires persisted scoped balance. Quantity/metadata only.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /inventory/balances` | Browse balances | INVENTORY_READ |
| `GET /inventory/balances/{id}` | Open detail | INVENTORY_READ |
| `GET /inventory/availability` | Browse availability | INVENTORY_READ |
| `GET /inventory/batches` | Browse batches | BATCH_READ |
| `GET /inventory/batches/{id}` | Open detail | BATCH_READ |

## Inventory / Register batch

**Scope** Active. **Validation and projection** Eligible batch-tracked product and warehouse context, batch code and dates. Creates metadata only.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `POST /inventory/batches` | Create batches record | BATCH_MANAGE |

## Inventory / Movement ledger

**Scope** Active. **Validation and projection** Allowlisted filters and source permissions. Transfer source requires both scopes; reservation trace adds SALES_ORDER_READ and INVENTORY_RESERVE. No money.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /inventory/movements` | Browse movements | INVENTORY_READ |
| `GET /inventory/movements/{id}` | Open detail | INVENTORY_READ |

## Inventory / Valuation

**Scope** Active. **Validation and projection** Validate report filters, currency and valuation grain; distinguish missing or discrepant evidence.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /inventory/valuations` | Browse valuations | INVENTORY_READ + INVENTORY_COST_READ |

## Purchasing / Purchase orders

**Scope** Active. **Validation and projection** Version and eligible lifecycle; freeze conversions; commercial edits require PURCHASE_PRICE_WRITE and visibility requires PURCHASE_COST_READ. Receipt trace requires GOODS_RECEIPT_READ and movement IDs INVENTORY_READ.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /purchase-orders` | Browse purchase orders | PURCHASE_ORDER_READ |
| `GET /purchase-orders/{id}` | Open detail | PURCHASE_ORDER_READ |
| `GET /purchase-orders/{id}/fulfillment` | Inspect fulfillment | PURCHASE_ORDER_READ |
| `POST /purchase-orders` | Create purchase orders record | PURCHASE_ORDER_CREATE |
| `PATCH /purchase-orders/{id}` | Edit draft | PURCHASE_ORDER_UPDATE |
| `POST /purchase-orders/{id}/submit` | Submit | PURCHASE_ORDER_UPDATE + UNIT_READ + PRODUCT_READ |
| `POST /purchase-orders/{id}/approve` | Approve | PURCHASE_ORDER_APPROVE |
| `POST /purchase-orders/{id}/cancel` | Cancel | PURCHASE_ORDER_CANCEL |

## Receiving / Goods receipts

**Scope** Active. **Validation and projection** Bind linked PO and line quantities and coordinates; enforce version and transition. Confirm posting, retain exact replay key. PURCHASE_COST_READ gates value.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /goods-receipts` | Browse goods receipts | GOODS_RECEIPT_READ |
| `GET /goods-receipts/{id}` | Open detail | GOODS_RECEIPT_READ |
| `POST /goods-receipts` | Create goods receipts record | GOODS_RECEIPT_CREATE |
| `PATCH /goods-receipts/{id}` | Edit draft | GOODS_RECEIPT_UPDATE |
| `POST /goods-receipts/{id}/submit` | Submit | GOODS_RECEIPT_UPDATE + UNIT_READ + PRODUCT_READ |
| `POST /goods-receipts/{id}/approve` | Approve | GOODS_RECEIPT_APPROVE |
| `POST /goods-receipts/{id}/cancel` | Cancel | GOODS_RECEIPT_UPDATE in draft / GOODS_RECEIPT_APPROVE otherwise |
| `POST /goods-receipts/{id}/post` | Post or recover exact receipt | GOODS_RECEIPT_READ + GOODS_RECEIPT_COMPLETE (+ UNIT_READ + PRODUCT_READ on first post) |

## Sales / Sales orders

**Scope** Active. **Validation and projection** Validate customer, snapshot quantities, exact version and lifecycle. Commercial changes require SALES_PRICE_WRITE; price visibility requires SALES_PRICE_READ.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /sales-orders` | Browse sales orders | SALES_ORDER_READ |
| `GET /sales-orders/{id}` | Open detail | SALES_ORDER_READ |
| `POST /sales-orders` | Create sales orders record | SALES_ORDER_CREATE |
| `PATCH /sales-orders/{id}` | Edit draft | SALES_ORDER_UPDATE |
| `POST /sales-orders/{id}/submit` | Submit | SALES_ORDER_UPDATE + UNIT_READ + PRODUCT_READ |
| `POST /sales-orders/{id}/approve` | Approve | SALES_ORDER_APPROVE |
| `POST /sales-orders/{id}/cancel` | Cancel | SALES_ORDER_CANCEL (+ SALES_ORDER_READ + INVENTORY_RESERVE for releases) |

## Sales order / Reservations

**Scope** Active order warehouse. **Validation and projection** Bind order line, coordinate and owned reservation, check allocation capacity, exact create/release replay and quantity.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /sales-orders/{id}/reservations` | Browse reservations | SALES_ORDER_READ + INVENTORY_RESERVE |
| `POST /sales-orders/{id}/reservations` | Create reservations record | SALES_ORDER_READ + INVENTORY_RESERVE |
| `POST /sales-orders/{id}/reservations/{reservationId}/release` | Release reservation | SALES_ORDER_READ + INVENTORY_RESERVE |

## Sales order / Fulfillment

**Scope** Active. **Validation and projection** Apply SALES_PRICE_READ, GOODS_ISSUE_READ, INVENTORY_READ, INVENTORY_RESERVE and INVENTORY_COST_READ independently per projection contract.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /sales-orders/{id}/fulfillment` | Inspect fulfillment | SALES_ORDER_READ |

## Shipping / Goods issues

**Scope** Active fulfillment warehouse. **Validation and projection** Check version, source binding, whole-reservation constraints and exact replay. Preselection requires eligible scoped recipient and issuer; keep handoff credential in memory. Issue projections omit money.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /goods-issues` | Browse goods issues | GOODS_ISSUE_READ |
| `GET /goods-issues/{id}` | Open detail | GOODS_ISSUE_READ |
| `POST /goods-issues` | Create goods issues record | GOODS_ISSUE_CREATE |
| `PATCH /goods-issues/{id}` | Edit draft | GOODS_ISSUE_UPDATE |
| `POST /goods-issues/{id}/submit` | Submit | GOODS_ISSUE_UPDATE + UNIT_READ + PRODUCT_READ |
| `POST /goods-issues/{id}/approve` | Approve | GOODS_ISSUE_APPROVE |
| `POST /goods-issues/{id}/cancel` | Cancel | GOODS_ISSUE_UPDATE in draft / GOODS_ISSUE_APPROVE otherwise |
| `POST /sales-orders/{orderId}/reservations/{reservationId}/preselection` | Issue recipient handoff | SALES_ORDER_READ + INVENTORY_RESERVE |
| `POST /goods-issues/{id}/post` | Post or recover exact receipt | GOODS_ISSUE_COMPLETE + SALES_ORDER_READ + INVENTORY_RESERVE (+ UNIT_READ + PRODUCT_READ on first post) |

## Operations / Transfers

**Scope** Both active warehouses. **Validation and projection** Distinct warehouses, eligible locations, exact version, independent checker, reason for cancel, exact replay key. New or changed lines use UNIT_READ and PRODUCT_READ.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /stock-transfers` | Browse stock transfers | STOCK_TRANSFER_READ |
| `GET /stock-transfers/{id}` | Open detail | STOCK_TRANSFER_READ |
| `POST /stock-transfers` | Create stock transfers record | STOCK_TRANSFER_CREATE |
| `PATCH /stock-transfers/{id}` | Edit draft | STOCK_TRANSFER_CREATE |
| `POST /stock-transfers/{id}/submit` | Submit | STOCK_TRANSFER_CREATE + UNIT_READ + PRODUCT_READ |
| `POST /stock-transfers/{id}/approve` | Approve | STOCK_TRANSFER_APPROVE + UNIT_READ + PRODUCT_READ |
| `POST /stock-transfers/{id}/cancel` | Cancel | STOCK_TRANSFER_CREATE in draft / STOCK_TRANSFER_APPROVE otherwise |
| `POST /stock-transfers/{id}/post` | Post or recover exact receipt | STOCK_TRANSFER_COMPLETE (+ UNIT_READ + PRODUCT_READ on first post) |

## Transfer / Reconciliation

**Scope** Both active warehouses. **Validation and projection** Verify document linkage; INVENTORY_COST_READ gates monetary evidence.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /stock-transfers/{id}/reconciliation` | Inspect reconciliation | STOCK_TRANSFER_READ + INVENTORY_READ |

## Operations / Adjustments

**Scope** Active. **Validation and projection** Version, reason and eligible coordinate; independent checker and exact replay. Priced increases require ADMIN cost-write rules. New or changed lines use UNIT_READ and PRODUCT_READ.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /stock-adjustments` | Browse stock adjustments | STOCK_ADJUSTMENT_READ |
| `GET /stock-adjustments/{id}` | Open detail | STOCK_ADJUSTMENT_READ |
| `POST /stock-adjustments` | Create stock adjustments record | STOCK_ADJUSTMENT_CREATE |
| `PATCH /stock-adjustments/{id}` | Edit draft | STOCK_ADJUSTMENT_CREATE |
| `POST /stock-adjustments/{id}/submit` | Submit | STOCK_ADJUSTMENT_CREATE + UNIT_READ + PRODUCT_READ |
| `POST /stock-adjustments/{id}/approve` | Approve | STOCK_ADJUSTMENT_APPROVE + UNIT_READ + PRODUCT_READ |
| `POST /stock-adjustments/{id}/cancel` | Cancel | STOCK_ADJUSTMENT_CREATE in draft / STOCK_ADJUSTMENT_APPROVE otherwise |
| `POST /stock-adjustments/{id}/post` | Post or recover exact receipt | STOCK_ADJUSTMENT_COMPLETE (+ UNIT_READ + PRODUCT_READ on first post) |

## Adjustment / Reconciliation

**Scope** Active. **Validation and projection** Verify document and warehouse linkage; INVENTORY_COST_READ gates monetary evidence.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /stock-adjustments/{id}/reconciliation` | Inspect reconciliation | STOCK_ADJUSTMENT_READ + INVENTORY_READ |

## Stocktaking / Session and coordinates

**Scope** Active. **Validation and projection** Blind default. Exact versions, valid coordinate and attempt, independent reviewer, evidence reference, reasons and correction keys per action.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `POST /stocktaking-sessions` | Create stocktaking sessions record | STOCKTAKING_READ + STOCKTAKING_REVIEW |
| `GET /stocktaking-sessions/{id}` | Open detail | STOCKTAKING_READ (+ REVIEW for explicit expected view) |
| `POST /stocktaking-sessions/{id}/coordinates` | Create coordinates record | STOCKTAKING_READ + STOCKTAKING_REVIEW |
| `POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/open` | Open counting window | STOCKTAKING_READ + STOCKTAKING_ENTRY |
| `POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/observe` | Record observation | STOCKTAKING_READ + STOCKTAKING_ENTRY |
| `POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/review` | Review independently | STOCKTAKING_READ + STOCKTAKING_REVIEW |
| `POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/recount` | Request recount | STOCKTAKING_READ + STOCKTAKING_REVIEW |
| `POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/correction` | Generate adjustment draft | STOCKTAKING_READ + STOCKTAKING_REVIEW + STOCK_ADJUSTMENT_READ + STOCK_ADJUSTMENT_CREATE |
| `POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/replace-correction` | Replace correction draft | STOCKTAKING_READ + STOCKTAKING_REVIEW + STOCKTAKING_CORRECTION_REPLACE + STOCK_ADJUSTMENT_READ + STOCK_ADJUSTMENT_CREATE |
| `POST /stocktaking-sessions/{id}/complete` | Close session | STOCKTAKING_READ + STOCKTAKING_REVIEW |
| `POST /stocktaking-sessions/{id}/cancel` | Cancel | STOCKTAKING_READ + STOCKTAKING_REVIEW |

## Stocktaking / Investigation

**Scope** Active. **Validation and projection** Scoped owned cursor; REVIEW for expected/variance, adjustment read for provenance and inventory read for evidence links.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /stocktaking-sessions/{id}/investigation` | Inspect count evidence | STOCKTAKING_READ |

## Document / Operational audit

**Scope** All active entity warehouses. **Validation and projection** Allowlisted entity type and ID, scoped cursor and safe metadata.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /operational-audit` | Browse operational audit | AUDIT_READ + entity-specific READ |

## Dashboard

**Scope** Authorized active set. **Validation and projection** Require paired trend dates and valid buckets; explicit horizons and guarded opt-ins; omit unavailable sections.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /reports/dashboard` | Read dashboard view | REPORT_READ + section-specific grants |

## Reports / Inventory

**Scope** Active. **Validation and projection** Strict cursor, selectors and date window; preserve evidence and source grants, including both transfer scopes.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /reports/inventory/quantities` | Read quantities view | REPORT_READ + INVENTORY_READ |
| `GET /reports/inventory/valuations` | Read valuations view | REPORT_READ + INVENTORY_READ + INVENTORY_COST_READ |
| `GET /reports/inventory/movements` | Read movements view | REPORT_READ + INVENTORY_READ (+ INVENTORY_COST_READ for financial opt-in) |

## Reports / Purchasing and sales

**Scope** Active. **Validation and projection** Bound date basis, groups, selectors and cursor. Source read for posted-date filters, independent commercial and posting-value gates.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /reports/purchasing` | Read purchasing view | REPORT_READ + PURCHASE_ORDER_READ |
| `GET /reports/sales` | Read sales view | REPORT_READ + SALES_ORDER_READ |

## Reports / Warehouse, batch and count

**Scope** Active. **Validation and projection** Strict selectors and cursor. Expiry horizon 0–366 days. Default blind; reviewer and adjustment grants gate opt-ins.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /reports/warehouses` | Read warehouses view | REPORT_READ + WAREHOUSE_READ + INVENTORY_READ |
| `GET /reports/batches` | Read batches view | REPORT_READ + BATCH_READ + INVENTORY_READ |
| `GET /reports/stocktaking` | Read stocktaking view | REPORT_READ + STOCKTAKING_READ |

## Reports / Export

**Scope** Inherited report scope. **Validation and projection** Allowlisted variants, matching filters without limit/cursor, capped attachment with 413/503 handling.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /reports/exports/{report}` | Download CSV | Same as selected report |

## Administration / Users

**Scope** Company. **Validation and projection** Account DTO rules, delegated grants, protected administrator, exact replacement sets and confirmation.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /users` | Browse users | USER_READ |
| `POST /users` | Create users record | USER_CREATE (+ delegation grants when supplied) |
| `GET /users/{id}` | Open detail | USER_READ |
| `PUT /users/{id}` | Update record | USER_UPDATE |
| `PATCH /users/{id}/status` | Change status | USER_STATUS_MANAGE |
| `PUT /users/{id}/roles` | Update roles | USER_ROLE_ASSIGN |
| `GET /users/{id}/warehouses` | Browse warehouses | USER_READ + WAREHOUSE_ACCESS_MANAGE + WAREHOUSE_ACCESS_GLOBAL |
| `PUT /users/{id}/warehouses` | Update warehouses | WAREHOUSE_ACCESS_MANAGE + WAREHOUSE_ACCESS_GLOBAL |
| `POST /users/{id}/reset-password` | Reset password | USER_PASSWORD_RESET |
| `POST /users/{id}/unlock` | Unlock account | USER_UNLOCK |

## Administration / Roles

**Scope** Company. **Validation and projection** Current grant set, positive IDs, protected ADMIN and subset delegation.

| Endpoint | Action | Permission |
| --- | --- | --- |
| `GET /roles` | Browse roles | ROLE_READ |
| `GET /roles/{id}` | Open detail | ROLE_READ |
| `GET /permissions` | Browse permissions | PERMISSION_READ |
| `PUT /roles/{id}/permissions` | Update permissions | ROLE_MANAGE |

## Boundaries and integration gaps

- Stocktaking sessions expose create and by-ID detail, with authorized reporting and investigation. The count workspace opens from a known ID or an authorized report result. A general session collection and discovery for count-only users require a separately approved contract.
- Supplier returns, customer returns and posted-document reversals remain release conditions for v1.0.0. Inventory has no general direct balance mutation, batch correction or standalone reservation management. Sales reservations operate under a sales order. Keep posted documents immutable.
- Warehouse selector uses current session scope and admitted warehouse data. A user with scoped document access and without WAREHOUSE_READ may lack a complete named selector. Keep admitted implicit lists and backend-authorized deep links available. Any added discovery contract requires approval.
- Dashboard measures, scope-aware drill-downs and evidence status follow the existing KPI dictionary. Dashboards omit unavailable sections and the client must preserve unsupported or discrepant evidence. Capacity, gross profit and inferred cross-unit totals are outside the available contracts.
- CSV uses eight names on one route: inventory-quantities, inventory-valuations, inventory-movements, purchasing, sales, warehouses, batches and stocktaking. Use the same guarded filters as each JSON view. Exports support 10,000 rows and 5 MiB with no partial files, and exclude XLSX and background jobs.
- Browser refresh now uses the dedicated adapter with lossless int64 and decimal transport. See [security design](FRONTEND_SECURITY_DESIGN.md).
- Domain details: [receiving](../../backend/docs/API_GOODS_RECEIPT.md), [sales and allocation](../../backend/docs/SALES_API_DESIGN.md), [issue posting](../../backend/docs/GOODS_ISSUE_POSTING_CONTRACT.md), [transfer and adjustments](../../backend/docs/STOCK_TRANSFER_ADJUSTMENT_API.md), [stocktaking](../../backend/docs/STOCKTAKING_API_DESIGN.md), [audit](../../backend/docs/OPERATIONAL_AUDIT_API.md), [reports](../../backend/docs/REPORTING_API_DESIGN.md), [KPI definitions](../../backend/docs/REPORTING_KPI_DICTIONARY.md).


## Phase 12.2 navigation gates

| Group | Route suffix and effective permission |
| --- | --- |
| Overview | dashboard — REPORT_READ |
| Master data | products and barcodes — PRODUCT_READ. categories — CATEGORY_READ. units — UNIT_READ. suppliers — SUPPLIER_READ. customers — CUSTOMER_READ. |
| Warehouse operations | warehouses — WAREHOUSE_READ. locations — LOCATION_READ. inventory-balances and inventory-movements — INVENTORY_READ. batches — BATCH_READ. |
| Inbound | purchase-orders — PURCHASE_ORDER_READ. goods-receipts — GOODS_RECEIPT_READ. |
| Outbound | sales-orders — SALES_ORDER_READ. goods-issues — GOODS_ISSUE_READ. |
| Inventory control | stock-transfers — STOCK_TRANSFER_READ. stock-adjustments — STOCK_ADJUSTMENT_READ. stocktaking — STOCKTAKING_READ. |
| Management | reports — REPORT_READ. audit — AUDIT_READ. users — USER_READ. roles — ROLE_READ or PERMISSION_READ (role detail still requires ROLE_READ). |

These routes are under /workspace. Report projections, audit entity detail, the permission registry, transfer endpoints, financial projections and each mutation retain their additional API gates. Only the active warehouse list is fetched by these foundations. Dashboard and Reports expose the backend-supported aggregate scope for authorized active warehouses. Locations and operational placeholders prompt for an explicit active warehouse.

## Phase 12.3 catalog implementation

| Screen | Implemented handlers | Count |
| --- | --- | ---: |
| Categories | List, detail, tree, create, edit, activate/deactivate | 6 |
| Units | List, detail, create, edit, activate/deactivate | 5 |
| Unit conversions | List, detail, create, edit factor, retire/reactivate, quantity preview | 6 |
| Products | List, detail, normalized SKU lookup, create, edit, activate/deactivate | 6 |
| Barcodes | Product definitions, register, verify immutable identity, retire/reactivate, exact lookup | 5 |
| Suppliers | List, detail, create, edit, activate/deactivate | 5 |
| Customers | List, detail, create, edit, activate/deactivate | 5 |

All 38 Task 4 handlers are represented. Lists use backend pagination, documented selectors and supported status filters. Product conversions require UNIT_READ and PRODUCT_READ for explicit product scope. Product conversion edits also require UNIT_MANAGE and PRODUCT_UPDATE. Product deactivation checks PRODUCT_DELETE and reactivation checks PRODUCT_UPDATE.

## Phase 12.4 warehouse and inventory coverage

Warehouse list, detail, create, metadata edit and lifecycle use the five warehouse handlers. Nested location list, detail, create, rename and lifecycle use the five location handlers. Inventory balance list/detail, availability, batch list/detail, movement list/detail and valuation map to eight read handlers. Batch registration remains Phase 12.5. No inventory mutation is exposed.

Warehouse administration permits global inactive metadata access. Inventory requires active scope. Valuation requires INVENTORY_READ and INVENTORY_COST_READ. Movement source filters offer only types admitted by the corresponding source read grants. Transfer admission and both-warehouse evidence remain server-enforced.

## Phase 12.5 endpoint coverage

Purchase order list/detail/create/PATCH/submit/approve/cancel and fulfillment cover eight handlers. Goods receipt list/detail/create/PATCH/submit/approve/cancel/post cover eight handlers. The receiving batch registration form covers POST /inventory/batches. The editor also reuses product identification and quantity conversion preview. Existing batch metadata remains available through the inventory module where authorized.

Every read/action applies its corresponding PO or receipt permission. Submit adds the product/unit resolver grants. Receipt cancel uses UPDATE in DRAFT and APPROVE in pending or confirmed states. Receipt post requires READ and COMPLETE, with resolver grants for first posting. Purchasing financial projection requires PURCHASE_COST_READ, and PO commercial inputs require PURCHASE_PRICE_WRITE.

## Phase 12.6 Task 8 endpoint coverage

| Workflow | Handler count |
| --- | ---: |
| Sales orders list/detail/create/PATCH/submit/approve/cancel | 7 |
| Sales order reservations list/create/whole release | 3 |
| Sales order fulfillment | 1 |
| Goods issues list/detail/create/PATCH/submit/approve/cancel/post | 8 |
| Reservation preselection for a recipient | 1 |

All 20 route shapes use the existing backend contract. Order creation and commercial changes require SALES_PRICE_WRITE independently of SALES_PRICE_READ. Allocation/preselection requires SALES_ORDER_READ and INVENTORY_RESERVE. Goods issue preparation uses CREATE/UPDATE and the recipient-bound handoff. Posting requires GOODS_ISSUE_COMPLETE, SALES_ORDER_READ and INVENTORY_RESERVE; first posting adds UNIT_READ and PRODUCT_READ. The GI module itself requires GOODS_ISSUE_READ. No new business endpoints are introduced.

## Phase 12.7 Task 9 coverage

Both /stock-transfers and /stock-adjustments have list, detail, create, PATCH, submit, approve, cancel, post and reconciliation interfaces, covering all 18 handlers. Draft updates and submission use CREATE. Approval uses APPROVE and an independent checker. Cancellation uses CREATE for DRAFT and APPROVE for pending/confirmed. Posting uses COMPLETE, with resolver grants and increase-cost authority for first write. Exact replay retains the existing UUID and original version.

Reconciliation requires document READ and INVENTORY_READ. Financial leg evidence additionally requires INVENTORY_COST_READ. Transfers require both source and destination active scope for every document route. The same warehouse is permitted for a location-to-location transfer.

| Task 9 family | Exact route shapes | Count |
| --- | --- | ---: |
| Stock transfers | GET /stock-transfers; POST /stock-transfers; GET /stock-transfers/{id}; PATCH /stock-transfers/{id}; POST /stock-transfers/{id}/submit; POST /stock-transfers/{id}/approve; POST /stock-transfers/{id}/cancel; POST /stock-transfers/{id}/post; GET /stock-transfers/{id}/reconciliation | 9 |
| Stock adjustments | GET /stock-adjustments; POST /stock-adjustments; GET /stock-adjustments/{id}; PATCH /stock-adjustments/{id}; POST /stock-adjustments/{id}/submit; POST /stock-adjustments/{id}/approve; POST /stock-adjustments/{id}/cancel; POST /stock-adjustments/{id}/post; GET /stock-adjustments/{id}/reconciliation | 9 |

All paths are relative to /api/v1. Authenticated disposable acceptance exercises each handler shape, including filtered cancelled lists, stale PATCH rejection and posting replay mismatch.

## Phase 12.8 Task 10 endpoint coverage

All routes require current authentication, STOCKTAKING_READ and active single-warehouse scope except the independent operational-audit family.

| Endpoint relative to /api/v1 | Interface / additional authority |
| --- | --- |
| POST /stocktaking-sessions | FULL/TARGETED creation; STOCKTAKING_REVIEW |
| GET /stocktaking-sessions/{id} | Blind count sheet, after/limit; showExpected requires REVIEW |
| POST /stocktaking-sessions/{id}/coordinates | Reasoned scope extension; REVIEW |
| POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/open | Five-minute window; ENTRY |
| POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/observe | Explicit nonnegative exact base quantity and evidence; ENTRY |
| POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/review | Independent review; REVIEW |
| POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/recount | Reasoned new attempt; REVIEW |
| POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/correction | UUID-linked adjustment draft; REVIEW + adjustment READ/CREATE |
| POST /stocktaking-sessions/{id}/coordinates/{coordinateId}/replace-correction | Cancelled-draft replacement; correction authority + STOCKTAKING_CORRECTION_REPLACE |
| POST /stocktaking-sessions/{id}/complete | Reviewed coverage and completed nonzero corrections; REVIEW |
| POST /stocktaking-sessions/{id}/cancel | Reasoned closure without active/posted correction; REVIEW |
| GET /stocktaking-sessions/{id}/investigation | Attempt/correction evidence, independent cursors and opt-in expected projection |
| GET /operational-audit | AUDIT_READ + corresponding entity READ + all owning warehouse scopes; metadata-only filtered descending cursor |

Positive correction generation additionally requires ADMIN and STOCK_ADJUSTMENT_COST_WRITE with explicit positiveUnitCost; decreases omit cost. Adjustment approval/posting reuse Phase 12.7 rules. Investigation correction references require adjustment READ; economic links require INVENTORY_READ and financial reconciliation remains separately gated. There is no collection list, general PATCH, submit action or automatic posting for stocktaking. Discovery uses known IDs or authorized audit filters.

## Phase 12.9 Task 11 endpoint coverage

All nine JSON mappings and the CSV export mapping above are implemented: dashboard; inventory quantities, valuations and movements; purchasing; sales; warehouses; batches; stocktaking; and exports/{report}. The export action supports all eight allowlisted names with identical applied projection filters and without cursor/limit. This adds the final 10 business endpoints to the accepted 124, reaching **134/134**.

Dashboard metrics are server facts. Detailed projections preserve evidence, exact decimals and int64 identities; no cross-unit rollups are calculated in the frontend. Explicit warehouse selectors require WAREHOUSE_READ; implicit authorized active scope remains usable otherwise. Financial opt-ins, commercial/source-value independence, reviewer variance and correction permissions follow the actual Task 11 services. Backend scope and permission checks remain authoritative for every JSON page and CSV export. See the Phase 12.9 acceptance record for disposable populated verification and reused owner persistent-read evidence.

## Phase 12.10 administration integration

All 14 administration mappings above are implemented and exercised against disposable PostgreSQL V42: 10 user/account/assignment mappings and four role/permission mappings. The complete baseline reconciles to **134 business + 14 administration + six original authentication = 154**; the six existing browser adapters make **160** current v1 handlers. Five original credential/session operations use their accepted browser equivalents in the SPA, while /auth/me remains direct; legacy JSON refresh transport is not exposed to browser code.

User list supports search/status/role/explicit-warehouse filtering and server pagination. Account creation/rename/status/reset/unlock and full role/warehouse replacements require explicit confirmation and endpoint grants. Role details and permission registry remain independently gated; the registry is usable with PERMISSION_READ alone. Role mutation also retains protected ADMIN, held-role, reserved authority and server delegation checks. Other-account effective permissions are not synthesized. Retained inactive assignments preserve evidence and contribute no operational scope; new inactive assignment is denied. No unsupported administrative operations or optimistic version fields were added. See Phase 12.10 in the implementation report for the full endpoint-by-endpoint verification and limitations.

## Phase 12.11 usability and safety

All 154 baseline handler mappings and six browser adapters remain covered; no backend endpoint was added. Authorized collection/detail APIs now supply debounced, paginated native reference selectors across catalogs, receiving/issuing, allocations, transfer/adjustment coordinates, stocktaking, inventory/report filters and audit actor/document references. Existing fixed-size role/permission registries remain authoritative. Known stocktaking sessions and expert forensic references keep exact-ID/detail/report/audit fallbacks where no suitable authorized discovery contract exists. No general stocktaking list/edit, reservation discovery, role CRUD or administration audit API is invented.

Receipt, issue, transfer and adjustment posting reuse their existing POST contracts and exact replay UUID/version after durable metadata recovery; fresh /auth/me and document GETs are prerequisites to explicit dispatch. Payload-bearing reservation/correction uncertainty is guarded rather than reconstructed. Counts and endpoint categories are unchanged: 134 business + 14 administration + six original authentication = 154, with six additional browser adapters = 160. See the Phase 12.11 audit reports and implementation record.
