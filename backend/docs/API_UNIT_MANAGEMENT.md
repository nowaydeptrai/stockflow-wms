# Unit and unit conversion API

Use a valid bearer session. The routes are company-wide and use the shared ApiResponse envelope.

| Method | Path | Permission | Success |
| --- | --- | --- | --- |
| GET | /api/v1/units | UNIT_READ | 200, page |
| GET | /api/v1/units/{id} | UNIT_READ | 200, unit |
| POST | /api/v1/units | UNIT_MANAGE | 201 with Location |
| PUT | /api/v1/units/{id} | UNIT_MANAGE | 200, unit |
| PATCH | /api/v1/units/{id}/status | UNIT_MANAGE | 200, unit |
| GET | /api/v1/unit-conversions | UNIT_READ, plus PRODUCT_READ for explicitly selected product scope | 200, page |
| GET | /api/v1/unit-conversions/{id} | UNIT_READ, plus PRODUCT_READ for a product row | 200, conversion |
| POST | /api/v1/unit-conversions | UNIT_MANAGE, plus PRODUCT_UPDATE for a product row | 201 with Location |
| PUT | /api/v1/unit-conversions/{id} | UNIT_MANAGE, plus PRODUCT_UPDATE for a product row | 200, conversion |
| PATCH | /api/v1/unit-conversions/{id}/status | UNIT_MANAGE, plus PRODUCT_UPDATE for a product row | 200, conversion |
| GET | /api/v1/unit-conversions/quantity | UNIT_READ, plus PRODUCT_READ when productId is supplied | 200, preview |

Both lists use page (default 0), size (default 20, 1–100), status (ACTIVE by default, INACTIVE or ALL), and sort (id,asc by default). Both return content, page, size and totalElements. Unit search matches literal case-insensitive substrings of code and name, up to 80 characters. Unit sorting supports id, code and name. Conversion filters include scope (ALL, GLOBAL, PRODUCT), productId, fromUnitId and toUnitId. Endpoints filter by stored direction. Conversion sorting supports id, fromUnitId and toUnitId. Both support asc or desc, with ascending ID as the tie-breaker. Conversion listing automatically restricts an unscoped list to global rows when PRODUCT_READ is absent.

## Unit requests

Create with `{"code":" kg ","name":"Kilogram"}`. The canonical code is uppercase ASCII, 1–40 characters, with letters, digits, periods, underscores and hyphens. It starts with a letter or digit, stays immutable, and remains reserved after deactivation or soft deletion. Names are trimmed, nonblank, and at most 120 characters. Rename with `{"name":"Kilogram (kg)","version":0}`. Set status with `{"status":"INACTIVE","version":1}`. An inactive unit remains readable by ID and is excluded by the default list filter. Any active product base-unit reference or active conversion blocks deactivation.

## Conversion requests

```json
{"productId":null,"fromUnitId":12,"toUnitId":14,"factor":1000}
```

Omit productId or use null for a global definition. Product definitions require an active, undeleted product and one endpoint must be its current base unit. Creation and activation require two different active, undeleted units. Scope and endpoint IDs remain fixed. Use `{"factor":1000.25,"version":0}` to update a factor and `{"status":"INACTIVE","version":1}` to retire the row. Retired pairs stay reserved and can be reactivated when eligible. New rows start ACTIVE at version 0. Both resources expose version, status, createdAt and updatedAt. Versioned mutations require the current version, and material changes advance it.

Global pair approvals are configured through `stockflow.catalog.global-unit-pairs`, a comma-separated list of canonical `CODE:CODE` pairs. Defaults are `G:KG,L:ML,CM:M`. Order within a pair is immaterial. Configuration approves compatibility, and a UNIT_MANAGE caller supplies the authoritative factor in the chosen direction. Use the same approved pairs across instances and retire affected definitions before withdrawing a pair.

Quantity preview accepts fromUnitId, toUnitId, quantity and optional productId. Example `GET /api/v1/unit-conversions/quantity?fromUnitId=12&toUnitId=14&quantity=2.25`.

```json
{
  "success": true,
  "message": "Success",
  "data": {
    "productId": null,
    "fromUnitId": 12,
    "toUnitId": 14,
    "sourceQuantity": 2.25,
    "targetQuantity": 2250.000000,
    "conversionId": 8,
    "conversionVersion": 0,
    "definitionProductId": null,
    "factor": 1000.000000000000,
    "direction": "DIRECT"
  },
  "timestamp": "2026-11-30T12:00:00Z"
}
```

Multiply by the stored factor for DIRECT or divide by it for RECIPROCAL. An eligible IDENTITY conversion returns the same amount at scale 6, factor 1 and no definition ID or version. A product-specific pair takes precedence. A retired product-specific pair blocks fallback for that product. When that pair has never been defined, an approved active global pair can apply if the product's base unit is one endpoint. There is no graph traversal. Quantity inputs are nonnegative numeric(20,6), factors are positive numeric(24,12), and results round once to scale 6 with HALF_UP. Overflow and nonzero results that round to zero are rejected.

| Error | Meaning |
| --- | --- |
| 400 | Invalid fields, numeric precision, query parameters or versions |
| 401, 403 | Invalid session or missing permission |
| 404 | Missing or soft-deleted reference or missing definition ID |
| 409 | Stale version, duplicate code or unordered pair, or active unit dependency |
| 422 | Ineligible or incompatible units/product, unavailable conversion, or invalid result range |

See [catalog business rules](CATALOG_BUSINESS_RULES.md) for coordination and historical document requirements.

Product mutations take the unit and conversion advisory lock after the category lock. Retire active product conversions before changing product status. A proposed base unit must be part of every remaining active product-specific pair.

Barcode lookup exposes the product base unit for identification. Barcode definitions carry no packaging unit or conversion dependency. [Barcode API](API_BARCODE_MANAGEMENT.md)
