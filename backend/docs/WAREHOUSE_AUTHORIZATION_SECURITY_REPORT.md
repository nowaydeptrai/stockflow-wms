# Warehouse authorization and security report

## Phase 5.3 scope

Reviewed all ten warehouse and location endpoints, plus the existing Task 3 assignment, user, role and session controls that govern them. Phase 5.1 persistent run W51-1B58BC27C36B and Phase 5.2 persistent run W52-E576CAF80793 remain the accepted baseline. Phase 5.3 adds defensive regression coverage and a dedicated verifier. Authentication, authorization services, production code, permission definitions and the V24 schema remain unchanged.

## Effective permission inventory

Persistent PostgreSQL reported six system roles and 67 permission definitions. Effective counts are ADMIN 67, WAREHOUSE_MANAGER 35, STOREKEEPER 23, WAREHOUSE_STAFF 17, ACCOUNTANT 17 and VIEWER 7. All live role grants matched the documented matrix. The full live grant query is preserved in backend/logs/task5-phase53-grants.log. [Authorization matrix](AUTHORIZATION_MATRIX.md)

| Permission | Seeded holders | Effect relevant to this review |
| --- | --- | --- |
| WAREHOUSE_READ, LOCATION_READ | All six roles | Separate grants for scoped reading |
| WAREHOUSE_MANAGE, LOCATION_MANAGE | ADMIN, WAREHOUSE_MANAGER | Separate write grants, subject to warehouse scope and lifecycle |
| WAREHOUSE_ACCESS_GLOBAL | ADMIN | Explicit global operational scope over active warehouses. With the required functional grant, also enables the separate administrative rules below |
| WAREHOUSE_ACCESS_MANAGE | ADMIN | Assignment administration in conjunction with global access |
| USER_READ, USER_CREATE, USER_UPDATE, USER_STATUS_MANAGE, USER_ROLE_ASSIGN, USER_PASSWORD_RESET, USER_UNLOCK | ADMIN | Account administration, with additional route-specific checks |
| ROLE_READ, ROLE_MANAGE, PERMISSION_READ | ADMIN | Role discovery, protected permission updates and permission registry |
| AUDIT_READ | ADMIN | Audit visibility grant. Business mutations use the internal append-only audit service |

The current permission codes do not bypass ownership or lifecycle. WAREHOUSE_MANAGE by itself permits assigned active metadata edits, while creation and status require global access. WAREHOUSE_ACCESS_GLOBAL alone supplies neither warehouse nor location functional permission. USER_READ governs administrative account discovery, independently of warehouse-scoped resource lists, and only ADMIN has that grant in the seeded matrix.

## Endpoint authorization matrix

Every route below is under /api/v1 and requires a valid authenticated session. Missing, invalid, expired or invalidated bearers return 401. Missing effective grants return 403. Once the required grant is present, invisible, missing, deleted or wrong-owner resources return 404. For an authorized administrator, a visible inactive location parent blocks writes with 409. Other 409 cases include optimistic version conflicts, duplicate codes and lifecycle dependencies.

**Visible warehouse** means undeleted and either explicitly global for administrative reads or active and currently assigned for ordinary scope. Inactive locations under an active visible parent are administratively readable. Administrative metadata access never implies operational eligibility. Profile scope and warehouse operations retain the active-only rule.

| Method | Exact path below /api/v1 | Effective authorization and lifecycle | Success audit |
| --- | --- | --- | --- |
| GET | /warehouses | WAREHOUSE_READ, visible rows only, active by default. Administrative global caller may filter inactive | None |
| GET | /warehouses/{id} | WAREHOUSE_READ, visible warehouse | None |
| POST | /warehouses | WAREHOUSE_MANAGE and WAREHOUSE_ACCESS_GLOBAL, creates ACTIVE warehouse | WAREHOUSE_CREATED |
| PUT | /warehouses/{id} | WAREHOUSE_MANAGE, visible warehouse. Assigned active metadata or global inactive metadata | WAREHOUSE_UPDATED for changes |
| PATCH | /warehouses/{id}/status | WAREHOUSE_MANAGE and WAREHOUSE_ACCESS_GLOBAL, undeleted row and valid lifecycle/version | WAREHOUSE_ACTIVATED or WAREHOUSE_DEACTIVATED |
| GET | /warehouses/{warehouseId}/locations | LOCATION_READ, visible parent, own rows only, filter applies to each location status | None |
| GET | /warehouses/{warehouseId}/locations/{locationId} | LOCATION_READ, visible parent and exact ownership, undeleted location | None |
| POST | /warehouses/{warehouseId}/locations | LOCATION_MANAGE, visible active parent, ownership from path, creates ACTIVE location | LOCATION_CREATED |
| PUT | /warehouses/{warehouseId}/locations/{locationId} | LOCATION_MANAGE, visible active parent and owned undeleted location | LOCATION_UPDATED for changes |
| PATCH | /warehouses/{warehouseId}/locations/{locationId}/status | LOCATION_MANAGE, visible active parent and owned undeleted location, lifecycle/version guards | LOCATION_ACTIVATED or LOCATION_DEACTIVATED |

| Task 3 supporting route | Required grants and relevant controls |
| --- | --- |
| GET /users, GET /users/{id} | USER_READ |
| POST /users | USER_CREATE. Nonempty roles require USER_ROLE_ASSIGN and delegation. Nonempty warehouse assignments require both assignment grants |
| PUT /users/{id} | USER_UPDATE and target delegation guard |
| PATCH /users/{id}/status | USER_STATUS_MANAGE, target delegation guard and last-active-admin protection |
| PUT /users/{id}/roles | USER_ROLE_ASSIGN, target/delegation checks, no self-change, last-admin guard |
| POST /users/{id}/reset-password | USER_PASSWORD_RESET and target checks, no self-reset |
| POST /users/{id}/unlock | USER_UNLOCK and target checks |
| GET /users/{id}/warehouses | USER_READ, WAREHOUSE_ACCESS_MANAGE, WAREHOUSE_ACCESS_GLOBAL. Lists stored assignments including dormant ones |
| PUT /users/{id}/warehouses | WAREHOUSE_ACCESS_MANAGE, WAREHOUSE_ACCESS_GLOBAL, target/delegation and no self-change. New assignments require active warehouses |
| GET /roles, GET /roles/{id} | ROLE_READ |
| PUT /roles/{id}/permissions | ROLE_MANAGE, delegation and protection for ADMIN, caller-held roles and global access |
| GET /permissions | PERMISSION_READ |

User and role mutations use the existing administrative guard and transaction-scoped admin role lock. Authorized warehouse assignment changes audit assigned or removed events by user and warehouse ID. Documented warehouse/location data mutations and audit inserts share a transaction. Failed, denied and no-op attempts produce no successful business change event. [Task 3 acceptance](TASK3_FINAL_ACCEPTANCE_REPORT.md)

## Findings and tests

- **Authentication.** RS256/JWT validation feeds a session converter that resolves database grants from the current account and unrevoked refresh family. The new suite checks all ten routes against missing, malformed, expired, logged-out, inactive-account and password-invalidated credentials, using signed fixture JWTs only inside Testcontainers tests.
- **Object and function authorization.** Cross-warehouse detail and mutations return 404 for scoped callers. A location under an incorrect nested path returns 404 even for admin. Read-only requests cannot mutate warehouses or locations or invoke assignment/role administration. Global admins still observe parent eligibility, dependency and version checks. Existing integration tests cover stale versions and lifecycle blockers.
- **Metadata and payloads.** SQL applies visibility predicates to page rows and count. Tests check filtered and sorted results, inaccessible search terms and empty second pages. Nested location pages are scoped before counting. Request DTOs reject ownership, identity, audit, role/assignment and lifecycle overposting. Tests verify denied requests preserve database versions, ownership, assignments and successful mutation audit counts.
- **Revocation.** Assignment revocation is reflected with the same bearer, including after parent reactivation. A retained dormant assignment can restore scope only with an eligible warehouse and retained functional grants. The integration suite uses a dedicated isolated role to remove only management grants, preserving reads on the same bearer; role removal then removes those reads. The persistent script exercises role removal without changing shared role grants.
- **Defects.** No critical, high or medium implementation defect was reproduced in the exercised scope. The gaps were coverage of invalid sessions across the entire route set, combined isolation and denial/audit checks, direct grant removal independent of role removal, and deterministic lock-wait revocation coverage. These are addressed by new integration tests and the live verifier. No authorization bypass or new migration was needed.

## Concurrency and operational handoff

Warehouse and location writes check visibility before and again after acquiring the shared warehouse lock. Assignment changes lock the target user and affected warehouse rows in ascending order. A revoke committed before the writer obtains the warehouse lock is observed by its fresh visibility check. If the writer holds the warehouse lock first and was authorized when admitted, it can commit before the revocation. The deterministic test holds the warehouse row, observes both kinds of writer waiting in PostgreSQL, then commits a revocation under that same lock and checks 404 and unchanged success audit counts. The real assignment API and its lock ordering are covered separately.

Location writes acquire audit-actor read lock, warehouse row and then location row. Existing tests cover warehouse deactivation racing location creation or activation. Read pages apply scoped predicates under their transaction snapshot. Current role/session grants are resolved on each request. Revocations do not cancel a request already admitted with valid grants. Stronger in-flight cancellation would need a deliberate new transaction policy.

Task 6 must check functional grants at the service boundary. Reuse WarehouseAccessService.requireAccess for a single warehouse, requireAll for transfer endpoints and currentScope().restrict or an equivalent SQL assignment predicate for reads. Resolve warehouse and location ownership from persisted data. Inside the documented lock order recheck parent and location status, product and unit eligibility and the recorded ownership, as well as applicable scope. The administrative read routes do not serve as inventory eligibility checks. Phase 5.4 must verify dependency checks and coordinate future inventory and document writers before claiming their race protection.

## Verification

Maven clean verify passed 157 tests, including all 153 baseline tests, with zero failures, errors or skips. Persistent PostgreSQL remains at V24 with 35 application tables. Health returned HTTP 200 UP. The disposable verifier run W53-4A0658357D51 passed, including nine warehouse audits, five location audits, six assignment audits and fixture and session cleanup. Persistent authenticated run W53-8B8837BFE046 returned RESULT PASS. Phase 5.3 acceptance is PASS. The backend was http://127.0.0.1:8080, PostgreSQL was stockflow at localhost:5432 on V24, and the administrator was admin, ID 20. The absolute sanitized log is C:\Users\PC\Desktop\stockflow-wms\backend\logs\task5-phase53-live-W53-8B8837BFE046.log.

Run the persistent verifier from the repository root:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\archive\task5\verify-phase53-live.ps1
```

Use the masked local password prompt. The verifier prints an absolute sanitized log path and run ID. It uses dedicated fixtures, validates denied-write fingerprints and audits, removes fixture assignments, revokes only its sessions and deactivates its records. The persistent run confirmed same-bearer role and assignment revocation, including absent scope after reactivation, while the automated suite independently verified direct grant removal and post-lock scope rechecks. Live fingerprints confirmed no business or audit changes from denied operations and no changes to preexisting warehouses or locations. PostgreSQL reconciled nine warehouse, five location and six assignment audit events. Manager 31 authored the two authorized scoped edits. Warehouse fixtures 20 and 21, locations 5 and 6, and users 31 and 32 were inactive. All fixture assignments and unrevoked verification refresh sessions were cleared. Final backend health was HTTP 200 UP. The accepted surface is ten warehouse/location and 48 combined endpoints, with 24 migrations, 35 tables, six system roles and 67 permissions. No production code or schema changed during the audit. [Implementation report](TASK5_IMPLEMENTATION_REPORT.md#phase-53---warehouse-authorization-integration)

The Phase 5.4 lifecycle tests preserve the documented scope and in-flight revocation limits. The operational integration contract defines where Task 6 must recheck authorization and eligibility under its own locks. [Task 6 readiness contract](INVENTORY_READINESS_CONTRACT.md)
