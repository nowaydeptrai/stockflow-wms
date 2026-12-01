# Product management API

Product master data is company-wide. Routes require a bearer access token and use the shared ApiResponse envelope.

| Method | Path | Permission | Success |
| --- | --- | --- | --- |
| GET | /api/v1/products | PRODUCT_READ | 200, page |
| GET | /api/v1/products/{id} | PRODUCT_READ | 200, product |
| GET | /api/v1/products/sku/{sku} | PRODUCT_READ | 200, product |
| POST | /api/v1/products | PRODUCT_CREATE | 201 with Location |
| PUT | /api/v1/products/{id} | PRODUCT_UPDATE | 200, product |
| PATCH | /api/v1/products/{id}/status | PRODUCT_DELETE to deactivate or PRODUCT_UPDATE to reactivate | 200, product |

New products start ACTIVE at version 0. SKU normalizes by trimming and uppercasing ASCII with Locale.ROOT. It must be 1–80 characters, start with a letter or digit and contain only letters, digits, periods, underscores or hyphens. SKU stays immutable and reserved for the lifetime of the row. SKU detail uses the same normalization. Names are trimmed, nonblank and at most 200 characters. Category is optional. A new or active product must use an active, undeleted base unit and, if supplied, an active, undeleted category.

```json
{"sku":" sf-parts-01 ","name":"Replacement parts","categoryId":12,"baseUnitId":14,
 "trackBatch":true,"trackExpiry":false,"minStock":2,"maxStock":40,"costPrice":10.50,"salePrice":15.00}
```

Create defaults both tracking flags to false and minimum stock and both prices to zero. Maximum stock may be null. PUT replaces ordinary editable fields and requires name, baseUnitId, both tracking flags, minStock and version. Omit or set categoryId to null to clear it. Omit or set maxStock to null for no upper threshold. Omitted or null prices preserve stored prices on update.

```json
{"name":"Replacement parts, boxed","categoryId":12,"baseUnitId":14,
 "trackBatch":true,"trackExpiry":false,"minStock":4,"maxStock":50,"version":0}
```

Use `{"status":"INACTIVE","version":1}` to deactivate. Status changes and PUT require the current version. Material changes advance it. Inactive products remain visible by ID or SKU and through list status filters. Deactivation preserves references and stock balances. Retire active product-specific conversions before changing product status. A base-unit change also requires retiring any active conversion that does not contain the new base unit. Reactivation revalidates the category, base unit and tracking configuration.

Base-unit and batch-tracking changes are blocked by any batch, balance, movement, reservation or line in purchasing, receiving, sales, issuing, transfers or adjustments. A zero balance and draft or cancelled lines still count. Barcodes remain linked because existing barcode rows identify the product without a unit. Expiry tracking requires batch tracking and is fixed at creation by V4. Thresholds and prices are nonnegative numeric(20,6), with maximum stock at least minimum stock where present.

### Listing and response

Use literal, case-insensitive search across SKU and name. Filters are status (ACTIVE default, INACTIVE or ALL), categoryId, baseUnitId, trackBatch and trackExpiry. Page numbering starts at 0 and defaults to size 20, with a limit of 100. Sort by id, sku or name with asc or desc. The default is id,asc and other sorts append ascending ID. Price search, filters and sorting are unavailable.

```json
{"success":true,"message":"Success","data":{
  "id":8,"sku":"SF-PARTS-01","name":"Replacement parts","categoryId":12,"baseUnitId":14,
  "trackBatch":true,"trackExpiry":false,"minStock":2,"maxStock":40,"status":"ACTIVE","version":0,
  "createdAt":"2026-11-30T12:00:00Z","updatedAt":"2026-11-30T12:00:00Z"
},"timestamp":"2026-11-30T12:00:00Z"}
```

The list data contains content, page, size and totalElements. Financial fields are omitted from every projection unless the caller has PRODUCT_READ and the matching visibility grant. Write grants alone do not return prices.

| Field | Visibility grant | Write grant in addition to the route grant | Seeded defaults |
| --- | --- | --- | --- |
| costPrice, reference cost | INVENTORY_COST_READ | PRODUCT_COST_UPDATE | ADMIN and ACCOUNTANT read. ADMIN writes. |
| salePrice, catalog sale price | PRODUCT_PRICE_READ | PRODUCT_PRICE_UPDATE | ADMIN reads and writes. |

An explicit non-null price without the matching write grant returns 403. An ordinary editor can create a zero-priced record or edit other fields without changing prices. Audit events identify pricing changes and include version without financial amounts. Prices never update inventory acquisition cost or valuation.

| Error | Meaning |
| --- | --- |
| 400 | Invalid request fields, unsupported list parameters, or invalid decimal precision |
| 401, 403 | Invalid bearer or missing functional or pricing grant |
| 404 | Missing or deleted product, category or base unit |
| 409 | Duplicate SKU, stale version, operational history or dependent conversion |
| 422 | Inactive reference, invalid tracking or thresholds, or changed expiry policy |

See the [catalog business rules](CATALOG_BUSINESS_RULES.md) for locking and lifecycle coordination.

Product deactivation suppresses all operational barcode lookups for that product. Product reactivation restores eligibility for active barcode definitions. Administrative barcode listing includes retired definitions and inactive products. [Barcode API](API_BARCODE_MANAGEMENT.md)
