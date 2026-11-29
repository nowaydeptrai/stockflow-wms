# User management API

All endpoints require a bearer access token and use the existing `ApiResponse` envelope. User records expose a username, account status, temporary lock expiry and assigned roles. The current schema has no email or full-name fields.

| Method and path | Permission | Success |
| --- | --- | --- |
| GET `/api/v1/users` | `USER_READ` | 200, paginated accounts |
| POST `/api/v1/users` | `USER_CREATE`, plus role or warehouse grants when supplied | 201, detail and Location header |
| GET `/api/v1/users/{id}` | `USER_READ` | 200, account and role details |
| PUT `/api/v1/users/{id}` | `USER_UPDATE` | 200, updated details |
| PATCH `/api/v1/users/{id}/status` | `USER_STATUS_MANAGE` | 200, updated details |
| PUT `/api/v1/users/{id}/roles` | `USER_ROLE_ASSIGN` | 200, updated details |
| GET `/api/v1/users/{id}/warehouses` | `USER_READ`, `WAREHOUSE_ACCESS_MANAGE`, `WAREHOUSE_ACCESS_GLOBAL` | 200, explicit assignments |
| PUT `/api/v1/users/{id}/warehouses` | `WAREHOUSE_ACCESS_MANAGE`, `WAREHOUSE_ACCESS_GLOBAL` | 200, resulting assignments |
| POST `/api/v1/users/{id}/reset-password` | `USER_PASSWORD_RESET` | 200, null data |
| POST `/api/v1/users/{id}/unlock` | `USER_UNLOCK` | 200, updated details |

Listing accepts `page` (zero-based, default 0), `size` (1–100, default 20), `search` (case-insensitive username substring), `status`, `roleId` and `warehouseId`. Rows are ordered by lowercase username and then ID. The warehouse filter selects explicit assignment rows, including for administrators. Global access does not create an assignment row.

Request examples use illustrative IDs. Replace the password placeholder through a secure client input.

```json
{"username":"warehouse.reader","password":"<user-supplied password>","status":"ACTIVE","roleIds":[6],"warehouseIds":[42]}
```

Use `{"username":"warehouse.reader.new"}` to update the profile, `{"status":"INACTIVE"}` to deactivate, `{"roleIds":[6]}` to replace roles, `{"warehouseIds":[42]}` to replace assignments, and `{"newPassword":"<user-supplied password>"}` to reset credentials. Unlock takes no body.

```json
{
  "success": true,
  "message": "Success",
  "data": {
    "account": {"id": 17, "username": "warehouse.reader", "status": "ACTIVE", "lockedUntil": null},
    "roles": [{"id": 6, "code": "VIEWER", "name": "Viewer"}]
  },
  "timestamp": "2026-11-29T00:00:00Z"
}
```

List data contains `content` of account summaries, `page`, `size`, and `totalElements`. Assignment data contains `warehouseId`, `assignedBy` and `assignedAt`. An empty replacement removes all assignments. Global permission is governed independently. Requested warehouses must be active and undeleted. Retained assignments keep their original actor and timestamp.

A new or reset password requires at least 12 characters and at most 72 UTF-8 bytes. Creation accepts `ACTIVE` or `INACTIVE`; status changes use those same values. Temporary lockout is cleared separately. Deactivation and password reset revoke all refresh families and invalidate access tokens. Reactivation requires a fresh login.

HTTP 400 indicates input validation failure, including duplicate IDs. HTTP 401 indicates a missing or invalid session. HTTP 403 indicates insufficient authority, a prohibited delegation, or a prohibited self-operation. HTTP 404 indicates an unknown account, role or unavailable warehouse. HTTP 409 indicates a username conflict or a last-administrator restriction. The normal authentication rate limits continue to return HTTP 429 on login and refresh.
