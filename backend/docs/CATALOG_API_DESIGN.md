# Catalog API design

Phases 4.1 through 4.5 implement categories, units, conversions, products, barcodes and partners. [Partner API](API_PARTNER_MANAGEMENT.md) [Category API](API_CATEGORY_MANAGEMENT.md) · [Unit and conversion API](API_UNIT_MANAGEMENT.md) · [Product API](API_PRODUCT_MANAGEMENT.md)

## Shared contract

- Use plural resources under /api/v1. Route controllers through transactional application services, with explicit request and response DTOs and field allowlists. Keep HTTP mapping in catalog/api, policy and orchestration in catalog/application, entities in catalog/domain and query/persistence adapters in catalog/infrastructure.
- Use the shared ApiResponse envelope with success, message, data and UTC timestamp. Return 200 for reads and updates and 201 with Location on creation. Use 400 for malformed or invalid field values, 401 for missing or invalid authentication, 403 for missing permission, 404 for absent resources (including an unrelated nested ID), 409 for known uniqueness, lifecycle conflicts with persisted state or stale versions, and 422 for valid requests that violate a business invariant such as an unsupported conversion. Return safe messages through the existing exception infrastructure. Provide catalog-specific translation for known database conflicts and optimistic locking at implementation time.
- Validate request DTOs with Bean Validation, including nonblank names, field lengths, positive IDs, valid enums and decimal digit limits. Reject unknown mutation fields, including overposted identity, audit or sensitive financial fields. Resolve IDs to controlled associations and validate their eligibility in the service. Use bound parameters and escape literal search wildcards.
- Collection responses use content, page, size and totalElements. Default page 0 and size 20, maximum size 100. Reject unsupported sort or filter parameters. Accept sort=field,asc or sort=field,desc for listed fields. Default to id,asc and append id,asc for ties on other fields. Search with a trimmed literal term up to 80 characters. For detail by identifier use canonical exact matching. Lists default to ACTIVE for resources with a lifecycle. Authorized callers can request INACTIVE or both explicitly. Tombstones are excluded.
- Mutations use a persisted version on PUT and status changes and map stale writes to 409. Categories use @Version with V17. Units and conversions use @Version with V18. Add other required versions in their owning phases through new migrations. Child updates use the child version and transaction coordination where eligibility depends on the parent.
- Explicitly map responses so lazy associations do not cause N+1 reads. Return reference IDs and minimal display fields as needed. For price-protected fields, omit them from unauthorized projections and exclude them from general search and sorting.

## Endpoint inventory and service permissions

All paths below are relative to /api/v1. A collection and its detail path share read permission. Apply service-boundary method authorization using effective permissions. No warehouse assignment is required for these company-wide endpoints.

| Resource | Read and lookup | Create and update | Lifecycle |
| --- | --- | --- | --- |
| Categories | GET /categories, /categories/{id}, /categories/tree · CATEGORY_READ | POST /categories, PUT /categories/{id} · CATEGORY_MANAGE | PATCH /categories/{id}/status · CATEGORY_MANAGE |
| Units | GET /units, /units/{id} · UNIT_READ | POST /units, PUT /units/{id} · UNIT_MANAGE | PATCH /units/{id}/status · UNIT_MANAGE |
| Conversions | GET /unit-conversions, /unit-conversions/{id}, /unit-conversions/quantity · UNIT_READ plus PRODUCT_READ when a product is supplied or a product-scoped definition is returned | POST /unit-conversions, PUT /unit-conversions/{id} · UNIT_MANAGE plus PRODUCT_UPDATE for product-scoped definitions | PATCH /unit-conversions/{id}/status · same as update |
| Products | GET /products, /products/{id}, /products/sku/{sku} · PRODUCT_READ | POST /products · PRODUCT_CREATE, PUT /products/{id} · PRODUCT_UPDATE | PATCH /products/{id}/status · PRODUCT_DELETE for deactivation, PRODUCT_UPDATE for reactivation |
| Barcodes | GET /products/{id}/barcodes, /products/barcode?barcode={value} · PRODUCT_READ | POST /products/{id}/barcodes, PUT /products/{id}/barcodes/{barcodeId} · PRODUCT_UPDATE | PATCH /products/{id}/barcodes/{barcodeId}/status · PRODUCT_UPDATE |
| Suppliers | GET /suppliers, /suppliers/{id} · SUPPLIER_READ | POST /suppliers, PUT /suppliers/{id} · SUPPLIER_MANAGE | PATCH /suppliers/{id}/status · SUPPLIER_MANAGE |
| Customers | GET /customers, /customers/{id} · CUSTOMER_READ | POST /customers, PUT /customers/{id} · CUSTOMER_MANAGE | PATCH /customers/{id}/status · CUSTOMER_MANAGE |

Barcode lookup uses a query parameter so internal codes can contain URL delimiters. Conversion preview accepts fromUnitId, toUnitId, quantity and optional productId. Conversion list callers without PRODUCT_READ can view only global definitions. Enforce the restrictions in both collection queries and detail paths. Conversion responses include applied direction and the converted quantity. Category tree uses the same depth limit as writes and a cap of 100 returned nodes. Report limit overflow explicitly and direct large hierarchies to the paginated parent filter.

| Collection | Search | Filters beyond pagination | Sort fields beyond id |
| --- | --- | --- | --- |
| Categories | code, name | status, parentId, root | code, name |
| Units | code, name | status | code, name |
| Conversions | — | productId, scope, fromUnitId, toUnitId, status | fromUnitId, toUnitId |
| Products | sku, name | status, categoryId, baseUnitId, trackBatch, trackExpiry | sku, name |
| Product barcodes | None | Both lifecycle states included | None |
| Suppliers, customers | code, name, email, phone | status | code, name |

Reference cost visibility requires PRODUCT_READ and INVENTORY_COST_READ. Sale price visibility requires PRODUCT_READ and PRODUCT_PRICE_READ. Writes require PRODUCT_COST_UPDATE or PRODUCT_PRICE_UPDATE for the corresponding field in addition to the underlying product write grant. Warehouse operations still require their own functional grant and warehouse authorization. [Default authorization matrix](AUTHORIZATION_MATRIX.md)

See [Catalog business rules](CATALOG_BUSINESS_RULES.md) for state transitions, historical reference checks and transaction requirements.

The final acceptance inventory enumerates all 38 catalog routes with their service grants, request and response types, and links to their contracts. [Task 4 endpoint inventory](TASK4_FINAL_ACCEPTANCE_REPORT.md#complete-catalog-endpoint-inventory)
