# Warehouse and Location API design

Phases 5.1 and 5.2 implement five warehouse routes and five nested location routes. [Warehouse API](API_WAREHOUSE_MANAGEMENT.md) | [Location API](API_LOCATION_MANAGEMENT.md) Requests use /api/v1, current bearer authentication, service-boundary permission checks and the shared API response envelope.

| Method | Path | Authorization | Input and success |
| --- | --- | --- | --- |
| GET | /warehouses | WAREHOUSE_READ with warehouse visibility | Filtered WarehousePage, 200 |
| GET | /warehouses/{id} | WAREHOUSE_READ with warehouse visibility | WarehouseView, 200 |
| POST | /warehouses | WAREHOUSE_MANAGE and WAREHOUSE_ACCESS_GLOBAL | CreateWarehouse, WarehouseView, 201 plus Location |
| PUT | /warehouses/{id} | WAREHOUSE_MANAGE with active scope or global authority for inactive metadata | UpdateWarehouse, WarehouseView, 200 |
| PATCH | /warehouses/{id}/status | WAREHOUSE_MANAGE and WAREHOUSE_ACCESS_GLOBAL | ChangeStatus, WarehouseView, 200 |
| GET | /warehouses/{warehouseId}/locations | LOCATION_READ with warehouse visibility | Filtered LocationPage, 200 |
| GET | /warehouses/{warehouseId}/locations/{locationId} | LOCATION_READ with warehouse visibility and ownership | LocationView, 200 |
| POST | /warehouses/{warehouseId}/locations | LOCATION_MANAGE with active parent scope | CreateLocation, LocationView, 201 plus Location |
| PUT | /warehouses/{warehouseId}/locations/{locationId} | LOCATION_MANAGE with active parent scope and ownership | UpdateLocation, LocationView, 200 |
| PATCH | /warehouses/{warehouseId}/locations/{locationId}/status | LOCATION_MANAGE with active parent scope and ownership | ChangeStatus, LocationView, 200 |

## Visibility and errors

- Ordinary warehouse visibility requires an active undeleted warehouse and current assignment. Global warehouse scope with the relevant read grant explicitly permits inactive undeleted warehouse reads for administrative purposes. Task 3 operational scope stays active-only even with global access. The administrative rule belongs at the warehouse service boundary, separate from operational scope resolution.
- A scoped user may inspect inactive location records within an assigned active warehouse. An administrator with global scope and LOCATION_READ may inspect locations under an inactive undeleted warehouse. A location status filter applies to the location's own status. Warehouse inactivity still gates operating eligibility.
- Apply visibility and ownership in SQL for content and count queries. Use user ID and an assignment EXISTS predicate or a bounded authorized-ID predicate, and still enforce current warehouse lifecycle. Use 401 for missing/invalid authentication, 403 for missing functional or explicit company-level authority, and 404 for nonexistent, tombstoned, inaccessible or wrong-owner targets once the operation grant is satisfied. Eligible administrators receive 409 when a visible lifecycle dependency prevents a mutation. Use 400 for invalid input, filters and sorts, and 409 for duplicate identifiers and stale versions.
- Warehouse lists default to status ACTIVE, page 0 and size 20. Support INACTIVE and ALL within the caller's visibility. Location lists support the same status and paging inside the selected warehouse. Cap page size at 100. Use escaped case-insensitive code/name substring search up to 80 characters. Allow id, code and name sorting with direction, default id ascending and use ascending ID as the stable tie-breaker. Reject unknown or repeated parameters. Ineligible rows contribute no metadata or totals.

## DTO and write contract

- CreateWarehouse has code, name and optional address. UpdateWarehouse has name, optional address and version. CreateLocation has code and name. UpdateLocation has name and version. ChangeStatus has status ACTIVE or INACTIVE and current version. Require positive IDs, valid identifier alphabets and lengths, nonblank names and nonnegative integral long versions. Reject unknown fields. Assign owner from the validated path, never a request body.
- WarehouseView exposes id, code, name, address, status, version, createdAt and updatedAt. LocationView exposes id, warehouseId, code, name, status, version, createdAt and updatedAt. Pages expose content, page, size and totalElements. Return no internal JPA associations or principal data.
- Use existing authorization and audit services, explicit DTO mapping, Bean Validation and transactional application services. Check versions after acquiring the relevant locks. Material changes increment the version and create an audit event. An exact match with the current version returns the current representation and creates no change audit.
- Keep Task 3 GET and PUT /users/{id}/warehouses. GET requires USER_READ, WAREHOUSE_ACCESS_MANAGE and WAREHOUSE_ACCESS_GLOBAL. PUT requires WAREHOUSE_ACCESS_MANAGE and WAREHOUSE_ACCESS_GLOBAL plus the current administrative target guards. There is no duplicate assignment API, warehouse/location DELETE, type filter or hierarchy route.

[Warehouse lifecycle and coordination](WAREHOUSE_BUSINESS_RULES.md)
