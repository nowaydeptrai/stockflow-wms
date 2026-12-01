# Barcode Management API

All paths are relative to /api/v1. Responses use the shared success, message, data and timestamp envelope.

| Method and path | Permission | Success |
| --- | --- | --- |
| GET /products/{id}/barcodes | PRODUCT_READ | 200, page of barcode definitions |
| POST /products/{id}/barcodes | PRODUCT_UPDATE | 201, barcode definition and Location header |
| PUT /products/{id}/barcodes/{barcodeId} | PRODUCT_UPDATE | 200, current definition after identity and version validation |
| PATCH /products/{id}/barcodes/{barcodeId}/status | PRODUCT_UPDATE | 200, resulting definition |
| GET /products/barcode?barcode={value} | PRODUCT_READ | 200, operational product identification |

These permissions are checked at the application service boundary and apply company-wide. Missing authentication returns 401 and a missing effective permission returns 403. Existing sessions use current role permissions.

## Registration and verification

Send a JSON string, for example:

```json
{"barcode":"000123/A+B"}
```

Example response data:

```json
{"id":16,"productId":42,"barcode":"000123/A+B","status":"ACTIVE","version":0,"createdAt":"2026-12-01T05:30:00Z","updatedAt":"2026-12-01T05:30:00Z"}
```

The application rejects blank or null input, numbers, ISO control characters and malformed Unicode. It strips surrounding Java whitespace and limits the result to 128 Unicode code points. Codes remain case-sensitive and preserve leading zeros and internal characters. EAN, UPC, Code 128 and internal identifiers share this rule. The service applies no symbology-specific checksums. PostgreSQL enforces canonical storage and global uniqueness across active and retired rows.

The owner and identifier are immutable. A PUT such as `{"barcode":"000123/A+B","version":0}` validates the current definition. Successful verification leaves the version unchanged and creates no change audit. A different canonical value returns 409. For corrections, retire the previous definition and register a fresh identifier. A duplicate registration returns 409 even if the original is retired. Unknown or deleted products and mismatched nested IDs return 404.

## Lifecycle

The administrative collection includes active and retired definitions for existing active or inactive products. Results are ordered by ID and returned under `content`, `page`, `size` and `totalElements`. Page defaults to 0 and size defaults to 20 with a maximum of 100.

Retire a definition with `{"status":"INACTIVE","version":0}`. Reactivate it for its original owner with `{"status":"ACTIVE","version":1}`. The version must match on every PUT and PATCH, with stale requests returning 409. Status transitions increment the version. Repeating the current status with the current version is idempotent. Registration and reactivation require an active product and return 422 when the product is inactive. Retirement is permitted while the product is inactive. Product status changes preserve each barcode definition and its independent status.

Barcode writes first take the existing product row lock, which serializes changes with product status transitions. Barcode writes acquire no category or unit locks. PostgreSQL uniqueness arbitrates simultaneous registrations across products. Status updates also use JPA optimistic locking. Audit events for registration, retirement and reactivation commit with the business change and carry the actor, barcode row ID, value, product ID, status and version.

## Operational lookup

Percent-encode the barcode as a single UTF-8 query value. For example, use `GET /api/v1/products/barcode?barcode=000123%2FA%2BB`. A literal plus sign requires `%2B`. A missing or repeated parameter returns 400. Lookup normalizes the decoded value once. Unknown codes, retired definitions and inactive or deleted products all return 404.

Example response data:

```json
{"barcodeId":16,"barcode":"000123/A+B","productId":42,"sku":"SODA-330","name":"Soda 330 mL","productStatus":"ACTIVE","baseUnitId":3,"baseUnitCode":"CAN","trackBatch":true,"trackExpiry":true}
```

The projection always omits pricing, inventory and availability. Barcodes identify the product only. The base unit describes the product and carries no packaging or quantity implication. Packaging barcodes would require coordinated validation of unit lifecycle, product base-unit changes and conversion retirement. Future operational flows that accept quantities in alternate units should use the established conversion service and snapshot the conversion actually applied.
