# Authentication API

All routes use the prefix `/api/v1/auth`. Responses use the `ApiResponse` envelope with `success`, `message`, `data` and `timestamp`. Requests with a body use `Content-Type: application/json`.

| Method and path | Credential and body | Successful data |
| --- | --- | --- |
| POST `/login` | JSON `username` and `password` | Access token, token type, both expirations, refresh token and user |
| POST `/refresh` | JSON `refreshToken` | Replacement token pair and current user |
| POST `/logout` | `Authorization: Bearer <access-token>` | Null. Revokes the access token’s refresh family |
| POST `/logout-all` | Bearer access token | Null. Revokes all of the account’s families |
| GET `/me` | Bearer access token | `id`, `username`, `roles`, `permissions` and `warehouseScope` |
| POST `/change-password` | Bearer access token and JSON `currentPassword` and `newPassword` | Null. Revokes all of the account’s families |

The login and refresh payload fields are `accessToken`, `tokenType`, `accessTokenExpiresAt`, `refreshToken`, `refreshTokenExpiresAt` and `user`. A refresh token is a 43-character unpadded Base64URL string. Use the replacement refresh token after each successful rotation. New passwords require at least 12 characters and at most 72 UTF-8 bytes. Authentication responses carry `Cache-Control: no-store`.

HTTP 400 indicates invalid request input. HTTP 401 covers invalid credentials, unusable accounts, and invalid or revoked access and refresh tokens. HTTP 403 indicates a denied request, including disallowed cross-origin requests. HTTP 429 indicates the source has exceeded its login or refresh limit.

`warehouseScope` is an additive field on `/me` and the `user` object in login and refresh. It contains `globalAccess` and a sorted `warehouseIds` list of accessible active warehouses. For users with no eligible assignments, the list is empty. Current roles and effective permission codes reflect committed database state.
