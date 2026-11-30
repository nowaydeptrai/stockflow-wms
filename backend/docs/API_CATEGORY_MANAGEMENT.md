# Category management API

Categories are company-wide. Every route requires a valid bearer session and the listed effective permission. Warehouse assignment is independent of category access.

| Method and path | Permission | Success |
| --- | --- | --- |
| GET /api/v1/categories | CATEGORY_READ | 200, paginated categories |
| GET /api/v1/categories/{id} | CATEGORY_READ | 200, category detail |
| GET /api/v1/categories/tree | CATEGORY_READ | 200, active tree |
| POST /api/v1/categories | CATEGORY_MANAGE | 201, category detail and Location header |
| PUT /api/v1/categories/{id} | CATEGORY_MANAGE | 200, updated detail |
| PATCH /api/v1/categories/{id}/status | CATEGORY_MANAGE | 200, resulting detail |

Use POST to create a root or child. A positive parentId selects the parent. Omit parentId or set it to null for a root. New categories start ACTIVE at version 0. Codes are trimmed, uppercased and reserved permanently. Code characters are ASCII letters, digits, period, underscore and hyphen, with a letter or digit first. The canonical code is 1–60 characters. The name must be nonblank and at most 160 characters and is trimmed before storage.

```json
{"code":" electrical-parts ","name":"Electrical parts","parentId":12}
```

PUT replaces the name and parent. Use the version from the latest response. Missing or null parentId moves the category to the root. A status change uses the same version contract. A material change advances the version and a no-op with the current version returns the existing detail. A stale version receives HTTP 409 even for a no-op.

```json
{"name":"Electrical components","parentId":12,"version":0}
```

```json
{"status":"INACTIVE","version":1}
```

The response uses the shared envelope. An example POST response is shown below.

```json
{
  "success": true,
  "message": "Success",
  "data": {
    "id": 34,
    "code": "ELECTRICAL-PARTS",
    "name": "Electrical parts",
    "parentId": 12,
    "status": "ACTIVE",
    "version": 0,
    "createdAt": "2026-11-30T12:00:00Z",
    "updatedAt": "2026-11-30T12:00:00Z"
  },
  "timestamp": "2026-11-30T12:00:00Z"
}
```

## List and tree

- page defaults to 0. size defaults to 20 and accepts 1–100. The data object contains content, page, size and totalElements.
- search accepts up to 80 characters and compares a case-insensitive literal substring of code and name. status accepts ACTIVE (default), INACTIVE or ALL. parentId selects direct children. Use root=true for roots or root=false for children of any parent. Provide at most one of parentId and root.
- sort accepts id, code or name with asc or desc, for example sort=name,asc. The default is id,asc. Ties on code or name are ordered by ascending ID. Other or repeated list parameters and unknown mutation fields receive 400.
- Tree nodes have category and children fields and are ordered by ID at each level. The tree returns active, undeleted categories only. It returns 422 for invalid hierarchy data or a result above 100 nodes or 32 levels. Use the paginated list to browse larger trees.

## Hierarchy, lifecycle and errors

An active category must have active, undeleted ancestors. A category cannot be its own ancestor. A move must keep the entire branch within 32 levels. Deactivation is blocked when an undeleted active child or product still references the category. Reactivation checks the parent chain again. Inactive categories remain readable by ID and keep their product references. Tombstones are excluded from the API. Public category removal uses status changes.

Product writes acquire the category advisory lock before the unit lock when validating assignments. A concurrent category deactivation and product assignment therefore cannot both succeed with the category inactive.

| Status | Conditions |
| --- | --- |
| 400 | Invalid request body, fields or list parameters |
| 401 | Missing, invalid or revoked bearer |
| 403 | Required permission absent |
| 404 | Target or selected parent missing or soft-deleted |
| 405 | DELETE has no category handler |
| 409 | Reserved code, stale version or active dependent blocks deactivation |
| 422 | Cycle, invalid parent status, invalid hierarchy or tree limit |

The write transaction holds a PostgreSQL advisory lock across hierarchy checks, persistence and audit. The audit records actor, category ID and before/after values for creation, name edits, parent edits, activation and deactivation. See the [implementation report](TASK4_IMPLEMENTATION_REPORT.md#phase-41--category-management) for concurrency details.
