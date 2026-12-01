# Warehouse Management API

The five warehouse endpoints use the shared API envelope under /api/v1. A bearer session is required. Warehouse administration uses existing permission codes.

| Method and path | Required grant and scope | Success |
| --- | --- | --- |
| GET /warehouses | WAREHOUSE_READ and visible scope | 200 with WarehousePage |
| GET /warehouses/{id} | WAREHOUSE_READ and visible scope | 200 with WarehouseView |
| POST /warehouses | WAREHOUSE_MANAGE and WAREHOUSE_ACCESS_GLOBAL | 201 with WarehouseView and Location |
| PUT /warehouses/{id} | WAREHOUSE_MANAGE and visible scope | 200 with WarehouseView |
| PATCH /warehouses/{id}/status | WAREHOUSE_MANAGE and WAREHOUSE_ACCESS_GLOBAL | 200 with WarehouseView |

Visible scope for an ordinary account requires an active, undeleted warehouse and a current assignment. Explicit global scope allows administrative reads and metadata edits for inactive undeleted warehouses with the corresponding functional grant. Task 3 operational scope still excludes inactive warehouses for every caller, including global administrators.

Collection queries apply the scope predicate to both page content and totals. Defaults are status=ACTIVE, page=0, size=20 and sort=id,asc. Use status=INACTIVE or ALL, size 1 through 100 and an optional literal case-insensitive search of code and name up to 80 characters. Sort by id, code or name with asc or desc. Non-ID sorts use an ascending ID tie-breaker. Unknown and repeated parameters return 400. For example, `GET /api/v1/warehouses?search=central&status=ALL&size=10&sort=name,asc`.

## Input and response examples

POST takes immutable code, required name and optional address.

```json
{"code":"  central-01  ","name":" Central warehouse ","address":"12 Example Street"}
```

The response data contains the normalized fields and initial version.

```json
{"id":42,"code":"CENTRAL-01","name":"Central warehouse","address":"12 Example Street","status":"ACTIVE","version":0,"createdAt":"2026-12-01T12:00:00Z","updatedAt":"2026-12-01T12:00:00Z"}
```

PUT takes `{"name":"Central warehouse","address":null,"version":0}`. Omission, null or a blank address clears the address. PATCH takes `{"status":"INACTIVE","version":1}` or `{"status":"ACTIVE","version":1}`. Both require the current nonnegative integral version. Identical requests with the current version preserve the version and produce no business-change audit.

Codes are trimmed and uppercased. They use 1 to 60 ASCII letters, digits, periods, underscores or hyphens and start with a letter or digit. PostgreSQL reserves canonical code values globally, including inactive and tombstoned records. Existing warehouse spellings remain available as stored. Names are trimmed, required and capped at 160 characters. The address is text, capped at 2,000 characters, with embedded line breaks and tabs allowed. Other controls and malformed Unicode are rejected; unknown request fields return 400.

## Status, errors and audit

- HTTP 401 means missing or invalid authentication. HTTP 403 means a missing functional or required global grant. HTTP 404 means missing, deleted or inaccessible to the caller after the applicable grant check.
- HTTP 409 covers stale versions, duplicate canonical codes and deactivation blocked by stock, reservations or open documents. Deactivation checks positive on-hand or reserved balances, ACTIVE reservations, and DRAFT, PENDING_APPROVAL or CONFIRMED receipt, issue, adjustment and transfer headers. Both transfer ends are checked.
- Lifecycle changes preserve locations, historical documents, movements and assignments. Dormant assignments are retained by Task 3 PUT when explicitly included, cannot be added against inactive warehouses, and cease to exist when omitted from replacement. Reactivation makes retained assignments eligible again, subject to current grants.
- Audit events record actor, warehouse ID, action, code, name, status, version and address presence/change indicators. Raw address is omitted. Audit inserts and warehouse changes commit in the same transaction.

[Warehouse rules](WAREHOUSE_BUSINESS_RULES.md) ? [Implementation and verification](TASK5_IMPLEMENTATION_REPORT.md#phase-51---warehouse-management)

Warehouse status changes share their parent row lock with the location APIs. Inactive parents gate location operations and preserve independent location states. [Location API](API_LOCATION_MANAGEMENT.md)
