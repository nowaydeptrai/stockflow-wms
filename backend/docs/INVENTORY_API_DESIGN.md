# Inventory API design

Phases 6.1, 6.2, 6.5 and 6.6 implement balance, availability, batch metadata, movement and valuation reads. Reservation routes remain proposals. Keep source-document actions and the posting entry point inside the existing modular monolith. [Inventory balance and availability API](API_INVENTORY_BALANCE.md) · [Batch metadata API](API_BATCH_MANAGEMENT.md)

## Query inventory

Authentication for every operation is an existing RS256 bearer session. Reuse `ApiResponse<T>` and stable list metadata DTOs. The paths below are relative to `/api/v1`. Balance and availability use allowlisted parameters, positive IDs, zero-based paging, a default size of 20 and a cap of 100. Future query routes should follow the same conventions. Add the stable row or group key as a tie-breaker. Apply visibility before search, counts, pages and grouping, including projected summaries.

| Method and path | Permission and scope | Request and results | Filters and sort |
| --- | --- | --- | --- |
| GET `/inventory/balances` | `INVENTORY_READ` and active warehouse scope | Balance query → 200 paged quantity DTOs with balance and coordinate IDs, base unit and physical/reserved/available quantities | Product ID or SKU, warehouse, location, batch, physical/available threshold. Default coordinate order with null batch first, then ID. Allow quantity sort. |
| GET `/inventory/balances/{id}` | Same, resolve from persisted warehouse ownership | Path ID → 200 balance quantity DTO | No paging or sort |
| GET `/inventory/availability` | `INVENTORY_READ` and active warehouse scope | Availability query with required product ID → 200 paged product/warehouse totals with base unit | Warehouse, location and batch narrow contributing rows. Group by product and warehouse. Default warehouse ID, optionally physical or available total. Validate nested ownership. |
| GET `/inventory/batches` | `BATCH_READ` and visible warehouse association | Batch query → 200 paged batch metadata DTOs with product, batch identifier and dates | Product, warehouse and exact batch number. Sort by batch number or expiry with ID tie-breaker. Scope via an existing balance, including zero balances, without duplicating batches. Expiry bounds are deferred. |
| GET `/inventory/batches/{id}` | Same, verify qualifying association | Path ID → 200 batch metadata DTO | No paging or sort. Batch definition has no warehouse field. |
| GET `/inventory/reservations` | Proposed `INVENTORY_READ` AND `INVENTORY_RESERVE`, active warehouse scope from balance, plus source visibility when showing source data | Reservation query → 200 paged reservation DTOs with ID, balance coordinate, quantity, status and expiry | Balance/warehouse/product, valid reservation status and expiry range. Default ID, optionally expiry then ID. |
| GET `/inventory/reservations/{id}` | Same as list | Path ID → 200 reservation DTO | No paging or sort |
| GET `/inventory/movements` | `INVENTORY_READ` and warehouse scope | Movement query → 200 paged movement DTOs with identity, coordinate, type, signed quantity and timestamp. Source details respect source grants. | Warehouse/location/product/batch, movement type, direction and bounded timestamp range. Allow source reference and posting-key filters only for callers authorized for those details. Default recorded timestamp descending then ID descending. |
| GET `/inventory/movements/{id}` | Same as list | Path ID → 200 quantity-only movement DTO | No paging or sort |
| GET `/inventory/valuations` | `INVENTORY_READ` AND `INVENTORY_COST_READ`, active warehouse scope | Valuation query → 200 paged warehouse/product DTOs with physical quantity, authoritative value, derived average and currency | Warehouse, product. Fixed warehouse/product order. [Valuation API](API_INVENTORY_VALUATION.md) |

Movement queries are ledger queries over the same append-only records. Reuse a single representation. Expiry and near-expiry can be filter use cases on batch queries once the business date/window is approved. A never-stocked batch is invisible through operational batch reads until there is a legitimate scoped association. Historical inactive products and locations can appear under their authorized warehouse. Policy for inactive warehouses and what historical association qualifies for batch metadata needs separate approval.

For all reads, return 400 for malformed IDs, bounds, enum, sort or paging, 401 for invalid authentication, 403 for missing grants or an unauthorized explicit warehouse selector, and 404 for an absent or hidden resource found by ID through scoped lookup. Validate date ranges, decimal precision and compatible filter combinations. Return empty pages for authorized empty collections. Never signal a hidden record through total counts, errors, response shape or nested lookups. Read operations create no business-change audit records. Existing security audit behavior continues.

## Effective grants and financial visibility

The V24 inventory-relevant grants are `INVENTORY_READ`, `INVENTORY_COST_READ`, `INVENTORY_RESERVE`, `INVENTORY_ADJUST`, `BATCH_READ` and `BATCH_MANAGE`. There is no dedicated movement, ledger, valuation or reservation-read permission. The seed grants `INVENTORY_READ` and `BATCH_READ` to all six roles, `INVENTORY_COST_READ` to ADMIN and ACCOUNTANT, `INVENTORY_RESERVE` to ADMIN, WAREHOUSE_MANAGER and STOREKEEPER, and `INVENTORY_ADJUST` and `BATCH_MANAGE` to ADMIN and WAREHOUSE_MANAGER. Only ADMIN is seeded with `WAREHOUSE_ACCESS_GLOBAL`. Grants compose from current roles and always require independent warehouse scope. The reservation-read conjunction limits disclosure pending a decision on read-only reservation access. [Existing complete matrix](AUTHORIZATION_MATRIX.md)

Financial projections require `INVENTORY_COST_READ` on top of the applicable read grant and warehouse scope. Quantity-only balance or movement projections omit cost and value, and reject protected filters and sorts before executing a query. Apply the same rule to aggregates, exports, audit JSON and errors. Product pricing rules remain independent. Use the active warehouse restriction even for global operational scope. Reuse `WarehouseAccessService` for service checks and equivalent persisted scope predicates for scoped reads.

## Internal workflow boundary and deferred routes

| Internal operation | Proposed grant enforcement |
| --- | --- |
| Post receipt or issue | Applicable `GOODS_RECEIPT_COMPLETE` or `GOODS_ISSUE_COMPLETE`, verified workflow and endpoint scope |
| Post both transfer legs | `STOCK_TRANSFER_COMPLETE` and access to both endpoints |
| Post adjustment | `STOCK_ADJUSTMENT_COMPLETE`, scoped approved source and an explicit policy decision on conjunction with `INVENTORY_ADJUST` |
| Create, release or expire reservation | `INVENTORY_RESERVE`, scoped balance and applicable approved sales-document authorization. System-driven expiry requires a separate actor policy. |
| Consume reservation | Verified issue context and source-line ownership. Require the issue grant and decide whether to also require `INVENTORY_RESERVE` before enabling it. |
| Register batch metadata internally | `BATCH_MANAGE` and scope on the receiving warehouse context. The future workflow must also enforce its own document grant, eligibility and lock protocol. Metadata corrections require a separately approved workflow. |

Batch registration and reservation actions have no proposed standalone public route until source/ownership, expiry and action authorization policies are approved. There is no public route for direct balance, ledger or valuation mutation. Future approved document actions use the internal transaction boundary. Use 409 for conflicting identity or state and 422 for business rule rejection in that boundary, with sanitized errors and atomic success audit.

Phase 6.3 implements receipt and ordinary unreserved issue as internal transaction participants. The five public read routes retain their existing financial omissions and response fields. [Posting contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

Phase 6.4 keeps reservation operations internal. The proposed public read routes remain deferred. Create and release require `INVENTORY_RESERVE` and `SALES_ORDER_READ`. Consumption additionally requires `GOODS_ISSUE_COMPLETE`, and new issues use the existing conversion read grants. Reconciliation requires `INVENTORY_READ` and `INVENTORY_RESERVE`. All operations enforce active warehouse scope. [Posting contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

Phase 6.5 passed acceptance. The two movement read routes query the existing ledger and bring the public inventory total to seven. Both omit costs regardless of role. Source references and the posting key follow source read permissions. Authenticated persistent run `P65-43A9A209C7F3` checked all seven routes, and isolated PostgreSQL verified populated history. [Stock movement API](API_STOCK_MOVEMENT.md)

Acceptance requires real scoped queries for details, pages and aggregates, same-bearer assignment revocation, transfer endpoint checks in future writers, inactive warehouse isolation, financial redaction across all alternate projections, and unchanged product pricing authorization.

Phase 6.6 acceptance passed. Persistent run `P66-95F0A810E685` verified all eight read routes and the empty authorized valuation scope. Populated scope and financial access were verified in isolated PostgreSQL. [Phase 6.6 acceptance](TASK6_IMPLEMENTATION_REPORT.md#phase-66-inventory-valuation-and-costing)

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).
