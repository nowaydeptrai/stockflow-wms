# Task 3 final acceptance

**CONDITIONAL PASS for continued development.** The authentication and administrative foundation passed the PostgreSQL-backed security and persistence suite and the live acceptance scenario. Before public deployment, complete the browser refresh design, validate production database privileges and recovery, and repeat supply-chain checks against the release image. This verdict covers Task 3.

## Scope and phases

| Phase | Verified outcome |
| --- | --- |
| 3.0 | Single Spring Boot deployment with 11 feature modules and shared infrastructure |
| 3.1 | Stateless bearer security, RS256, external RSA keys, BCrypt, method security and profile-specific CORS |
| 3.2 | Database authentication, rotating refresh families, replay response, session invalidation and security audit |
| 3.3 | Current database permissions, least-privilege defaults, explicit global warehouse grant and independent warehouse checks |
| 3.4 | User and role administration, transactional warehouse assignment, opt-in bootstrap and last-active-admin protection |
| 3.5 | Independent baseline, targeted fixes, expanded regression tests, dependency and schema checks, and live acceptance |

The supplied requirement does not define an independently verifiable Phase 3.0.1. Its previously reported architecture and persistence checks were reverified as part of the Task 3 baseline. See the [implementation history](TASK3_IMPLEMENTATION_REPORT.md).

## Verified stack and database

| Component | Verified version or count |
| --- | --- |
| Java | Java 21 target. The initial host run used Oracle 21.0.3. The final build and live verification used checksum-verified Temurin 21.0.13.1+2 |
| Spring Boot, Framework and Security | 4.0.10, 7.0.11 and 7.0.9 |
| Hibernate, Flyway and JDK runtime libraries | Hibernate 7.2.25.Final, Flyway 11.14.1, pgJDBC 42.7.15, embedded Tomcat 11.0.29 |
| PostgreSQL | 16.16 on the existing persistent `stockflow` database and the Testcontainers suite |
| Tables and migrations | 35 application tables, 16 successful migrations, zero new migrations in Phase 3.5 |
| Role and permission registry | Six roles, 64 permissions. Every default grant matches the matrix in an independently migrated test database |

The database publication now binds to IPv4 loopback. Recreating the identified Compose service kept the named volume, PostgreSQL system identifier and pre-audit user, audit and migration counts. Hibernate schema validation succeeded. Tests verified inventory invariants, uniqueness, warehouse assignment FKs, and the append-only audit trigger against UPDATE, DELETE and TRUNCATE.

## Implemented endpoints

| Method | Endpoint | Access |
| --- | --- | --- |
| GET, HEAD | `/actuator/health` | Public, summary only |
| POST | `/api/v1/auth/login` | Public |
| POST | `/api/v1/auth/refresh` | Opaque refresh credential |
| POST | `/api/v1/auth/logout` | Bearer |
| POST | `/api/v1/auth/logout-all` | Bearer |
| GET | `/api/v1/auth/me` | Bearer |
| POST | `/api/v1/auth/change-password` | Bearer and current password |
| GET | `/api/v1/users` | `USER_READ` |
| POST | `/api/v1/users` | `USER_CREATE`, plus authority for requested assignments |
| GET | `/api/v1/users/{id}` | `USER_READ` |
| PUT | `/api/v1/users/{id}` | `USER_UPDATE` |
| PATCH | `/api/v1/users/{id}/status` | `USER_STATUS_MANAGE` |
| PUT | `/api/v1/users/{id}/roles` | `USER_ROLE_ASSIGN` |
| GET | `/api/v1/users/{id}/warehouses` | `USER_READ`, `WAREHOUSE_ACCESS_MANAGE`, `WAREHOUSE_ACCESS_GLOBAL` |
| PUT | `/api/v1/users/{id}/warehouses` | `WAREHOUSE_ACCESS_MANAGE`, `WAREHOUSE_ACCESS_GLOBAL` |
| POST | `/api/v1/users/{id}/reset-password` | `USER_PASSWORD_RESET` |
| POST | `/api/v1/users/{id}/unlock` | `USER_UNLOCK` |
| GET | `/api/v1/roles` | `ROLE_READ` |
| GET | `/api/v1/roles/{id}` | `ROLE_READ` |
| PUT | `/api/v1/roles/{id}/permissions` | `ROLE_MANAGE` |
| GET | `/api/v1/permissions` | `PERMISSION_READ` |

The application has no Swagger integration. The contract and reproducible requests are available in the [authentication API](API_AUTHENTICATION.md), [user API](API_USER_MANAGEMENT.md), [role API](API_ROLE_MANAGEMENT.md) and [development setup](DEVELOPMENT_SETUP.md).

## Security and architecture assessment

- **Authentication.** BCrypt compares externally supplied passwords, with a 72 UTF-8 byte limit. Generic failures and a dummy hash reduce enumeration. Failed counters and lockouts persist. Login and refresh rate limits are process-local.
- **JWT and refresh.** RS256 and external RSA keys protect 15-minute access tokens. Verification checks signature, issuer, audience, time bounds and session claims. A seven-day absolute refresh lifetime, one active row per family, and a database account lock keep rotation and replay handling atomic. Expected replay failures commit revocation. Access stops at the next request after session invalidation.
- **Permissions and warehouse scope.** Database-derived authorities are evaluated per authenticated request. Method security enforces functional permissions. Warehouse access is a distinct policy even for users with a functional grant. Empty assignment sets restrict ordinary accounts. ADMIN has explicit access to active warehouses. Future inventory and document APIs must enforce their own service and query scope.
- **Administration and integrity.** Explicit DTO mapping protects internal fields. Transactional delegation guards reject self-escalation and authority beyond the actor’s grant. The seeded ADMIN row lock serializes relevant status and role mutations. Concurrent bootstrap, role removals, status changes and mixed operations were exercised. SQL-level maintenance still needs an operator recovery procedure.
- **Architecture.** Controllers delegate to auth application services. Warehouse eligibility is read through a read-only database lookup owned by auth. The existing user association through shared/system audit persistence preserves FK history. It is an acknowledged persistence-level exception.
- **Dependencies.** Patched pgJDBC and Tomcat were resolved and found in the runnable JAR. The vendor review corroborated affected baselines. OSV returned no matches for 103 Maven coordinates and missed a known affected control, so its result cannot establish complete coverage. [Detailed audit and source links](SECURITY_AUDIT_REPORT.md)

## Test coverage

The independent baseline was **65 tests**, all passing. Final `.\mvnw.cmd -B -ntp clean verify` with Temurin 21.0.13.1+2 passed **80 tests**, with zero failures, errors or skips.

| Suite | Tests |
| --- | ---: |
| Administrative integration | 13 |
| Bootstrap unit | 5 |
| Authentication integration | 12 |
| Authorization integration | 9 |
| Persistence integration | 13 |
| Security integration | 25 |
| Application context | 1 |
| Warehouse scope unit | 2 |

New coverage includes malformed and unsigned credentials, missing and invalid signed claims, untrusted JWT authority claims, alternate HTTP methods, immutable profile fields, concurrency around administrator changes and bootstrap, registry/documentation parity and production API mapping boundaries. Existing tests cover JWT signature and algorithm rejection, issuer and audience rejection, refresh concurrency, replay effects, expiry, role and warehouse revocation, credential invalidation, and inventory constraint regression.

## Live acceptance

The end-to-end scenario used dedicated development accounts and warehouse fixtures against persistent PostgreSQL. It verified the following observed responses.

| Check | Observed |
| --- | --- |
| Health, administrator login, user list and administrative reads | HTTP 200, health `UP` |
| Dedicated account creation | HTTP 201 |
| Profile, roles, scope, status, unlock and admin password changes | HTTP 200 |
| Viewer identity and warehouse scope | HTTP 200 with expected permission and only the assigned active warehouse |
| Viewer user list and own warehouse assignment | HTTP 403 |
| Warehouse and role removals | HTTP 200. The same bearer showed empty scope and then empty grants |
| Credential and status invalidation | Old bearer and refresh credentials returned HTTP 401 after user password change, administrative reset and deactivation |
| Refresh rotation and replay | Rotation returned 200. A replayed token and the replacement bearer returned 401 |
| Logout and logout-all | Both returned 200. Subsequent bearer use returned 401 |
| Final administrator protections | Last-admin deactivation, last-admin role removal and ADMIN permission modification returned 409 |
| Audit and response secrecy | Expected events persisted. Successful token responses used `no-store`. Synthetic malformed login returned 400. Verification passwords, sampled tokens and the parser marker were absent from inspected logs |
| Production profile smoke | Missing RSA paths caused exit code 1 before serving requests. External keys allowed summary health `UP` on temporary port 61664 and an unlisted origin returned 403. The smoke process was stopped |

The verified Phase 3.4 Java PID 32336 was retired before the loopback rebind. The final backend runs at `http://127.0.0.1:8080` as Java PID 7232, using the verified Temurin runtime. With bootstrap disabled, health returned HTTP 200 `UP`. Verification fixtures were retired, zero active verification sessions remained, and audit history was retained. Complete operator instructions are in the [development setup](DEVELOPMENT_SETUP.md).

## Findings and remaining release conditions

The high-priority development exposure and outdated JDBC were corrected. The audit moved verification to the patched Java 21 distribution. There are no unresolved critical or high findings in the verified loopback backend configuration. The workstation-wide Oracle Java installation was left in place. See the finding-by-finding [security audit](SECURITY_AUDIT_REPORT.md) for evidence, severities and resolutions.

Before public production use, implement and test the browser refresh cookie and CSRF strategy over HTTPS. Configure trusted edge rate limiting and credential monitoring, separate migration and runtime database permissions, document lockout recovery and refresh retention, and scan the release runtime and container images. Prior development database port exposure merits a review of where the service was reachable and credential rotation if appropriate.

## Startup and first administrator

From the repository root, start the persistent database with `docker compose up -d postgres`. From `backend`, use a patched Java 21 runtime, supply the external RSA paths, and run the following.

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev" "-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=8080"
curl.exe -fsS http://127.0.0.1:8080/actuator/health
```

Use the explicit bootstrap variables and masked password prompt in the [first-administrator instructions](DEVELOPMENT_SETUP.md#first-administrator). Use an account password distinct from the database password. Restart with bootstrap disabled after setup.

## Recommended Task 4 sequence

Start with read-only catalog APIs and a permission-tested service boundary. Add master-data writes with explicit permission checks, DTO validation and audit records. Add warehouse and location APIs after applying scoped queries and testing cross-warehouse denial. Keep procurement, inventory posting and stock document lifecycle work in later increments.
