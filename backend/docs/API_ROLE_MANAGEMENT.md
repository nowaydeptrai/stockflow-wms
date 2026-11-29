# Role management API

All routes use bearer authentication and the standard `ApiResponse` envelope.

| Method and path | Permission | Successful data |
| --- | --- | --- |
| GET `/api/v1/roles` | `ROLE_READ` | Role summaries with `id`, `code` and `name` |
| GET `/api/v1/roles/{id}` | `ROLE_READ` | Role and its current permissions |
| GET `/api/v1/permissions` | `PERMISSION_READ` | Permission entries with `id`, `code` and `name` |
| PUT `/api/v1/roles/{id}/permissions` | `ROLE_MANAGE` | Role and the replacement permissions |

Example request `{"permissionIds":[10,14]}`. Use an empty array to clear a mutable role. IDs must exist and duplicates are rejected. Include every permission ID that should remain assigned.

```json
{
  "success": true,
  "message": "Success",
  "data": {
    "role": {"id": 6, "code": "VIEWER", "name": "Viewer"},
    "permissions": [{"id": 14, "code": "PRODUCT_READ", "name": "Product Read"}]
  },
  "timestamp": "2026-11-29T00:00:00Z"
}
```

All successful operations return HTTP 200. Errors include 400 for validation, 401 for invalid authentication, 403 for insufficient authority or delegation restrictions, 404 for missing references and 409 for changes to protected ADMIN permissions. An administrator cannot edit a role they hold or delegate permissions outside their effective authority. Global warehouse authority is reserved for ADMIN. A committed replacement takes effect on subsequent requests with existing access tokens.

Role and permission IDs vary by database. Read the registry and use the existing user-role endpoint for assignments. [Default authorization matrix](AUTHORIZATION_MATRIX.md)
