# Authorization matrix

Role assignment grants the permissions listed below. Roles combine by union and warehouse scope is checked separately. A blank cell means the role has no default grant. V15 inserts missing permission codes and gives defaults to newly created system roles. Existing role definitions and grants are preserved.

| Role | Responsibility |
| --- | --- |
| `ADMIN` | System administration and functional permissions, with explicit global warehouse access |
| `WAREHOUSE_MANAGER` | Assigned warehouse operations, warehouse resources and operational approvals |
| `STOREKEEPER` | Assigned warehouse receiving, issuing, transfers and stock operations |
| `WAREHOUSE_STAFF` | Read warehouse data and prepare permitted draft operations in assigned warehouses |
| `ACCOUNTANT` | Read authorized warehouse valuation and financial reporting data |
| `VIEWER` | Read authorized catalog, warehouse and inventory data |

| Permission | ADMIN | WAREHOUSE_MANAGER | STOREKEEPER | WAREHOUSE_STAFF | ACCOUNTANT | VIEWER |
| --- | --- | --- | --- | --- | --- | --- |
| `USER_READ` | ✓ |  |  |  |  |  |
| `USER_CREATE` | ✓ |  |  |  |  |  |
| `USER_UPDATE` | ✓ |  |  |  |  |  |
| `USER_STATUS_MANAGE` | ✓ |  |  |  |  |  |
| `USER_PASSWORD_RESET` | ✓ |  |  |  |  |  |
| `USER_UNLOCK` | ✓ |  |  |  |  |  |
| `USER_ROLE_ASSIGN` | ✓ |  |  |  |  |  |
| `ROLE_READ` | ✓ |  |  |  |  |  |
| `ROLE_MANAGE` | ✓ |  |  |  |  |  |
| `PERMISSION_READ` | ✓ |  |  |  |  |  |
| `WAREHOUSE_ACCESS_MANAGE` | ✓ |  |  |  |  |  |
| `CATEGORY_READ` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `CATEGORY_MANAGE` | ✓ |  |  |  |  |  |
| `UNIT_READ` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `UNIT_MANAGE` | ✓ |  |  |  |  |  |
| `PRODUCT_READ` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `PRODUCT_CREATE` | ✓ |  |  |  |  |  |
| `PRODUCT_UPDATE` | ✓ |  |  |  |  |  |
| `PRODUCT_DELETE` | ✓ |  |  |  |  |  |
| `PRODUCT_COST_UPDATE` | ✓ |  |  |  |  |  |
| `PRODUCT_PRICE_READ` | ✓ |  |  |  |  |  |
| `PRODUCT_PRICE_UPDATE` | ✓ |  |  |  |  |  |
| `SUPPLIER_READ` | ✓ | ✓ |  |  | ✓ |  |
| `SUPPLIER_MANAGE` | ✓ |  |  |  |  |  |
| `CUSTOMER_READ` | ✓ | ✓ |  |  | ✓ |  |
| `CUSTOMER_MANAGE` | ✓ |  |  |  |  |  |
| `WAREHOUSE_READ` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `WAREHOUSE_MANAGE` | ✓ | ✓ |  |  |  |  |
| `LOCATION_READ` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `LOCATION_MANAGE` | ✓ | ✓ |  |  |  |  |
| `BATCH_READ` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `BATCH_MANAGE` | ✓ | ✓ |  |  |  |  |
| `WAREHOUSE_ACCESS_GLOBAL` | ✓ |  |  |  |  |  |
| `INVENTORY_READ` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `INVENTORY_ADJUST` | ✓ | ✓ |  |  |  |  |
| `INVENTORY_RESERVE` | ✓ | ✓ | ✓ |  |  |  |
| `INVENTORY_COST_READ` | ✓ |  |  |  | ✓ |  |
| `PURCHASE_ORDER_READ` | ✓ | ✓ | ✓ |  | ✓ |  |
| `PURCHASE_ORDER_CREATE` | ✓ |  |  |  |  |  |
| `PURCHASE_ORDER_UPDATE` | ✓ |  |  |  |  |  |
| `PURCHASE_ORDER_APPROVE` | ✓ |  |  |  |  |  |
| `PURCHASE_ORDER_CANCEL` | ✓ |  |  |  |  |  |
| `PURCHASE_COST_READ` | ✓ |  |  |  | ✓ |  |
| `PURCHASE_PRICE_WRITE` | ✓ |  |  |  |  |  |
| `SALES_PRICE_READ` | ✓ |  |  |  | ✓ |  |
| `SALES_PRICE_WRITE` | ✓ |  |  |  |  |  |
| `GOODS_RECEIPT_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |  |
| `GOODS_RECEIPT_CREATE` | ✓ | ✓ | ✓ | ✓ |  |  |
| `GOODS_RECEIPT_UPDATE` | ✓ | ✓ | ✓ | ✓ |  |  |
| `GOODS_RECEIPT_APPROVE` | ✓ | ✓ |  |  |  |  |
| `GOODS_RECEIPT_COMPLETE` | ✓ | ✓ | ✓ |  |  |  |
| `SALES_ORDER_READ` | ✓ | ✓ | ✓ |  | ✓ |  |
| `SALES_ORDER_CREATE` | ✓ |  |  |  |  |  |
| `SALES_ORDER_UPDATE` | ✓ |  |  |  |  |  |
| `SALES_ORDER_APPROVE` | ✓ |  |  |  |  |  |
| `SALES_ORDER_CANCEL` | ✓ |  |  |  |  |  |
| `GOODS_ISSUE_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |  |
| `GOODS_ISSUE_CREATE` | ✓ | ✓ | ✓ | ✓ |  |  |
| `GOODS_ISSUE_UPDATE` | ✓ | ✓ | ✓ | ✓ |  |  |
| `GOODS_ISSUE_APPROVE` | ✓ | ✓ |  |  |  |  |
| `GOODS_ISSUE_COMPLETE` | ✓ | ✓ | ✓ |  |  |  |
| `STOCK_TRANSFER_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |  |
| `STOCK_TRANSFER_CREATE` | ✓ | ✓ | ✓ | ✓ |  |  |
| `STOCK_TRANSFER_APPROVE` | ✓ | ✓ |  |  |  |  |
| `STOCK_TRANSFER_COMPLETE` | ✓ | ✓ | ✓ |  |  |  |
| `STOCK_ADJUSTMENT_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |  |
| `STOCK_ADJUSTMENT_CREATE` | ✓ | ✓ | ✓ | ✓ |  |  |
| `STOCK_ADJUSTMENT_APPROVE` | ✓ | ✓ |  |  |  |  |
| `STOCK_ADJUSTMENT_COMPLETE` | ✓ | ✓ |  |  |  |  |
| `STOCK_ADJUSTMENT_COST_WRITE` | ✓ |  |  |  |  |  |
| `STOCKTAKING_READ` | ✓ | ✓ | ✓ | ✓ |  |  |
| `STOCKTAKING_ENTRY` | ✓ | ✓ | ✓ | ✓ |  |  |
| `STOCKTAKING_REVIEW` | ✓ | ✓ |  |  |  |  |
| `STOCKTAKING_CORRECTION_REPLACE` | ✓ | ✓ |  |  |  |  |
| `AUDIT_READ` | ✓ |  |  |  |  |  |
| `REPORT_READ` | ✓ | ✓ |  |  | ✓ |  |

`WAREHOUSE_ACCESS_GLOBAL` explicitly covers all active, undeleted warehouses and is seeded only for `ADMIN`. A warehouse-specific operation still requires its functional permission. The authorization foundation does not define document-state transitions or approval separation. Future services must enforce those business rules alongside this matrix.

V16 adds `USER_PASSWORD_RESET` and `USER_UNLOCK` to `ADMIN` only. The application protects all grants on the ADMIN role. Administrative delegation checks the actor’s effective permissions against both the target and the proposed grants.

V20 seeds `PRODUCT_COST_UPDATE`, `PRODUCT_PRICE_READ` and `PRODUCT_PRICE_UPDATE` for ADMIN only. Reference cost visibility reuses `INVENTORY_COST_READ` and also requires `PRODUCT_READ`. Sale price visibility requires `PRODUCT_PRICE_READ` and `PRODUCT_READ`. Pricing write grants are independent of visibility grants. [Product pricing and route permissions](API_PRODUCT_MANAGEMENT.md)

The integration suite compares every permission and grant above with a freshly migrated PostgreSQL database. Production changes to mutable roles may intentionally differ from these defaults. A warehouse-specific endpoint in a future module must enforce the functional grant and warehouse scope independently.

Barcode list and operational lookup use PRODUCT_READ. Registration, PUT identity verification, retirement and reactivation use PRODUCT_UPDATE. Barcode access is company-wide. [Barcode API](API_BARCODE_MANAGEMENT.md)

Partner reads and writes enforce separate SUPPLIER_READ, SUPPLIER_MANAGE, CUSTOMER_READ and CUSTOMER_MANAGE grants. ADMIN can manage both resources. WAREHOUSE_MANAGER and ACCOUNTANT can read both resources. [Partner API](API_PARTNER_MANAGEMENT.md)

Warehouse administration uses WAREHOUSE_MANAGE and WAREHOUSE_ACCESS_GLOBAL for creation and status transitions. Active metadata edits allow scoped managers, and inactive metadata requires global scope. Warehouse reads require WAREHOUSE_READ and apply assignment visibility in the database unless the caller holds explicit global scope. Task 3 operational scope remains active-only. [Warehouse API](API_WAREHOUSE_MANAGEMENT.md)

Location list and detail use LOCATION_READ and warehouse visibility. Mutations use LOCATION_MANAGE and an active visible parent. Nested detail and mutations verify stored ownership, while the page query applies scope before counting. [Location API](API_LOCATION_MANAGEMENT.md)

The Phase 5.3 endpoint-level review records the existing scoped read/write policy, effective grants and same-bearer revocation guarantees. [Warehouse authorization security report](WAREHOUSE_AUTHORIZATION_SECURITY_REPORT.md)

Inventory balance list, detail and availability require `INVENTORY_READ` and active warehouse scope. Stored ownership controls detail visibility and filter validation. Counts and sums only use scoped balances. All three routes omit financial data regardless of role. [Inventory balance and availability API](API_INVENTORY_BALANCE.md)

Batch metadata list and detail require `BATCH_READ` and a persisted balance in active warehouse scope. Internal registration requires `BATCH_MANAGE` and access to its warehouse context. The standalone pre-registration POST requires BATCH_MANAGE and active authorized warehouse scope. Batch correction remains outside scope. [Batch metadata API](API_BATCH_MANAGEMENT.md)

Internal stock posting requires `GOODS_RECEIPT_COMPLETE` or `GOODS_ISSUE_COMPLETE` and active warehouse scope. New postings use the existing quantity resolver under `UNIT_READ` and `PRODUCT_READ`. The public inventory routes remain quantity or metadata only. [Posting contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

Internal reservation create and release require `INVENTORY_RESERVE` and `SALES_ORDER_READ`. Reservation-backed issue adds `GOODS_ISSUE_COMPLETE`. Reconciliation requires `INVENTORY_READ` and `INVENTORY_RESERVE`. Each operation checks the granted active warehouse and its persisted balance or issue coordinate. Public reservation read and mutation routes remain deferred. [Posting contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

Movement list and detail require `INVENTORY_READ` and active warehouse scope. The corresponding source document read grant controls source and posting-key projection and lookup. Reservation-backed issue trace additionally requires sales-order read and reservation permission. The movement routes omit all monetary fields, including for callers with `INVENTORY_COST_READ`. [Stock movement API](API_STOCK_MOVEMENT.md)

Valuation list and internal financial reconciliation require effective `INVENTORY_READ` and `INVENTORY_COST_READ` plus active warehouse scope. ADMIN and ACCOUNTANT retain their existing financial grants. Only ADMIN has seeded global warehouse scope. Catalog sale-price permission remains independent. [Inventory valuation API](API_INVENTORY_VALUATION.md)

Phase 6.6 acceptance passed. Authenticated run `P66-95F0A810E685` confirmed effective administrator grants and inactive warehouse denial. Isolated PostgreSQL verified warehouse isolation and denial when the caller lacked cost access. [Phase 6.6 acceptance](TASK6_IMPLEMENTATION_REPORT.md#phase-66-inventory-valuation-and-costing)

Phase 6.7 reran the permission registry, exact route inventory, same-bearer scope and role changes, and populated financial authorization cases with the existing six roles and 67 permissions. [Audit coverage](INVENTORY_SECURITY_CONCURRENCY_AUDIT.md#regression-coverage)

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).

Phase 7.1 purchase order reads and writes require the matching document permission and active warehouse scope. `PURCHASE_COST_READ` controls the currency and unit-price projection. `PURCHASE_PRICE_WRITE` also covers changes to the purchase unit, product, or conversion basis that can alter the effective acquisition cost. Purchasing finance grants are independent of product pricing and Inventory valuation grants. [Purchase order API contract](TASK7_IMPLEMENTATION_REPORT.md#implemented-contract)

Phase 7.2 submission uses `PURCHASE_ORDER_UPDATE` and the catalog resolver's existing `UNIT_READ` and `PRODUCT_READ`. Approval uses `PURCHASE_ORDER_APPROVE` and cancellation uses `PURCHASE_ORDER_CANCEL`. Active warehouse scope applies to all three. These grants permit the transition only. The usual PO read and purchasing cost grants control financial fields in the response. [Lifecycle API](TASK7_IMPLEMENTATION_REPORT.md#api-and-lifecycle)

Phase 7.3 receipt create, read and update use the matching GOODS_RECEIPT document authority. Submission uses GOODS_RECEIPT_UPDATE, approval uses GOODS_RECEIPT_APPROVE, and cancellation uses UPDATE for draft or APPROVE for pending/confirmed. Effective active warehouse scope applies throughout. Purchasing finance read remains independent of receipt operations and Inventory valuation. [Goods Receipt API](API_GOODS_RECEIPT.md)

Phase 7.4 posting and replay require both GOODS_RECEIPT_READ and GOODS_RECEIPT_COMPLETE and active warehouse scope. New posting adds the resolver's existing UNIT_READ and PRODUCT_READ requirements. Financial projections require PURCHASE_COST_READ. Original PO fulfillment in the response requires PURCHASE_ORDER_READ. No permission or role grant was added. [Posting API](API_GOODS_RECEIPT.md)

Phase 7.5 fulfillment requires PURCHASE_ORDER_READ and active warehouse scope. GOODS_RECEIPT_READ adds receipt trace and permits a receiptId trace selector. INVENTORY_READ independently governs movement identity within that trace. PURCHASE_COST_READ adds historical value and separate financial evidence status. Financial-only discrepancies cannot change the nonfinancial projection. [Fulfillment API](API_PURCHASE_FULFILLMENT.md)

The Phase 7.6 audit checks both the default-grant registry and route-level effective authorization with isolated PostgreSQL. [Purchasing security audit](PURCHASING_SECURITY_AUDIT_REPORT.md)

Phase 8.1 adds SALES_PRICE_READ to ADMIN and ACCOUNTANT, and SALES_PRICE_WRITE to ADMIN. Sales order reads and drafts use existing sales document grants and active warehouse scope. Commercial changes require sales price write even when made through unit or product changes, while sales price read is separately required for the financial projection. [Sales Order contract](SALES_API_DESIGN.md#phase-81-request-and-response-contract)

Phase 8.2 uses SALES_ORDER_UPDATE plus UNIT_READ and PRODUCT_READ for submission, SALES_ORDER_APPROVE for approval and SALES_ORDER_CANCEL for cancellation. Supported cancellation releases additionally require SALES_ORDER_READ and INVENTORY_RESERVE. Lifecycle responses keep document and price visibility independent. Existing role grants are unchanged. [Sales lifecycle contract](SALES_API_DESIGN.md#phase-82-lifecycle-requests)

Phase 8.3 allocation listing, creation, release and replay require SALES_ORDER_READ plus INVENTORY_RESERVE in the current active order warehouse. The intersection of default grants is ADMIN, WAREHOUSE_MANAGER and STOREKEEPER. Responses have no financial fields. Existing role grants are unchanged. [Allocation API](SALES_API_DESIGN.md#phase-83-allocation-requests)

Phase 7.8 retains these grants and records the complete release route inventory and persistent verification boundary. [Task 7 acceptance](TASK7_FINAL_ACCEPTANCE_REPORT.md)

## Phase 8.4 Goods Issue authorization

Goods Issue scope is based on the active fulfillment warehouse. READ, CREATE, UPDATE and APPROVE independently guard operations. Submit requires UPDATE, UNIT_READ and PRODUCT_READ. DRAFT cancellation requires UPDATE. Pending or confirmed cancellation requires APPROVE. The handoff requires SALES_ORDER_READ and INVENTORY_RESERVE, recipient eligibility and active warehouse scope. Redemption rechecks issuer session and allocator authority as well as the recipient's current operation grant and scope. No new permissions or role grants were added. Goods Issue projections exclude financial data for every role. [Route and credential contract](GOODS_ISSUE_API.md)

Phase 8.5 introduces authorized whole-reservation Goods Issue posting with transactional V35 document replay. The posting contract specifies existing permissions, Inventory lock coordination and evidence boundaries. [Goods Issue posting contract](GOODS_ISSUE_POSTING_CONTRACT.md)

Phase 8.6 documents the authorized read-only Sales Order fulfillment, evidence and trace contract. [Sales fulfillment API](API_SALES_FULFILLMENT.md)

Phase 8.7 verifies the existing default grants and independent warehouse scope for all 20 Task 8 endpoints. The route matrix distinguishes the grants for initial posting, exact replay, credential issuance and redemption, and each fulfillment projection. [Task 8 security audit](SALES_SECURITY_AUTHORIZATION_AUDIT.md)

Phase 8.9 consolidates the capability checks for all six system roles. The integrated journey exercises a scoped Warehouse Manager, an unassigned Storekeeper and an administrator. Sales price and Inventory cost projection remain independently authorized. [Final acceptance](TASK8_FINAL_ACCEPTANCE_REPORT.md)

## Phase 9.1 Stock Transfer drafts

List and detail require STOCK_TRANSFER_READ. Create and draft PATCH require STOCK_TRANSFER_CREATE, plus UNIT_READ and PRODUCT_READ when resolving new or replacement lines. All four routes require active scope over both stored or requested warehouses. Global warehouse access still requires both warehouses to be active. A mutation caller with CREATE and without READ receives only the ID, status and version. Existing role grants are reused. [Transfer draft contract](STOCK_TRANSFER_ADJUSTMENT_API.md)

Phase 9.2 submission requires STOCK_TRANSFER_CREATE. Approval requires STOCK_TRANSFER_APPROVE and a checker different from both the creator and submitter, including for ADMIN. Both require UNIT_READ and PRODUCT_READ to revalidate line snapshots. Cancellation requires CREATE for DRAFT or APPROVE for PENDING_APPROVAL and CONFIRMED, plus a reason. All three routes require both active warehouse scopes, and mutation details require READ. [Lifecycle contract](STOCK_TRANSFER_ADJUSTMENT_API.md)

Phase 9.3 first posting requires STOCK_TRANSFER_COMPLETE, UNIT_READ and PRODUCT_READ and both active warehouse scopes. Exact replay requires current COMPLETE and both scopes and returns an operational receipt. Inventory movement source projection and reference filters additionally require STOCK_TRANSFER_READ and both active scopes. The local movement leg remains accessible under its existing Inventory read grant and warehouse scope. [Posting contract](STOCK_TRANSFER_ADJUSTMENT_API.md)

## Phase 9.7 Task 9 route audit

The stock transfer and adjustment route families share the following matrix. Every row requires an authenticated session and active scope over the document's single adjustment warehouse or both transfer warehouses. ADMIN uses the existing global grant over active warehouses.

| Route in each family | Eligible seeded roles | Additional conditions |
| --- | --- | --- |
| GET collection and GET detail | ADMIN, WAREHOUSE_MANAGER, STOREKEEPER, WAREHOUSE_STAFF, ACCOUNTANT | Document READ. Collection applies scope before counts and pagination. |
| POST collection, PATCH detail and POST submit | ADMIN, WAREHOUSE_MANAGER, STOREKEEPER, WAREHOUSE_STAFF | Document CREATE. UNIT_READ and PRODUCT_READ for line resolution and submission. |
| POST approve | ADMIN, WAREHOUSE_MANAGER | Document APPROVE, UNIT_READ and PRODUCT_READ. Approver differs from both creator and submitter. |
| POST cancel | ADMIN, WAREHOUSE_MANAGER, STOREKEEPER, WAREHOUSE_STAFF in DRAFT. ADMIN and WAREHOUSE_MANAGER in PENDING_APPROVAL or CONFIRMED. | CREATE for DRAFT, APPROVE otherwise. Exact version and cancellation reason. |
| POST transfer posting | ADMIN, WAREHOUSE_MANAGER, STOREKEEPER | Transfer COMPLETE. First posting also requires UNIT_READ, PRODUCT_READ and CONFIRMED. |
| POST adjustment posting | ADMIN, WAREHOUSE_MANAGER | Adjustment COMPLETE. First posting also requires UNIT_READ, PRODUCT_READ and CONFIRMED. |
| GET reconciliation | ADMIN, WAREHOUSE_MANAGER, STOREKEEPER, WAREHOUSE_STAFF, ACCOUNTANT | Document READ and INVENTORY_READ. Monetary evidence also requires INVENTORY_COST_READ. |

ADMIN alone may add, alter or remove a priced adjustment increase, submit or approve a document containing one, or execute its first posting. Exact replay requires current COMPLETE and active scope and returns an operational receipt. VIEWER can read local Inventory movements with INVENTORY_READ and active movement scope. Source identities and source filters require the corresponding document READ and applicable document scope. An adjustment reference additionally requires its movement and document to belong to the same warehouse. ADMIN and ACCOUNTANT may see authorized adjustment costs and reconciliation monetary evidence within scope. [API contract](STOCK_TRANSFER_ADJUSTMENT_API.md)

Final Task 9 acceptance retains this matrix. Posting rechecks live authority after late UUID waits. Purchasing uses current grants for receipt projection, and Sales reservation admission rechecks SALES_ORDER_READ and INVENTORY_RESERVE after waiting for the source. The integrated regression covers a scoped Warehouse Manager's redacted adjustment reconciliation, allowed exact adjustment replay, and denied one-sided transfer replay. [Final acceptance evidence](TASK9_FINAL_ACCEPTANCE_REPORT.md)

### Stocktaking

V41 adds STOCKTAKING_READ, STOCKTAKING_ENTRY, and STOCKTAKING_REVIEW. Every route checks READ and active warehouse scope. ENTRY adds permission to open windows and submit observations. REVIEW permits session creation, reasoned scope extension, and explicit expected-quantity views. The default detail is blind, including for ADMIN. Out-of-scope session IDs return the missing-session response. Stocktaking does not grant adjustment or Inventory cost permissions. [Stocktaking API](STOCKTAKING_API_DESIGN.md)

Phase 10.2 adds STOCKTAKING_CORRECTION_REPLACE for ADMIN and WAREHOUSE_MANAGER. Independent review applies to all roles. Draft generation and replay require current count READ and REVIEW plus adjustment READ and CREATE in the active warehouse. Replacement additionally requires the replacement grant. Existing ADMIN cost-write restrictions apply to increases. [Stocktaking API](STOCKTAKING_API_DESIGN.md)

### Investigation and operational audit

Count investigation requires STOCKTAKING_READ and active warehouse scope. STOCKTAKING_REVIEW permits explicit expected amounts and variance. STOCK_ADJUSTMENT_READ adds correction provenance, and INVENTORY_READ adds links to authorized economic evidence. Scope and artifact ownership govern all references and pagination cursors.

Operational audit requires AUDIT_READ plus the corresponding entity read grant and every active warehouse scope. The audit query returns only allowlisted metadata and resolves ownership from entity rows. [Operational audit API](OPERATIONAL_AUDIT_API.md)

The final Task 10 suite uses the existing count, adjustment, Inventory, warehouse, and audit grants. It exercises blind count entry, independent review, correction and posting replay, and only exposes authorized investigation and audit projections. [Task 10 acceptance](TASK10_FINAL_ACCEPTANCE_REPORT.md)

### Inventory reports

Phase 11.1 requires REPORT_READ and INVENTORY_READ for all three reporting routes. Inventory valuation and opt-in ledger amounts additionally require INVENTORY_COST_READ. Existing source read gates apply to document references and source-derived values. Purchase values additionally require PURCHASE_COST_READ. Transfer facts require STOCK_TRANSFER_READ and both active warehouse scopes. Explicit dimension selectors require their corresponding read grants. Roles and permissions remain unchanged. [Reporting API](REPORTING_API_DESIGN.md)

### Phase 11.2 order reporting

| Projection | Required effective permissions in addition to active order-warehouse scope |
| --- | --- |
| Purchasing | `REPORT_READ`, `PURCHASE_ORDER_READ` |
| Sales | `REPORT_READ`, `SALES_ORDER_READ` |
| Selectors and line rows | `WAREHOUSE_READ` for an explicit warehouse, `SUPPLIER_READ` or `CUSTOMER_READ` for partner selection/grouping, `PRODUCT_READ` for product selection or line rows |
| Verified posting-date filter | `GOODS_RECEIPT_READ` or `GOODS_ISSUE_READ` as applicable |
| Purchase commercial and receipt acquisition | `PURCHASE_COST_READ`; receipt acquisition also requires `GOODS_RECEIPT_READ` |
| Sales commercial and issue valuation | `SALES_PRICE_READ` for commercial. Issue valuation requires `GOODS_ISSUE_READ`, `INVENTORY_READ`, and `INVENTORY_COST_READ`. |

The reports expose no source document or reservation IDs. Warehouse admission precedes filtering and aggregation. Existing operational trace grants remain in effect and the seeded registry is unchanged.

### Phase 11.3 operational reporting

All routes require current `REPORT_READ` and active warehouse scope. An explicit `warehouseId` also requires `WAREHOUSE_READ`.

| Projection | Additional effective permissions |
| --- | --- |
| Warehouse distribution | `WAREHOUSE_READ` and `INVENTORY_READ`. Location counts require `LOCATION_READ`; product filtering and product rows require `PRODUCT_READ`. |
| Batch expiry | `BATCH_READ` and `INVENTORY_READ`. Explicit product selection requires `PRODUCT_READ`. |
| Blind stocktaking progress | `STOCKTAKING_READ`. Expected quantities, reviewer freshness and variance fields, prior attempts, and correction-derived indicators are omitted by default. |
| Variance and correction status | `STOCKTAKING_REVIEW` for either opt-in. `STOCK_ADJUSTMENT_READ` also applies to correction reporting. Existing Investigation and Inventory reconciliation routes retain their independent link and financial gates. |

No permission definitions or seeded grants were added.

### Phase 11.4 dashboard

| Section or field | Effective authorization in addition to `REPORT_READ` and active warehouse scope |
| --- | --- |
| Inventory and expiry | `INVENTORY_READ` for stock counts and movement trends, `WAREHOUSE_READ` for active warehouse count or explicit warehouse selection, `BATCH_READ` for expiry |
| Exact valuation and value-change trends | `INVENTORY_COST_READ` and opt-in. Trend value follows the detailed Inventory movement source grants, including `PURCHASE_COST_READ` for purchasing evidence. |
| Purchasing and sales | `PURCHASE_ORDER_READ` or `SALES_ORDER_READ` respectively. Posted receipt or issue counts and completed-date metrics additionally require `GOODS_RECEIPT_READ` or `GOODS_ISSUE_READ` respectively. |
| Operational queues | `STOCK_TRANSFER_READ` plus both active warehouse scopes for Transfers; `STOCK_ADJUSTMENT_READ` for Adjustments; `STOCKTAKING_READ` for blind progress. Opt-in correction counts also require `STOCKTAKING_REVIEW` and `STOCK_ADJUSTMENT_READ`. |

Scope filters are applied to source populations before aggregation. An explicit inaccessible warehouse is denied. Blind progress has no expected, compared, stale, variance or correction-linked fields. The dashboard adds no permissions or role grants.

### Phase 11.5 CSV exports

`GET /api/v1/reports/exports/{report}` requires the same current `REPORT_READ`, domain grants, selectors, active warehouse scope and financial or reviewer gates as its detailed JSON report. The allowlist covers the eight flat reporting projections. Both-end transfer scope applies before movement rows enter sort, pagination or export. A blind count export omits expected quantities, review status, variance, recount references, and correction fields unless explicitly authorized. Order and movement monetary column groups require admitted financial fields. Fixed filenames, denied responses, and empty CSV metadata carry no restricted source or warehouse facts. The registry and default role grants are unchanged.

### Phase 11.6 route audit

The six-role HTTP matrix uses active warehouse assignments for scoped accounts and global active scope for ADMIN. Each CSV variant follows the matching detailed projection's default-role outcome.

| JSON route or CSV variant | ADMIN | WAREHOUSE_MANAGER | STOREKEEPER | WAREHOUSE_STAFF | ACCOUNTANT | VIEWER |
| --- | --- | --- | --- | --- | --- | --- |
| Inventory quantities and movements | Admit | Admit | Deny | Deny | Admit | Deny |
| Inventory valuations | Admit | Deny | Deny | Deny | Admit | Deny |
| Purchasing and Sales | Admit | Admit | Deny | Deny | Admit | Deny |
| Warehouses and batches | Admit | Admit | Deny | Deny | Admit | Deny |
| Stocktaking | Admit | Admit | Deny | Deny | Deny | Deny |
| Dashboard | Authorized sections | Authorized sections | Deny | Deny | Authorized sections | Deny |

Admitted rows still require the selector and projection grants documented above. Partial-grant tests cover receipt and issue date evidence, partner selectors, independent financial projections, blind count exports and the reviewer boundary. Current grants and warehouse assignments are re-evaluated on new requests. [Reporting security audit](REPORTING_SECURITY_AUDIT.md)
### Phase 11.8 release acceptance

The integrated isolated journey confirms independent reviewer variance, blind CSV omission and same-snapshot report reads. A one-warehouse caller cannot include a cross-warehouse transfer leg in Dashboard trends or select its foreign destination. The six-role and partial-grant audit remains the source for route admissions and revocation coverage. [Final acceptance](TASK11_FINAL_ACCEPTANCE_REPORT.md)

### Browser session transport

Phase 12.1 adds browser login, refresh, CSRF and revocation transport. Those handlers reuse the existing authority and session checks. Browser logout-all and password change require the access bearer and a current refresh cookie from its session family. Business endpoints still accept bearer credentials, evaluate live grants and enforce active warehouse scope. Cookie-only requests receive no business authorization. [Browser authentication contract](API_AUTHENTICATION.md#phase-121-browser-adapter).
