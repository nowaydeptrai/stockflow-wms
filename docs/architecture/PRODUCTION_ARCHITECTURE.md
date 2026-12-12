# Production architecture — Phase 13.0

Date: 2026-12-09 (Asia/Saigon). Status: design only; no deployment verified.
Baseline: `main`, accepted v0.12.0, commit `1f2aadee39918a4ca1543678ef86a7e23ce528ef`.

## Decision and topology

Retain the Java 21/Spring Boot 4.0.10 modular monolith, PostgreSQL 16, React 19/TypeScript/Vite frontend and Node 24 build toolchain. Maven wrapper and npm lockfile remain authoritative. Choose a single-host, isolated, local production-style Docker Compose deployment as the mandatory zero-cost target. Portfolio value comes from reproducible deployment, least privilege, verified recovery and honest evidence rather than infrastructure count.

```mermaid
flowchart LR
    B[Browser] -->|trusted HTTPS, loopback only| P[Nginx TLS ingress]
    P -->|static requests| F[Frontend Nginx]
    P -->|/api, same origin| A[Spring Boot API]
    A --> D[(PostgreSQL)]
    M[One-shot migration job] --> D
    D --- V[Dedicated persistent volume]
    D --> K[Native backup job]
    K --> E[Protected external backup storage]
```

Ingress alone publishes a loopback HTTPS port, proposed `127.0.0.1:8443`, subject to a later port-conflict check. Never expose this personal computer to the internet. Use a new Compose file and explicit project name such as `stockflow-prodlocal`; preserve `docker-compose.yml`, its fixed development names and existing `pgdata` volume. All diagram components are proposed, not running evidence.

| Component | Responsibility and boundary |
| --- | --- |
| Ingress | TLS, fixed allowed host, limits/timeouts, headers, routing, rate controls; no keys other than TLS key |
| Frontend | Built static assets and SPA fallback; no Node runtime, credentials or database access |
| API | Business/authentication endpoints; mounted RSA pair; runtime database credentials only |
| PostgreSQL | Durable relational state; no host port; dedicated deployment volume |
| Migration job | Same release migration resources; privileged DDL credentials, successful exit gates API start |
| Backup job | On-demand/scheduled native PostgreSQL tools, limited credentials, protected output; no permanent extra service |

Use separate edge, application and internal database networks. Frontend joins edge only; ingress joins edge/application; API joins application/database; database joins database only. Migration/backup jobs join database only as needed. No Docker socket mounts. Unnecessary outbound access is denied where practical and explicitly tested later. Do not assume network membership itself enforces endpoint authorization.

## Configuration contract

| Input | Contract |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | Exactly `prod`; never combine with `dev` |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Required runtime JDBC destination and limited application role; no development fallback |
| `JWT_PRIVATE_KEY_PATH`, `JWT_PUBLIC_KEY_PATH` | Read-only mounted external PKCS#8/X.509 files; matching RSA pair, at least 2048 bits |
| `JWT_ISSUER`, `JWT_AUDIENCE` | Explicit deployment-specific nonempty identifiers; distinct from development |
| `BROWSER_AUTH_ORIGIN` | Exact trusted HTTPS origin, proposed `https://localhost:8443`; no trailing path |
| `CORS_ALLOWED_ORIGINS` | Empty unless a justified API client needs an exact HTTPS origin; no credential sharing |
| Bootstrap configuration | Disabled normally; temporary dedicated credentials only for a fresh synthetic database |
| Frontend | Relative same-origin `/api` URLs; no secrets in any `VITE_*` value |
| TLS and volumes | External read-only certificate/key mounts; dedicated database and backup paths, never development paths |

Later implementation must add a production environment template, input validation and secret-file wiring. Current datasource passwords use environment placeholders; Compose secrets do not automatically satisfy these properties. Prefer Spring config-tree property files for secrets after verifying binding, or a narrowly scoped launcher reading mounted files without echoing them. Do not claim `_FILE` support that does not exist.

## Database and migration strategy

Provision a NOLOGIN schema owner, a restricted migration login and a runtime login without superuser, CREATEDB, CREATEROLE, schema CREATE or role membership permitting elevation. Migration role may assume schema ownership only in its job. Runtime receives CONNECT/USAGE and explicitly required table/sequence privileges, including necessary authentication/audit writes; do not promise insert-only audit permissions without reviewing actual SQL. Configure default privileges for future owner-created objects. Backup login requires a verified complete read grant for all required objects, not DDL ownership. Bootstrap role creation uses a separately protected administrative identity.

Run migrations once per release before API readiness, fail closed on migration error, keep Flyway clean disabled and JPA validation enabled. Proposed API runtime disables Flyway; migration execution must use a tested migration-only runner that cannot start business traffic or administrator bootstrap. The current application starts Flyway automatically with datasource credentials and is not that runner. Review V1–V42 and future migrations for ownership/extension requirements before implementing grants. Verify using a disposable database; never retrofit the owner's persistent database during verification.

## Operations and delivery

- TLS: dedicated locally trusted certificate with localhost SANs, scoped owner trust installation and protected CA/key material; no certificate-validation bypass. Keep development certificates untouched. Add HSTS only after trusted HTTPS works, without preload or broad subdomain scope for a local demo.
- Backup: PostgreSQL 16 custom-format `pg_dump`, protected role/grant recreation instructions, checksums and encrypted backup copies on existing owner storage. Propose seven daily and four weekly copies, bounded by available disk. A same-disk copy is not disaster recovery. Restore into a fresh isolated database, verify migrations, business invariants and fingerprints, then remove only disposable resources. Proposed RPO 24 hours and RTO 60 minutes are objectives, not measurements; confirm through a timed drill.
- Monitoring: retain health-only actuator exposure and hidden details; internal container health probes plus bounded rotating stdout logs and host resource/disk checks. Ingress blocks `/actuator` entirely. No Prometheus/Grafana initially. Investigate failures through protected operator access; never log authentication payloads.
- CI: proposed pull-request pipeline uses Maven tests with disposable PostgreSQL/Testcontainers, npm ci/typecheck/lint/unit/build and relevant production browser tests; build images and scan dependencies/images/secrets with minimal free tools. Pin actions and images, give read-only permissions, avoid secrets in untrusted PRs. GitHub-hosted standard public-repository runners are only a candidate until current official allowances and repository visibility are verified. Local execution is the fallback; remote CI remains a later acceptance gate.
- Delivery: explicit owner-controlled deployment after checks; no automatic public delivery. Identify release by commit and image digests, retain previous images/configuration and a pre-upgrade backup. Separate build artifacts from private evidence. No registry is required for local images.
- Rollback: stop writes, inspect migration compatibility, select a verified compatible previous image/configuration. Do not downgrade schema automatically. An incompatible migration requires a rehearsed restore to a separate volume and controlled cutover with explicit data-loss review. Reconcile uncertain posting UUIDs and browser recovery metadata before reopening traffic; never replay writes with replacement identities.

## Resources, demo and zero-cost gates

Initial unmeasured planning envelope: 2 CPU cores, 4 GiB available deployment RAM, 10 GiB free disk plus database/backup growth; builds may need 4 cores/8 GiB and extra cache space. Starting budgets: API 1 GiB with bounded JVM heap and native headroom, PostgreSQL 768 MiB, ingress/frontend 128 MiB each. Measure actual build/startup/idle/load/restore behavior before setting acceptance limits. No capacity or SLA claim follows from these estimates.

Use an isolated synthetic database, fresh deployment RSA pair and a dedicated local origin. Demonstrate login, receipt, reservation, issue, exact posting replay, reporting, least-privilege denial, restart persistence and restore. Preserve Task 12 business arithmetic as expected outcomes. Later portfolio evidence should include sanitized screenshots, image identifiers, a short demo script and actual CI/recovery results; this phase does not create that later package.

Infrastructure cost must remain 0 VND using existing hardware/storage and eligible installed tools. No cloud provider is selected or recommended in Phase 13.0, so no free-tier claim is made. Optional public hosting is deferred: before selection verify current official price/quotas, regions/capacity, architecture, Java RAM, persistent PostgreSQL, same-origin HTTPS, sleeping/expiry/reclamation, egress, billing and upgrade behavior. Reject promotional-credit dependence or unapproved charge risk. Obtain explicit owner approval for any account or deployment. Absence of suitable cloud hosting does not fail local acceptance.

Acceptance later requires clean reproducible images/Compose, trusted HTTPS, internal isolation, least-privilege database access, secure authentication, restart persistence, successful restore, monitoring, scanning, controlled rollback and appropriate CI evidence. None is newly certified here. See [readiness audit](../reports/PRODUCTION_READINESS_AUDIT.md) and [security design](../security/PRODUCTION_SECURITY_DESIGN.md).

## Phase 13.1 implementation boundary

The backend Dockerfile now implements digest-pinned Java 21 stages, the existing
Maven wrapper/cache, a non-root JRE runtime, external key/password provisioning,
container-aware heap defaults, startup validation, health probing and graceful
shutdown. See the [backend deployment guide](../guides/PRODUCTION_DEPLOYMENT_GUIDE.md) and
[current checkpoint](../../backend/docs/TASK13_IMPLEMENTATION_REPORT.md) for verification.
This does not implement the frontend, production Compose/ingress, production
migration-only job, full role provisioning, backups or CI. Runtime hardening flags
are exercised by disposable verification; later deployment must apply them.

## Phase 13.3 Compose refinement

The separate production Compose model now implements four project-scoped networks:
edge (proxy only, loopback host entry), internal web (proxy/frontend), internal
application (frontend/backend) and internal database (backend/migrator/PostgreSQL).
This refines the initial network sketch to retain the accepted frontend image's
API proxy contract without rebuilding it. Neither frontend nor ingress joins the
database network, and ingress cannot directly resolve the backend service.

The proxy reuses the accepted non-root frontend image with an external read-only
HTTP scaffold configuration. Trusted HTTPS remains Phase 13.4; HTTP browser auth
is rejected. A small standalone migration helper reuses the accepted backend JAR's
libraries/migrations and exits before backend startup. Separate owner, migration,
runtime and administrator identities replace the development shared identity.
The application images, schema migrations and development Compose remain unchanged.
See the deployment guide and current implementation report for measured evidence,
safe volume lifecycle, resource controls and remaining launch gates.

## Phase 13.4 current TLS topology

Ingress now terminates trusted local TLS and routes `/api/` directly to backend;
frontend is static-only on web. Ingress joins edge/web/application, backend joins
application/database, and PostgreSQL/migrator remain database-only. Only ingress
publishes loopback HTTP/HTTPS ports. Explicit application-network addresses and a
single-address Tomcat trust regex prevent broad private-network forwarding trust.
Generated configuration supports a validated hostname and read-only external TLS
material, with no application image rebuild. HTTP scaffolding is historical.
Real-backend Edge authentication and restored local trust are verified; public
TLS/deployment is not. See the Phase 13.4 checkpoint and deployment guide.
