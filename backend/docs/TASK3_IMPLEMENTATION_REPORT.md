# Task 3 implementation report

## Phase 3.0 — Architecture refactoring and validation

**Verified on November 28, 2026 and rechecked on November 29, 2026.** StockFlow groups its persistence code into 11 business modules in one Spring Boot application with one PostgreSQL database.

- Moved each entity and its repository into the owning module's `domain` and `infrastructure` packages. Shared persistence types, exception advice and API responses live under `shared`. Removed placeholder packages that contained only `package-info.java`.
- Updated imports in `PersistenceIntegrationTests.java` and `StockFlowApplicationTests.java`. Updated the [source tree](PROJECT_STRUCTURE.md), [module responsibilities and dependencies](ARCHITECTURE.md), [JPA mapping reference](ENTITY_MAPPING.md) and [coding conventions](CODING_CONVENTIONS.md).
- Preserved 32 JPA entities, five mapped superclasses, six enums and 12 repository interfaces. Preserved the original 12 [Flyway migrations](DATABASE_DESIGN.md), application configuration and Maven dependencies.
- Preserved the JPA audit association to `auth.domain.User`. It creates a persistence dependency in both directions between `shared.persistence` and `auth.domain`. Module dependencies were reviewed by inspecting imports. The integration suite verifies scanning and persistence behavior.

## Verification

| Check | Result |
| --- | --- |
| Baseline Maven clean verify | 13 passed, 0 failed, 0 errors, 0 skipped |
| Refactored Maven clean verify | 13 passed, 0 failed, 0 errors, 0 skipped |
| PostgreSQL 16 Testcontainers | 12 persistence tests and one Spring context test passed |
| Persistent development PostgreSQL | JDBC connection to `localhost:5432/stockflow` succeeded. PostgreSQL 16.16 reported 34 application tables and 12 successful migrations |
| Flyway and Hibernate on the development database | Flyway validated all 12 migrations and reported the schema current. Hibernate initialized the persistence unit with schema validation enabled |
| Spring startup | Spring Data discovered 12 repository interfaces. The refactored dev instance started on port 8081 because the baseline instance was listening on 8080 |
| HTTP health | `GET http://localhost:8081/actuator/health` returned HTTP 200 with status `UP` |

The original Phase 3.0 verification used the following PowerShell commands from `backend`. The current backend also requires the [Phase 3.1 key configuration](#development-keys-and-startup).

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev" "-Dspring-boot.run.arguments=--server.port=8081"
curl.exe -fsS http://localhost:8081/actuator/health
```

## Baseline recheck for Phase 3.1

On November 29, 2026, Maven `clean verify` passed all 13 baseline tests on PostgreSQL 16 Testcontainers. The unmodified backend started with the `dev` profile and returned HTTP 200 with status `UP` at `http://127.0.0.1:8080/actuator/health`. Spring Data discovered 12 repositories. Flyway validated 12 applied migrations and reported the schema current. Hibernate initialized the persistence unit with schema validation enabled.

A read-only query against the persistent `stockflow` database confirmed PostgreSQL 16.16, 34 application tables and 12 successful migrations. Source inspection confirmed 32 JPA entities, five mapped superclasses, and 12 repositories. The 12 migration files match the Task 2 baseline. Neither `task3.md` nor the existing report defines Phase 3.0.1 separately, so the architecture and persistence checks above are the available verification criteria. They revealed no critical blocker.

## Phase 3.1 — Security Foundation

- `auth.infrastructure.security` owns the security filter chain, JWT signing and verification, and password encoding. It uses Spring Security OAuth2 Resource Server and Nimbus. Spring Security processes bearer credentials from the `Authorization` header and authenticates requests without HTTP sessions, form login or HTTP Basic. The application does not create an in-memory default user. [Spring Security JWT reference](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html)
- Public access is limited to `GET` and `HEAD /actuator/health`. Spring MVC error dispatches can finish and valid CORS preflights are handled before authentication. All other requests require a verified token. Method-level authorization is enabled. Actuator exposes health only and suppresses component details.
- The internal issuer creates RS256 tokens with a 15-minute lifetime and the claims `sub`, `iss`, `aud`, `iat`, `exp` and a UUID `jti`. The decoder accepts RS256 and validates the signature, required expiration, timestamp validity, issuer and audience. Clock skew defaults to 30 seconds and is restricted to zero through 60 seconds.
- Security failures use the existing `ApiResponse` envelope. HTTP 401 includes a generic `WWW-Authenticate: Bearer` challenge. Method authorization and rejected CORS requests return JSON HTTP 403. The existing MVC exception advice also covers MVC-generated 400, 404, 409 and 429 responses.
- CORS allows exact origins and has credentialed requests disabled. The `dev` profile allows `http://localhost:3000` and `http://127.0.0.1:3000` by default. Production allows no cross-origin requests unless configured with an explicit list of HTTPS origins. CSRF is disabled for header-only bearer authentication. A future cookie-based authentication flow will require a separate CSRF policy.
- BCrypt defaults to strength 12 and accepts configured strengths from 10 to 16. It rejects inputs above 72 UTF-8 bytes before hashing and exposes Spring Security's `upgradeEncoding` check. No user credentials are written to the database by this phase.
- Signing keys are external files. Startup requires a matching RSA pair of at least 2048 bits. Provision distinct key pairs and issuer/audience values for development and production. The application loads one key pair at startup, so replacing it currently requires restarting and invalidates access tokens signed by the previous key.

### Verification on November 29, 2026

| Check | Result |
| --- | --- |
| Maven `clean verify` | BUILD SUCCESS. 28 passed, 0 failures, 0 errors, 0 skipped. The suite includes 13 baseline checks and 15 new security cases. |
| Security integration | Verified signed tokens and their claims, expiry and unique IDs, rejection of an invalid signature, algorithm, issuer and audience, rejection of expired tokens and tokens missing expiration, stateless access, method-level denial, default user absence, CORS, BCrypt limits and hash upgrades, and JSON responses for 400, 401, 403, 404, 409 and 429. |
| Persistent PostgreSQL 16.16 | Connected to `localhost:5432/stockflow`. Flyway validated all 12 migrations and reported the schema current. Hibernate schema validation succeeded and 12 repositories loaded. A post-start query confirmed 34 application tables and 12 successful migrations. |
| Development startup and health | Started the packaged Phase 3.1 JAR under the `dev` profile. The baseline Java process (PID 5012) had been started for the preceding check and was stopped before rebuilding. The updated process (PID 3380) listened on `127.0.0.1:8080`. `GET /actuator/health` returned HTTP 200 with status `UP`. |
| Live security responses | An unauthenticated request to `/api/v1/protected` was rejected before routing with JSON HTTP 401 and `WWW-Authenticate: Bearer`. An unlisted cross-origin health request returned JSON HTTP 403. A preflight from `http://localhost:3000` returned HTTP 200 with the expected origin and allowed header. |
| Production missing keys | The packaged JAR exited with code 1 under the `prod` profile when both RSA paths were absent. Configuration validation reported both missing paths. |
| Production profile smoke test | A temporary loopback instance using verification keys and the development database returned HTTP 200 with status `UP`. With the production CORS allowlist empty, a request from the development frontend origin returned HTTP 403. The temporary instance was stopped after the check. |
| Compose | `docker compose config --quiet` passed. The live backend verification used the packaged JAR. |

The Modular Monolith remains a single Spring Boot application and PostgreSQL database. Phase 3.1 changed application security configuration and code. The database schema, entities, repositories and original migration files were preserved.

### Development keys and startup

In PowerShell, run the following from `backend` with OpenSSL on `PATH`. Git for Windows also bundles it under `C:\Program Files\Git\usr\bin\openssl.exe`. The commands create a fresh directory outside the repository and restrict access to the current Windows account. Reuse the same paths on later starts with the same development key pair.

```powershell
$keyDirectory = Join-Path $env:LOCALAPPDATA ('StockFlow/dev-keys-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $keyDirectory -Force | Out-Null
$identity = [Security.Principal.WindowsIdentity]::GetCurrent().Name
icacls.exe $keyDirectory /inheritance:r /grant:r "${identity}:(OI)(CI)F"
if ($LASTEXITCODE -ne 0) { throw 'Could not restrict access to the key directory' }

$env:JWT_PRIVATE_KEY_PATH = Join-Path $keyDirectory 'jwt-private.pem'
$env:JWT_PUBLIC_KEY_PATH = Join-Path $keyDirectory 'jwt-public.pem'
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out $env:JWT_PRIVATE_KEY_PATH
if ($LASTEXITCODE -ne 0) { throw 'RSA private key generation failed' }
openssl pkey -in $env:JWT_PRIVATE_KEY_PATH -pubout -out $env:JWT_PUBLIC_KEY_PATH
if ($LASTEXITCODE -ne 0) { throw 'RSA public key generation failed' }

.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev" "-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=8080"
```

In a second terminal, run `curl.exe -fsS http://127.0.0.1:8080/actuator/health`. For Docker Compose, set `JWT_KEY_DIRECTORY` to the directory containing those two PEM files in the shell that runs Compose. The backend service mounts the directory read-only. Docker build context excludes the repository's ignored `secrets/` directory and PEM/key files.

In production, set `SPRING_PROFILES_ACTIVE=prod` and inject `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_ISSUER` and `JWT_AUDIENCE`. Mount the private PKCS#8 PEM and public X.509 SubjectPublicKeyInfo PEM as external files readable by the backend account and configure their absolute paths via `JWT_PRIVATE_KEY_PATH` and `JWT_PUBLIC_KEY_PATH`. Supply `CORS_ALLOWED_ORIGINS` as a comma-separated list of exact HTTPS origins when a browser client needs cross-origin access. Optional settings are `JWT_CLOCK_SKEW` and `BCRYPT_STRENGTH`. Serve production traffic over HTTPS.

### Files

| Area | Files |
| --- | --- |
| Security foundation | New `AccessTokenIssuer.java`, `CheckedBCryptPasswordEncoder.java`, `JwtConfiguration.java`, `SecurityConfiguration.java` and `SecurityProperties.java` in `auth/infrastructure/security` |
| Shared API errors | Updated `shared/exception/GlobalExceptionHandler.java` |
| Dependencies and profiles | Updated `backend/pom.xml`, `application.yml`, `application-dev.yml` and `application-prod.yml` |
| Tests | New `SecurityIntegrationTests.java` and updated `TestcontainersConfiguration.java` with temporary test keys |
| Development configuration | Updated `docker-compose.yml`, `backend/.dockerignore`, `backend/.env.example` and `backend/README.md` |
| Report | Updated `backend/docs/TASK3_IMPLEMENTATION_REPORT.md` |

### Remaining scope

At the end of Phase 3.1, token signing was internal and the health endpoint was the only public application endpoint. Phase 3.2 adds database-backed authentication.

## Phase 3.2 — Database-backed authentication

Phase 3.1 was rechecked on November 29, 2026. The baseline Maven build passed all 28 tests. The running baseline on port 8080 returned health `UP`. A read-only query confirmed PostgreSQL 16.16, 34 application tables and 12 successful migrations. The authentication tables contained no users or refresh rows before the live verification.

Phase 3.2 implements six operations under `/api/v1/auth`: `POST /login`, `POST /refresh`, `POST /logout`, `POST /logout-all`, `GET /me` and `POST /change-password`. The application reuses the six existing authentication tables and the append-only audit log. Login and refresh return the account’s assigned role and permission codes.

- The refresh family has a fixed seven-day lifetime. Rotation writes a SHA-256 digest of the new random token and marks the predecessor as rotated. Replay revokes the family and persists the audit event before returning HTTP 401.
- The 15-minute access token includes the family and account security version. PostgreSQL checks both on each protected request. Logout, logout-all, refresh replay, temporary locking, password changes and inactive or deleted accounts invalidate access at the next request after commit.
- PostgreSQL account locks serialize concurrent credential and session changes. Expected failures commit persisted counters and replay revocations. Temporary locks default to five failures for 15 minutes. Login and refresh have separate per-address rate limits.
- The API uses JSON refresh transport and bearer access headers. This keeps cookie credentials out of the request flow. Browser memory remains accessible to scripts running in the page. Rate limits are local to one application instance and expired or revoked rows accumulate until a retention policy is implemented.

Migration `V13__add_authentication_session_state.sql` adds three account columns, two refresh columns, a rotation check constraint, a user/family index, a partial unique index and an account security-version trigger. Existing tables and all original migration files were preserved. Future migration numbering starts at V14.

### Phase 3.2 files

| Area | New or updated files |
| --- | --- |
| HTTP API | Added `auth/api/AuthenticationController.java` with request records |
| Authentication | Added `AuthenticationService.java`, `DatabaseUserDetailsService.java`, `AuthenticationRejected.java`, `SessionPrincipal.java`, `LoginResponse.java`, `CurrentUserResponse.java`, `RefreshTokenService.java`, `AccountProtectionProperties.java`, `AuthenticationRateLimiter.java` and `DevelopmentAccountProvisioner.java` under `auth/application` |
| Security and persistence | Added `auth/infrastructure/UserRepository.java` and `SessionJwtAuthenticationConverter.java`. Updated `AccessTokenIssuer.java`, `SecurityConfiguration.java`, `User.java`, `RefreshToken.java` and `RefreshTokenRepository.java` |
| Audit, settings and migration | Added `system/application/SecurityAudit.java` and `V13__add_authentication_session_state.sql`. Updated `application.yml` |
| Tests | Added `AuthenticationIntegrationTests.java`. Updated `SecurityIntegrationTests.java` to exercise an active database session and `PersistenceIntegrationTests.java` to verify V13 and all 12 original versions |
| Documentation | Added [security architecture](SECURITY_ARCHITECTURE.md), [authentication flow](AUTHENTICATION_FLOW.md), [API reference](API_AUTHENTICATION.md) and [development setup](DEVELOPMENT_SETUP.md). Updated the backend README, database design, data dictionary, entity mapping, ERD and this report |

### Phase 3.2 build and database verification

- `.\mvnw.cmd -B -ntp clean verify` succeeded with 40 tests, zero failures, zero errors and zero skips. This includes 28 baseline regression cases and 12 new authentication integration cases using PostgreSQL 16 Testcontainers. Security tests cover invalid and expired access tokens. The new cases include simultaneous rotation, reuse, family revocation, persisted auditing and counters, disabled and locked accounts, logout, password changes and both rate limits.
- The packaged JAR applied V13 to `jdbc:postgresql://localhost:5432/stockflow` using `dev`. Hibernate initialized with schema validation enabled and Spring Data found 13 repositories. A read-only query confirmed 34 application tables, 13 successful migrations and the partial unique refresh-family index.

### Live HTTP verification

Port 8080 belonged to the existing Phase 3.1 Java process, PID 3380. Phase 3.2 was verified using the freshly packaged JAR on `http://127.0.0.1:8081`. The final development process was PID 2456. The first smoke attempt needed a retry because Windows PowerShell returned the Actuator JSON body as bytes. The retry explicitly decoded it as UTF-8.

From `backend`, the commands below reproduce the build and startup with the [development account and key settings](DEVELOPMENT_SETUP.md) supplied to the process. The live check used a temporary copy of the same packaged JAR, then sent the JSON requests with PowerShell `Invoke-WebRequest`.

```powershell
.\mvnw.cmd -B -ntp clean verify
$env:SPRING_PROFILES_ACTIVE = 'dev'
java '-Duser.timezone=UTC' -jar target/stockflow-0.0.1-SNAPSHOT.jar --server.address=127.0.0.1 --server.port=8081
# In a separate terminal
curl.exe -fsS http://127.0.0.1:8081/actuator/health
```

| Live check | Observed result |
| --- | --- |
| Actuator health | HTTP 200 with status `UP` |
| Valid login and access token | HTTP 200, bearer access token and opaque refresh token present |
| Incorrect credentials and anonymous `/me` | HTTP 401 for both |
| Authenticated `/me` | HTTP 200 and the expected development account |
| Refresh rotation | HTTP 200, different token and the original family expiration |
| Reuse of the rotated token | HTTP 401. Replacement refresh and access tokens also returned HTTP 401 |
| Logout | HTTP 200. The ended family’s refresh token and access token then returned HTTP 401 |
| Password change | HTTP 200. Earlier access and refresh tokens and the previous password subsequently returned HTTP 401. Login with the new password returned HTTP 200 |
| Logout-all | HTTP 200. The newly issued access token subsequently returned HTTP 401 |
| Credential redaction | The live process logs were checked for the verification passwords and token values. None were found |

The verification used two disposable unprivileged development accounts with randomly generated passwords. The account rows were retained. A post-run PostgreSQL query confirmed two BCrypt hashes, one advanced password security version, and six SHA-256 refresh records with zero unrevoked rows. The audit log contained five successful logins, two failed logins, and one event each for replay, logout, logout-all and password change. The credentials and tokens were held in process memory and omitted from output.

The next planned phase is Phase 3.3, permission-based authorization and warehouse scope.

## Phase 3.3 — Permission-based authorization and warehouse scope

The Phase 3.2 baseline passed all 40 tests. Before migration, PostgreSQL 16.16 reported 13 successful migrations, no warehouse assignment table and no seeded role or permission rows. The existing Phase 3.2 instance returned health `UP`.

- Bearer authentication resolves the current account, session, roles and distinct permission codes in one query. Method security consumes Spring Security authorities. Permission changes take effect on the next request with the same JWT. Account and session invalidation continue to return HTTP 401.
- Warehouse access is a separate check. `WarehouseAccessService` supplies a point check, multi-warehouse check and criteria predicate for list queries. An empty scope produces a false predicate. The explicit `WAREHOUSE_ACCESS_GLOBAL` grant covers active, undeleted warehouses and is seeded for `ADMIN`. Other seeded roles use assignments. A warehouse-scoped action still needs its functional permission.
- The internal `WarehouseAssignmentService` requires both global scope and warehouse assignment authority. It rejects self-assignment and duplicate assignments and appends audit events after successful changes in the same transaction. Role and permission management remains outside the Phase 3.3 service boundary.
- Login, refresh and `/me` return the additive `warehouseScope` field with `globalAccess` and `warehouseIds`. Warehouse scope is read from PostgreSQL on demand. Authentication endpoints and token lifetimes remain compatible.
- V14 adds `user_warehouse_access`, with one row per user and warehouse, a required assigner reference and assignment timestamp. V15 seeds the six roles and 62 permissions, including the explicit global-scope grant. Existing role definitions and grants are preserved. The full defaults are in the [authorization matrix](AUTHORIZATION_MATRIX.md).

### Phase 3.3 files

| Area | New or updated files |
| --- | --- |
| Authorization | Added `AuthorizationGrants.java`, `PermissionResolver.java`, `WarehouseAccessService.java`, `WarehouseAssignmentService.java` and `WarehouseScope.java` in `auth/application` |
| Authentication integration | Updated `AuthenticationService.java`, `CurrentUserResponse.java`, `SessionPrincipal.java` and `SessionJwtAuthenticationConverter.java` |
| Persistence and audit | Added `UserWarehouseAccess.java`, `UserWarehouseAccessId.java` and `UserWarehouseAccessRepository.java`. Updated `UserRepository.java`, `RefreshTokenRepository.java` and `SecurityAudit.java` |
| Migrations | Added `V14__create_user_warehouse_access.sql` and `V15__seed_system_roles_and_permissions.sql`. V1–V13 were preserved |
| Tests | Added `AuthorizationIntegrationTests.java` and `WarehouseScopeTests.java`. Updated the migration and entity assertions in `PersistenceIntegrationTests.java` |
| Documentation | Added the authorization matrix. Updated security architecture, authentication flow and API, database design, data dictionary, entity mapping, ERD, project structure and this report |

### Verification

`.\mvnw.cmd -B -ntp clean verify` succeeded with **51 tests, zero failures, zero errors and zero skips**. It ran 40 regression cases, nine authorization integration cases and two warehouse scope unit cases. PostgreSQL Testcontainers exercised V14 and V15, Hibernate validation, composite mapping and FK enforcement. Integration tests covered HTTP 401 and 403, multiple roles and deduplication, immediate permission and assignment revocation, both-warehouse checks, scoped query filtering, and internal assignment audit events. The business probes exist in test sources only.

On November 29, 2026, the packaged Phase 3.3 JAR applied V14 and V15 to `jdbc:postgresql://localhost:5432/stockflow`. Startup validated all 15 migrations and initialized Hibernate with schema validation enabled. PostgreSQL reported 35 application tables, six system roles and 62 permissions. The previously verified StockFlow Java processes on ports 8080 and 8081 (PIDs 3380 and 2456) were retired before the migration. Phase 3.3 is running on `127.0.0.1:8080` as Java PID 15476.

| Live HTTP check | Observed result |
| --- | --- |
| `GET /actuator/health` | HTTP 200, `UP` |
| Anonymous `/me` and incorrect login | HTTP 401 for both |
| Viewer login and `/me` | HTTP 200. The response included `WAREHOUSE_READ`, one assigned warehouse and no global access |
| Administrator login and `/me` | HTTP 200. The response included the global grant and both active fixture warehouses |
| Viewer `/me` with the same token after assignment removal | HTTP 200. Scope became empty while `WAREHOUSE_READ` remained |
| Viewer `/me` with the same token after role removal | HTTP 200. Roles and permissions became empty |
| Refresh, replay and access invalidation | Rotation returned HTTP 200. Replay and subsequent use of the replacement bearer returned HTTP 401 |
| Logout-all and bearer rejection | Logout-all returned HTTP 200. The same bearer then returned HTTP 401 |

The live checks used only dedicated fixtures. Temporary role grants and the assignment were removed and the two verification accounts and warehouses were deactivated. A final query confirmed zero active verification accounts and sessions and all three assignment foreign keys. Build and startup use the commands in [development setup](DEVELOPMENT_SETUP.md), with port 8080 for this run.

### Limitations and next phase

Authorization resolves an authority snapshot per request. Changes apply after commit to subsequent requests. Requests already authorized can be in flight. Scope queries materialize active accessible warehouse IDs for current-user responses and Criteria filters. The auth repository reads warehouse eligibility columns directly in SQL. The pre-existing auth/shared JPA audit reference remains, with no new reverse service dependency. Future business services must apply both functional permission and warehouse checks when their workflows are introduced.

The next phase is Phase 3.4, user and role management and administrative warehouse assignment.

## Phase 3.4 — Administrative user and role management

The Phase 3.3 baseline passed all 51 tests. Before changes, the existing StockFlow process on port 8080 reported health `UP`. A persistent PostgreSQL 16.16 query reported 35 application tables, 15 successful migrations, six roles, 62 permissions and zero active administrators.

Phase 3.4 adds 14 administrative endpoints for account listing, creation, detail, username updates, status changes, role assignment, warehouse assignment, password reset, unlock, and role and permission management. The existing schema supports username search. It has no email or full-name fields. The user list uses bounded pagination, deterministic order and optional status, role and warehouse filters.

- Service methods enforce explicit permissions. Privileged writes reload the actor’s session and effective grants inside the transaction. Delegation is restricted to permissions the actor holds and, when applicable, to the actor’s warehouse scope. Users cannot alter their own role memberships or warehouse assignments. ADMIN membership requires an ADMIN actor. The role’s grants are protected, and the global warehouse grant cannot be delegated to another role.
- A PostgreSQL row lock on the seeded ADMIN role serializes the last-administrator check with relevant updates. Status and role replacements return HTTP 409 if they would remove the last undeleted ACTIVE administrator. Temporary login locks are tracked separately.
- Account deactivation and password reset use V13 to revoke refresh sessions and invalidate bearer tokens. Reactivation does not restore sessions. Role and warehouse changes take effect on the next request with the existing token.
- Bootstrap is opt-in via `APP_ADMIN_BOOTSTRAP_ENABLED`, `APP_ADMIN_USERNAME` and `APP_ADMIN_PASSWORD`. It hashes the credential before storage, preserves existing administrators, rejects ordinary-account promotion and creates the initial administrator only if no active administrator exists.
- Administrative events use the existing append-only audit log. Entries record actor, target, event and relevant before/after fields, with a tracing identifier when available. Bootstrap has a system actor. Warehouse changes retain the existing audit names. Password-reset audit records contain outcome metadata.

V16 adds `USER_PASSWORD_RESET` and `USER_UNLOCK` to ADMIN only. It adds no tables or columns. V1–V15 are preserved. The resulting registry has 64 permissions across six roles. Assignments reuse `user_warehouse_access`. See the [authorization matrix](AUTHORIZATION_MATRIX.md).

### Phase 3.4 files

| Area | New or updated files |
| --- | --- |
| HTTP API | Added `UserAdministrationController.java` and `RoleAdministrationController.java` |
| Application | Added `AdminModels.java`, `AdministrationPolicy.java`, `UserAdministrationService.java`, `RoleAdministrationService.java` and `AdminBootstrap.java`. Updated `WarehouseAssignmentService.java` and `DevelopmentAccountProvisioner.java` |
| Persistence and audit | Added `AdminRepository.java`. Updated `UserWarehouseAccessRepository.java` and `SecurityAudit.java`. Added `V16__seed_account_security_permissions.sql` |
| Configuration | Updated `application.yml` and `backend/.env.example` |
| Tests | Added `AdministrationIntegrationTests.java` and `AdminBootstrapTests.java`. Updated the migration assertions in `PersistenceIntegrationTests.java` |
| Documentation | Added [user management API](API_USER_MANAGEMENT.md) and [role management API](API_ROLE_MANAGEMENT.md). Updated the matrix, security architecture, database design, development setup, project structure and this report |

### Build and persistence verification

`.\mvnw.cmd -B -ntp clean verify` passed **65 tests with zero failures, errors or skips**. The run includes 51 regression cases, nine administrative integration cases on PostgreSQL Testcontainers, and five bootstrap unit cases. In concurrent administrator deactivation, one request succeeded and the other returned 409. Tests also verified assignment rollback, audit redaction, limited delegation, password and bearer invalidation, and role changes with an existing token.

The packaged application applied V16 to the existing PostgreSQL database at `jdbc:postgresql://localhost:5432/stockflow`. Hibernate validated the schema. The first live run confirmed 35 application tables, 16 successful migrations, six roles and 64 permissions.

### Live HTTP verification

On November 29, 2026, the existing Java PID 15476 was matched to the Phase 3.3 startup log, its loopback listener and its healthy HTTP response before it was retired. The Phase 3.4 packaged JAR used external verification keys and the same PostgreSQL database. Repeated bootstrap with a different proposed password preserved the original account and password and left exactly one bootstrap audit record.

| Check | Live result |
| --- | --- |
| Health and administrator login | HTTP 200 with health `UP` and the ADMIN role on the authenticated account |
| Administrative reads | User list and detail, role list and detail, permission registry, and warehouse assignments returned HTTP 200 |
| Account management | User creation returned HTTP 201. Username update, role and warehouse replacement, activation, deactivation, unlock and password reset returned HTTP 200 |
| Effective permissions and scope | Assigned viewer received `WAREHOUSE_READ` and only the assigned warehouse. The same bearer token showed empty warehouse scope and empty permissions after the respective removals |
| Unauthorized access | Viewer user listing and self-assignment returned HTTP 403. Assigning global warehouse authority to VIEWER also returned 403 |
| Session invalidation | Deactivation and password reset caused older bearer and refresh tokens to return 401. A temporarily locked account returned 401 until administrative unlock |
| Last administrator | Deactivation and ADMIN removal from the last active account returned HTTP 409. Replacing protected ADMIN permissions returned 409 |
| Authentication regression | Login, `/me`, password change, refresh rotation, logout and logout-all succeeded. Replay and subsequent revoked bearer use returned HTTP 401 |
| Audit | PostgreSQL recorded bootstrap, account changes and warehouse assignment events. The live logs were checked for verification credentials and tokens. None were found |

The checks used dedicated accounts and warehouse fixtures. Both were deactivated after verification, leaving zero active verification sessions. Audit history was retained. The final backend is running at `http://127.0.0.1:8080` as Java PID 32336. It restarted with bootstrap disabled and returned HTTP 200 `UP`. Use the [administrator setup](DEVELOPMENT_SETUP.md#first-administrator) to create the first administrator for regular use.

### Limitations and next phase

Administrative writes serialize on one database row, including sensitive writes that perform BCrypt hashing. Direct database maintenance must uphold the same last-administrator invariant. The API documentation uses Markdown and the project has no Swagger/OpenAPI integration. Phase 3.5 is the next planned phase.

## Phase 3.5 — Security audit and final acceptance

**CONDITIONAL PASS for continued development**, verified November 29, 2026. The audit reran the 65-test baseline, then added security, administration and persistence cases. Final Maven `clean verify` passed 80 tests with zero failures, errors or skips on Temurin 21.0.13.1+2.

- Development Compose now publishes to loopback. The existing PostgreSQL container was recreated with its original named volume. Its system identifier and pre-audit row counts matched afterward.
- Upgraded pgJDBC to 42.7.15 and embedded Tomcat to 11.0.29. The audit confirmed the patched artifacts in the packaged JAR and checked vendor notices independently of OSV.
- Tightened JWT issued-at, lifetime, identifier and version validation. Limited MVC exception diagnostic logging and verified generic malformed-input responses and redaction with live requests.
- Verified V1–V16, Hibernate validation, 35 application tables, six roles and 64 permissions. Phase 3.5 introduced no database migration.
- Live checks verified login, user creation and administration, same-token role and warehouse revocation, refresh replay, logout/logout-all, password changes, password reset, deactivation, audit and last-admin protection. Production startup refused missing RSA keys and rejected an unlisted CORS origin when provided external keys.

The final backend is running on `127.0.0.1:8080` as Java PID 7232 with bootstrap disabled and HTTP health `UP`. Dedicated verification sessions were revoked. The conditional verdict records production hardening for browser refresh, database roles and recovery, source rate limiting and release dependency/image scanning. [Final acceptance](TASK3_FINAL_ACCEPTANCE_REPORT.md) · [Security findings](SECURITY_AUDIT_REPORT.md)
