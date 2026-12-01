# Warehouse Location Management API

The five routes use the shared API envelope under /api/v1 and require an authenticated bearer. Locations remain flat and untyped. Every location has one immutable warehouse owner.

| Method | Path | Required grant | Success |
| --- | --- | --- | --- |
| GET | /warehouses/{warehouseId}/locations | LOCATION_READ and warehouse visibility | 200 with LocationPage |
| GET | /warehouses/{warehouseId}/locations/{locationId} | LOCATION_READ, visibility and ownership | 200 with LocationView |
| POST | /warehouses/{warehouseId}/locations | LOCATION_MANAGE and active warehouse scope | 201 with LocationView and Location header |
| PUT | /warehouses/{warehouseId}/locations/{locationId} | LOCATION_MANAGE, active warehouse scope and ownership | 200 with LocationView |
| PATCH | /warehouses/{warehouseId}/locations/{locationId}/status | LOCATION_MANAGE, active warehouse scope and ownership | 200 with LocationView |

The owner comes from the path and is verified in the database. Scoped users need an active, undeleted and currently assigned warehouse. Users with explicit global scope and LOCATION_READ may inspect locations in an inactive undeleted warehouse. The location response represents its own state. An active location in an inactive warehouse remains operationally ineligible.

## Requests and responses

Create with:

```json
{"code":" a-01-01 ","name":" Receiving bench "}
```

Example response data:

```json
{"id":47,"warehouseId":12,"code":"A-01-01","name":"Receiving bench","status":"ACTIVE","version":0,"createdAt":"2026-12-01T12:00:00Z","updatedAt":"2026-12-01T12:00:00Z"}
```

Codes use 1 to 60 ASCII letters, digits, periods, underscores or hyphens and start with a letter or digit. Trim whitespace and uppercase with locale-independent ASCII semantics. The canonical code stays reserved in its own warehouse through retirement and soft deletion. A different warehouse can use the same code. Legacy spellings stay intact. Names are required, trimmed and limited to 160 characters. Unsupported controls and unknown fields return 400.

Update with `{"name":"Bench A1","version":0}`. Change status with `{"status":"INACTIVE","version":1}` or `{"status":"ACTIVE","version":1}`. Both require the current nonnegative integral version. Material changes advance the version and audit atomically. Code, ownership and audit fields are immutable through the API. An exact repeat with the current version preserves the version and creates no change audit.

List defaults are status=ACTIVE, page=0, size=20 and sort=id,asc. Status accepts INACTIVE or ALL. Search uses literal case-insensitive code/name substrings up to 80 characters. Sort by id, code or name with asc or desc; non-ID sorts use ascending ID as the tie-breaker. Page size ranges from 1 to 100. Unknown or repeated parameters return 400. SQL filters ownership and visibility before pagination and totals.

## Lifecycle and failure responses

- HTTP 401 indicates missing or invalid authentication. HTTP 403 indicates a missing effective grant. HTTP 404 covers a missing, deleted, inaccessible or wrong-owner resource. No location DELETE or tree endpoint is exposed.
- HTTP 409 covers duplicate canonical codes, stale versions and visible parent or dependency conflicts. All writes require an active parent, even for global administrators. A non-global caller cannot see the inactive parent.
- Deactivation is blocked by positive on-hand or reserved balance, an ACTIVE reservation through a matching balance, or a matching line (including either transfer endpoint) under a DRAFT, PENDING_APPROVAL or CONFIRMED header. A warehouse-only document header cannot be attributed to a particular location and remains a warehouse deactivation blocker. Historical movements, zero balances and completed/cancelled lines remain attached.
- Warehouse state changes preserve independent location state. Location writes take the audit actor read lock then the warehouse row lock and recheck assignment and parent status before any change. Updates and transitions also lock the owned location row. Audit events record actor, owner, location ID, code, name, state and version.

[Warehouse business rules](WAREHOUSE_BUSINESS_RULES.md) ? [Phase 5.2 verification](TASK5_IMPLEMENTATION_REPORT.md#phase-52---warehouse-location-management)
