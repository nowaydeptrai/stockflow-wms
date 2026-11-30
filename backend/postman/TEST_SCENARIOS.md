# Task 3 API scenarios

Run one collection iteration in order against local development PostgreSQL. Each response is checked for its expected status, JSON content type and response contract. Tests look for credential and persistence-field leakage. Login and successful refresh also check bearer/refresh token formats, expiration windows and `Cache-Control: no-store`.

## Live collection

| Folder | Expected behavior |
| --- | --- |
| 00 — Health Check | Public health returns 200 and `UP` without component details |
| 01 — Administrator Authentication | Administrator signs in, registry calls discover IDs, and account creation returns 201 with Location |
| 02 — Authentication Positive Tests | Disposable viewer signs in and `/me` returns the account, permissions and empty scope |
| 03 — Authentication Negative Tests | Wrong password, unknown username, missing bearer, malformed bearer and corrupted signature return 401 |
| 04 — Refresh Token Lifecycle | Refresh replaces the credential without extending the family deadline. Replaying the predecessor returns 401 and revokes replacement bearer and refresh. Logout revokes the current family |
| 05 — User Management | List, filters, details, rename, duplicate username 409, deactivate and reactivate, persisted failed attempts, temporary lock and administrative unlock |
| 06 — Role and Permission Management | Read role details, match the registry permission ID and replace only the disposable account’s assigned roles |
| 07 — Warehouse Assignment | Read, assign and remove the explicit assignment. Filter user listing by assignment. The same JWT sees scope change independently of functional permission |
| 08 — Authorization Negative Tests | Viewer receives 403 for user listing, assigning ADMIN to itself, administrative password reset, warehouse reassignment and protected role permission replacement. Removing the viewer role causes the same JWT to lose effective permissions |
| 09 — Session Revocation | User password change, administrative reset and logout-all invalidate the previous bearer and refresh credentials |
| 10 — Last Administrator Protection | Read-only checkpoint confirms the protected ADMIN role and essential authority codes |
| 11 — Security and Input Validation | Invalid page size, duplicate role IDs, invalid warehouse ID and malformed JSON/refresh shape return 400. Profile binding ignores privileged fields. Alternate login method returns 401 and unlisted CORS origin returns 403 |
| 12 — Verification Cleanup | Search for the exact disposable user, verify identity and roles, clear assignments, deactivate the user and close only the collection’s administrator families |

### Implemented route inventory

| Area | Routes exercised |
| --- | --- |
| Health | `GET /actuator/health` |
| Authentication under `/api/v1/auth` | `POST /login`, `POST /refresh`, `POST /logout`, `POST /logout-all`, `GET /me`, `POST /change-password` |
| Users under `/api/v1/users` | `GET /`, `POST /`, `GET /{id}`, `PUT /{id}`, `PATCH /{id}/status`, `PUT /{id}/roles`, `GET /{id}/warehouses`, `PUT /{id}/warehouses`, `POST /{id}/reset-password`, `POST /{id}/unlock` |
| Role and permission management under `/api/v1` | `GET /roles`, `GET /roles/{id}`, `GET /permissions`, `PUT /roles/{id}/permissions` (unauthorized denial only in the collection) |

## PostgreSQL Testcontainers coverage

| Scenario | Automated evidence |
| --- | --- |
| Expired access token, invalid issuer or audience, unexpected algorithm, unsigned JWT, missing/invalid claims and claim-based privilege injection | `SecurityIntegrationTests` uses isolated verification keys and sessions. The live collection corrupts a test token’s signature without needing key access. It does not wait for the live token’s 15-minute expiry |
| Concurrent refresh and commit of family revocation after replay failure | `AuthenticationIntegrationTests` |
| Last active administrator deactivation and role removal, concurrent status/role changes, protected ADMIN permissions, and simultaneous bootstrap | `AdministrationIntegrationTests` and `AdminBootstrapTests`. The live collection never tries to deactivate or demote an administrator |
| Successful role permission replacement and revocation from an existing bearer | `AdministrationIntegrationTests` uses an isolated mutable role. The live collection leaves system-role permissions intact and tests role removal from its disposable user |
| Warehouse-scoped method access and list filtering, two-warehouse checks, ACCOUNTANT and VIEWER policies | `AuthorizationIntegrationTests` uses test-only probes. The production API provides no inventory or document routes to exercise |
| Migration, matrix, warehouse and inventory integrity, and audit immutability | `PersistenceIntegrationTests` and the authorization/administration integration suites |

## Preconditions and limits

The default collection needs working local administrator credentials, the seeded viewer role with `WAREHOUSE_READ`, an active warehouse, and the default five-attempt lock threshold. If a run is interrupted, retain the local variables and use the cleanup folder. Successful live permission mutations, concurrent admin changes and custom signed JWT tests are kept in Testcontainers. No production fixture route, signing endpoint or signing-key disclosure is needed.

## Actual verification

On November 29, 2026, Newman 6.2.3 ran the full collection against the freshly built backend on `127.0.0.1:49318` (Java PID 32864). The loopback instance used the existing persistent PostgreSQL 16.16 database and an opt-in disposable administrator. Flyway validated 16 migrations, Hibernate initialized with schema validation enabled, and health returned 200 `UP`. The normal backend on port 8080 stayed running.

| Check | Result |
| --- | --- |
| Full Newman run | **83 requests, 396 assertions, zero failures**. One iteration, 12.8 seconds |
| Standalone cleanup after an interrupted run | **8 requests, 42 assertions, zero failures**. A separate run on `127.0.0.1:59791` started with an active disposable user, an active refresh family and a warehouse assignment |
| Independent PostgreSQL cleanup check | One suite user, inactive. Zero active suite-user or administrator sessions and zero user warehouse assignments |
| Maven `clean verify` | **80 tests passed**, zero failures, errors or skips. Ran on Temurin Java 21.0.13.1+2 with PostgreSQL Testcontainers |
| Import format | Both JSON files parsed, event scripts compiled and verification ran through Newman’s v2.1 loader. Postman desktop was not invoked |

In both runs, the temporary administrator and warehouse were retired, and the PostgreSQL cleanup query confirmed zero active verification sessions or assignments. A final read-only query found 35 application tables, 16 successful migrations, six roles, 64 permissions and zero active verification accounts or warehouses. Historical audit records and unrelated data were preserved. The normal backend returned 200 `UP` afterward. For an independent rerun, supply your own administrator credentials and active development warehouse ID.
