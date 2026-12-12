# StockFlow WMS

[![StockFlow CI](https://github.com/nguyentandung-dev/stockflow-wms/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/nguyentandung-dev/stockflow-wms/actions/workflows/ci.yml)

StockFlow WMS is a warehouse management application for one company operating multiple warehouses. An authenticated React workspace and Spring Boot API track purchasing, sales fulfillment, inventory valuation, stock movements, stocktaking and reporting.

**Release candidate: v1.0.0 Local/Demo.** Intended for attended localhost demonstrations with synthetic, non-sensitive data. Publication and Task 13 acceptance remain blocked by L04 browser verification, L09 historical-secret disposition and L14 owner acceptance. This is not Production Ready or fully accepted Local/Demo Ready. [Release status and acceptance criteria](docs/release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md).

## Features

- Product catalog, units/conversions, barcodes, partners, warehouses and locations.
- Purchase orders and receipts; sales orders, reservations, goods issues and fulfillment history.
- Inventory balances, movement history, moving weighted-average valuation, transfers and adjustments.
- Blind stocktaking, recounts, independent variance review and linked correction drafts.
- Dashboard, eight reports, bounded CSV exports and user/role administration.
- Isolated HTTPS demo tooling, encrypted backup/recovery and windowless Windows operational jobs.

## Technology and architecture

| Layer | Technology |
| --- | --- |
| Frontend | React 19, TypeScript, Vite, Node 24.24.0, pinned pnpm 12.28.0 |
| Backend | Java 21, Spring Boot 4, Maven Wrapper 3.10.1 |
| Data | PostgreSQL 16, Flyway migrations |
| Verification and local operation | Docker Compose, PostgreSQL Testcontainers, Vitest, Playwright, GitHub Actions |

```mermaid
flowchart LR
    Browser[React workspace] --> HTTPS[HTTPS ingress / development proxy]
    HTTPS --> API[Spring Boot modular monolith]
    API --> Access[Permissions and warehouse scope]
    API --> Workflows[Purchasing, sales, inventory and stocktaking]
    API --> Reports[Reports and exports]
    Access --> DB[(PostgreSQL)]
    Workflows --> DB
    Reports --> DB
```

Posting uses transactions, deterministic locking and idempotent replay; access depends on effective permissions and warehouse scope. See [backend architecture](backend/docs/ARCHITECTURE.md), [frontend architecture](frontend/docs/FRONTEND_ARCHITECTURE.md) and [security design](backend/docs/SECURITY_ARCHITECTURE.md).

## Quick start

Install JDK 21, Node 24.24.0, Python 3, Docker with Compose, PowerShell and OpenSSL. First follow [local setup](docs/guides/LOCAL_SETUP.md) to configure a fresh private environment, JWT keys and initial administrator access. Do not overwrite a preserved database or reuse development credentials without the documented assessment.

From the repository root, with private configuration prepared and `DB_PASSWORD` supplied privately to the shell:

```powershell
docker compose up -d postgres
.\backend\run-dev.ps1
```

In another terminal:

```powershell
Set-Location frontend
node docker/install-pnpm.cjs ../.temp/frontend-tools/pnpm
$env:Path = "$(Resolve-Path ../.temp/frontend-tools/pnpm);$env:Path"
pnpm install --frozen-lockfile
pnpm run dev
```

Open `https://localhost:5173`. Reuse the pinned pnpm executable after the first bootstrap. Dedicated trusted-HTTPS demos use the separate [deployment guide](docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md) and [attended runbook](docs/operations/ATTENDED_DEMO_RUNBOOK.md).

## Testing and CI

With Docker running, execute `.\mvnw.cmd clean verify` from `backend`. From `frontend`, run `pnpm run typecheck`, `pnpm run lint`, `pnpm test`, `pnpm run build` and `pnpm run test:e2e`; [verification prerequisites](docs/guides/LOCAL_SETUP.md#testing) distinguish disposable fixtures from live checks.

CI checks documentation links, policy/guards, current and reachable-history secrets, full PostgreSQL backend regression, frontend/browser behavior, seven image targets, trusted HTTPS smoke, vulnerability gates and allowlisted packaging/checksums. [Verified baseline 4902e2e](https://github.com/nguyentandung-dev/stockflow-wms/actions/runs/48952939094) passed 447 backend tests; later commits require their own exact-commit CI result. Artifact upload remains subject to the existing zero-spend guard.

## Documentation

Start with the [documentation index](docs/README.md): [architecture](docs/architecture/), [guides](docs/guides/), [operations](docs/operations/), [security](docs/security/), [testing](docs/testing/), [reports](docs/reports/), [release decisions](docs/release/) and [historical releases](docs/archive/). Backend and frontend API/design references remain beside their source.

## Screenshots

No verified, publication-approved application screenshots are included. Decorative assets are not presented as UI evidence.

## Limitations and release status

Dated-batch/perishable operations are excluded; supplier/customer returns and audited posted-document reversal remain proposals. Accessibility acceptance, production capacity, independent-host recovery and RPO/RTO remain incomplete or deferred. No real warehouse reliance, public hosting or production SLA is supported. Original owner data remains lost/unrecovered; the current synthetic lineage and ten historical image-attestation gaps remain disclosed.

L04, L09, L14 and D06 applicability remain open requirements. Medium RSA and Low parser build-source findings are still reported; conditional D06 review is due 2026-12-19, expiry 2027-01-11, with no automatic extension. See [owner security decisions](docs/security/TASK13_OWNER_SECURITY_DECISIONS.md), [D09 residual findings](docs/security/D09_DEMO_REMEDIATION_REPORT.md), [Node security remediation and acceptance path](docs/security/NODE24_SECURITY_REMEDIATION.md), [roadmap](docs/release/V1_LOCAL_DEMO_ROADMAP.md) and [production backlog](docs/release/PRODUCTION_READINESS_BACKLOG.md). Task 14 has not started. Additional spending remains **0 VND**.
