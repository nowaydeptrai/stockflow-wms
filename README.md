# StockFlow WMS

StockFlow WMS is a warehouse management application for one company operating multiple warehouses. It combines an authenticated React workspace with a Spring Boot API and PostgreSQL to track purchasing, sales fulfillment, stock movements, valuation, stocktaking and reporting.

**Release target: StockFlow WMS v1.0.0 — Local/Demo Release.** This repository is a release candidate for attended, localhost demonstrations using synthetic, non-sensitive data on existing hardware. Task 13 acceptance remains **NO-GO**. It is not Production Ready or fully accepted Local/Demo Ready. Publication is conditional on the security and release gates; this version heading does not assert a published release.

## Features

- Product catalog, units/conversions, barcodes, partners, warehouses, locations and warehouse assignments.
- Purchase orders and goods receipts; sales orders, reservations, goods issues and fulfillment history.
- Inventory balances, movement history, moving weighted-average valuation, transfers and adjustments.
- Blind stocktaking, recounts, independent variance review and linked correction drafts.
- Authenticated operational workspace, dashboard, eight reports, bounded CSV exports and user/role administration.
- Isolated local HTTPS demo tooling, encrypted backups, guarded recovery and Windows backup/monitor/watchdog jobs with windowless execution.

Dated-batch/perishable operations are excluded from the Local/Demo scope; expiry metadata and reports do not establish operational expiry support. Supplier returns, customer returns and audited posted-document reversal are future proposals.

## Architecture

The backend is a Java 21 / Spring Boot 4 modular monolith. PostgreSQL 16 stores business data; Flyway manages schema migrations. The frontend uses React 19, TypeScript and Vite, with Node 24 and checksum-pinned pnpm 12.28.0. Docker Compose supports development and the separate isolated demo.

```mermaid
flowchart LR
    Browser[React workspace] --> HTTPS[HTTPS ingress / development proxy]
    HTTPS --> API[Spring Boot REST API /api/v1]
    API --> Auth[Permissions and warehouse scope]
    API --> Workflows[Purchasing, sales, inventory and stocktaking]
    API --> Reports[Reporting and exports]
    Auth --> DB[(PostgreSQL 16)]
    Workflows --> DB
    Reports --> DB
    Flyway[Flyway migrations] --> DB
```

See [backend architecture/security](backend/docs/SECURITY_ARCHITECTURE.md), [frontend architecture](frontend/docs/FRONTEND_ARCHITECTURE.md) and [API conventions](backend/docs/API_STANDARDS.md).

## Development setup

Prerequisites: JDK 21, Node 24 (pinned security baseline 24.24.0), Python 3, Docker with Compose, PowerShell and OpenSSL. Use a fresh development environment; do not initialize or overwrite a preserved database. Existing development credentials require separate assessment before reuse under the [D09 restrictions](docs/D09_DEMO_REMEDIATION_REPORT.md).

1. Clone the repository and enter its root directory.
2. Copy `.env.example` to the ignored `.env` only if absent. Set your own local database password privately. Changing this file does not change a role password in an initialized PostgreSQL volume.
3. For a fresh environment, generate a local JWT key pair in the ignored directory. Reuse a valid existing pair; never overwrite keys blindly:

```powershell
if ((Test-Path backend/secrets/jwt-private.pem) -or (Test-Path backend/secrets/jwt-public.pem)) {
    throw 'JWT material already exists; review the existing pair before proceeding.'
}
New-Item -ItemType Directory -Force backend/secrets | Out-Null
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out backend/secrets/jwt-private.pem
openssl pkey -in backend/secrets/jwt-private.pem -pubout -out backend/secrets/jwt-public.pem
docker compose up -d postgres
```

Provide `DB_PASSWORD` privately in the launching shell, then run:

```powershell
.\backend\run-dev.ps1
```

Check `http://127.0.0.1:8080/actuator/health`. Initial administrator provisioning uses the optional `APP_ADMIN_*` settings in [backend/.env.example](backend/.env.example); follow the [development setup guide](backend/docs/DEVELOPMENT_SETUP.md) and disable bootstrap afterward. No shared default login is published.

In another terminal:

```powershell
Set-Location frontend
node docker/install-pnpm.cjs ../.temp/frontend-tools/pnpm
$env:Path = "$(Resolve-Path ../.temp/frontend-tools/pnpm);$env:Path"
pnpm install --frozen-lockfile
pnpm run dev
```

Open `https://localhost:5173`. The bootstrap refuses an existing destination; reuse the pinned executable on subsequent runs. Development TLS is separate from the trusted demo configuration. Follow [frontend setup](frontend/README.md) for browser/account configuration; do not disable certificate validation to establish acceptance.

## Isolated Local/Demo operation

Dedicated demo provisioning, protected external credentials and trusted local HTTPS are prerequisites. Follow the [deployment guide](PRODUCTION_DEPLOYMENT_GUIDE.md) and [attended demo runbook](docs/ATTENDED_DEMO_RUNBOOK.md); the guide filename does not imply production approval.

```powershell
python deployment/demo.py start
python deployment/demo.py status
python deployment/demo.py stop
```

Do not substitute development secrets or volumes. [Windowless scheduled jobs](docs/WINDOWLESS_DEMO_JOBS.md) preserve synchronous exit codes and existing guards. Host availability, user logon and Docker availability limit scheduling; these jobs provide no unattended availability guarantee.

## Security and release status

The API enforces effective permissions and active warehouse scope, revocable bearer sessions, transactional posting, deterministic locking and idempotent replay. Financial evidence and independent approval require additional grants. Review the [authorization matrix](backend/docs/AUTHORIZATION_MATRIX.md) and [frontend security design](frontend/docs/FRONTEND_SECURITY_DESIGN.md).

Unresolved risks remain explicit:

- **D09 OPEN:** the original historical secret finding/report and referenced commit are unavailable. Approved demo DB/JWT/session mitigations and exact superseded-root removal passed their affected checks, but cannot establish historical safety. Application-account passwords and retained development/dormant/recovery identities remain residual concerns. See [completed remediation and residual risks](docs/D09_DEMO_REMEDIATION_REPORT.md). No further rotation is part of this release work.
- **D06A/D06B conditional acceptance:** recorded Medium CVE-2023-49092 (`rsa` 0.9.10) and Low CVE-2025-47736 (`libsql-sqlite3-parser` 0.13.0) findings remain in the pinned pnpm native build-source inventory. Executable reachability is unproven. Local/Demo-only acceptances require pinned/frozen inputs, isolated builders without owner/production secrets and complete scans; review 2026-12-19, expiry 2027-01-11. No automatic extension or production acceptance; applicable High/Critical gates remain unchanged. These are recorded assessments, not a new upstream advisory check. See [owner security decisions](docs/TASK13_OWNER_SECURITY_DECISIONS.md).
- Ordinary Edge manual verification and final Task 13 acceptance remain pending. Hosted CI does not replace owner acceptance.
- Original owner data remains lost/unrecovered; the current synthetic REC.3 lineage is distinct. Ten historical image attestations remain missing.

Keep credentials, private keys, local configurations, backups and private evidence out of Git. Clean reachable-history scans cannot clear unavailable historical evidence. See [acceptance register](LOCAL_DEMO_ACCEPTANCE_REGISTER.md), [remaining blockers](TASK13_REMAINING_BLOCKERS.md) and [production backlog](PRODUCTION_READINESS_BACKLOG.md).

## Testing

With Docker available for PostgreSQL Testcontainers:

```powershell
Set-Location backend
.\mvnw.cmd clean verify
```

From `frontend`, with the pinned pnpm executable on PATH:

```powershell
pnpm run typecheck
pnpm run lint
pnpm test
pnpm run build
pnpm run test:e2e
```

Browser fixtures and live authenticated checks have different prerequisites; consult [frontend verification](frontend/README.md). CI runs policy/actionlint and guard tests, current/full reachable-history secret scans, Java 21 PostgreSQL regressions, frozen frontend installation/type/lint/unit/build/browser checks, seven image builds, isolated trusted HTTPS smoke, complete vulnerability gates and allowlisted packaging/checksums. Acceptance requires the hosted run for the exact release commit; historical test counts are not current release results.

## Screenshots

No verified, publication-approved application screenshots are included. The repository's decorative frontend asset is not presented as UI evidence.

## Known limitations and roadmap

This candidate supports attended synthetic demonstrations only: no real warehouse reliance, public hosting or production SLA. Capacity, RPO/RTO, independent-host recovery, offline media, disk encryption and operational acceptance remain unqualified or deferred. Accessibility timing exceptions/manual observations remain incomplete; no unqualified WCAG conformance claim is made. Historical local performance measurements are not production guarantees.

Future work is proposed in the [Local/Demo roadmap](docs/V1_LOCAL_DEMO_ROADMAP.md): supplier/customer returns, audited posted-document reversal, accessibility assessment and explicit dated-batch business rules. Production qualification follows the [separate backlog](PRODUCTION_READINESS_BACKLOG.md). Task 14 has not started; this release preparation adds no features or infrastructure. Additional spending remains **0 VND**.
