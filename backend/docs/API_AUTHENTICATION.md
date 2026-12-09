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

## Phase 12.1 browser adapter

Browser clients use same-origin HTTPS under /api/v1/auth/browser. BROWSER_AUTH_ORIGIN is the exact permitted HTTPS origin. The dev profile defaults to https://localhost:5173. All six original /api/v1/auth handlers and their contracts remain available. The browser continues using GET /api/v1/auth/me with the access bearer.

| Browser path | Method | Contract |
| --- | --- | --- |
| /csrf | GET | A same-origin Fetch Metadata request issues or renews a 10-minute HttpOnly CSRF cookie and returns data.csrfToken. |
| /login | POST | Existing username/password JSON and login rate limiter. Issues browser refresh cookie and returns accessToken, tokenType, accessTokenExpiresAt and user. Revokes the previous browser family on account replacement. |
| /refresh | POST | Rotates the current refresh cookie with the existing service and returns the same browser session fields. Terminal 401 clears browser cookies. |
| /logout | POST | Revokes the cookie's refresh family, including a rotated predecessor within its expiration, and clears both cookies. Accepts an absent refresh cookie for idempotent sign-out. |
| /logout-all | POST | Requires a valid access bearer and a current cookie from the same session family. Revokes all sessions for that account and clears both cookies. |
| /change-password | POST | Same matching session requirement and existing password request contract. Password change revokes the account's sessions and clears both cookies. |

POST requests require exact Origin, Sec-Fetch-Site: same-origin, and a matching X-StockFlow-CSRF proof. The cookies are Secure, HttpOnly, host-only, SameSite=Strict and scoped to /api/v1/auth/browser. The refresh cookie's Max-Age is bounded by the existing absolute family expiry. Browser responses omit raw refresh credentials and apply no-store. The browser adapter has no credentialed CORS. Browser authentication is disabled if no browser origin is configured, outside the dev profile default.
