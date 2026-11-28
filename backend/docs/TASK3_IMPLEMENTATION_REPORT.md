# Task 3 implementation report

## Phase 3.0 — Architecture refactoring and validation

**Verified on November 28, 2026.** StockFlow now groups its persistence code into 11 business modules. The application still uses one Spring Boot process and one PostgreSQL database. Phases 3.1 through 3.5 are pending.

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

From `backend`, run the regression suite and start the dev instance on the verified port with PowerShell.

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev" "-Dspring-boot.run.arguments=--server.port=8081"
curl.exe -fsS http://localhost:8081/actuator/health
```
