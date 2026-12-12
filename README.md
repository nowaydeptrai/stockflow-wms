# StockFlow WMS

**Target: v1.0.0 Local/Demo Ready, distinct from Production Ready. Scoped Task 13 acceptance and Task 14 entry remain NO-GO pending local gates and owner acceptance.**
The owner approved localhost, controlled synthetic/non-sensitive demonstrations on existing hardware, no real warehouse reliance or SLA, and zero additional infrastructure spending. **Product limitation: dated-batch and perishable inventory operations are excluded from v1.0.0 Local/Demo; non-dated inventory demonstrations only.** Supplier/customer returns and audited posted-document reversal remain proposed Task 14 priorities, not implemented features. See the [Local/Demo register](LOCAL_DEMO_ACCEPTANCE_REGISTER.md), [deferred production register](PRODUCTION_READINESS_BACKLOG.md), [attended procedure](docs/ATTENDED_DEMO_RUNBOOK.md) and [v1 functional proposals](docs/V1_LOCAL_DEMO_ROADMAP.md). Deferred requirements are not completed; historical security, recovery and provenance disclosures remain.
See [closure report](TASK13_CLOSURE_REPORT.md), [remaining blockers](TASK13_REMAINING_BLOCKERS.md) and [owner decision register](V1_RELEASE_DECISION_REGISTER.md). The exact baseline hosted CI passed 447 backend tests; the original 26 npm findings are remediated in the pnpm candidate. Older checkpoint paragraphs below retain historical context.

See [published checkpoint status](CHECKPOINT_STATUS.md) for the current development
recovery verdict, conditional accessibility scope, original-data loss and ten
remaining image-provenance gaps. This checkpoint is not a release: public
production remains blocked and Task 14 remains NOT READY.

## Task 13 local deployment checkpoint

**v0.13.0 local infrastructure candidate; release/public production BLOCKED.**
The hardened Compose demo uses isolated synthetic PostgreSQL, trusted localhost
HTTPS and private backend/database networks at 0 VND. No cloud resource, image
publication or remote GitHub Actions acceptance is claimed. Application package
versions remain unchanged; this is an unpublished infrastructure release proposal.

```powershell
python deployment/demo.py start
python deployment/demo.py status
python deployment/demo.py stop
```

Use these commands only after dedicated demo provisioning; `status` identifies
the private local viewer-password file without printing its contents. Do not
substitute development `.env`, keys or volumes. See [deployment and renewal](PRODUCTION_DEPLOYMENT_GUIDE.md),
[zero-cost plan](ZERO_COST_DEPLOYMENT_PLAN.md), [final acceptance](backend/docs/TASK13_FINAL_ACCEPTANCE_REPORT.md),
[release manifest](backend/docs/TASK13_RELEASE_MANIFEST.md) and
[draft release notes](RELEASE_NOTES_v0.13.0.md).

The older 21 High/five Medium finding set is superseded by verified pnpm remediation.
Outstanding gates include residual Medium/Low assessment and owner decisions, original
historical-secret provenance, independent-host/offline-media/disk-encryption and
operational scheduling evidence and release approval. Hosted baseline CI passed; changed closure work is not yet hosted. Existing Task 12
application/frontend release records below remain historical.


[![Candidate](https://img.shields.io/badge/candidate-v0.12.0--rc.1-brown)](frontend/docs/TASK12_RELEASE_MANIFEST.md)
[![Acceptance](https://img.shields.io/badge/Task_12-frontend_acceptance-gray)](frontend/docs/TASK12_FINAL_ACCEPTANCE_REPORT.md)

StockFlow WMS is a warehouse management backend for a single company operating multiple warehouses. It tracks stock from purchase receipt and valuation through reservation, sales issue, stocktaking correction, and reporting.

**Current local frontend candidate: v0.12.0-rc.1 (unpublished).** Task 12 adds the authenticated operational workspace, 23 module routes, dashboard, eight reports and CSV variants, and administration. The API reconciliation covers 134 business, 14 administration, six original authentication handlers and six browser adapters (160 total). PostgreSQL remains V42 with 48 application tables, six roles and 76 permissions. See the [final frontend acceptance report](frontend/docs/TASK12_FINAL_ACCEPTANCE_REPORT.md), [release manifest](frontend/docs/TASK12_RELEASE_MANIFEST.md) and [draft release notes](RELEASE_NOTES_v0.12.0.md).

The published v0.11.0 backend record remains historical: 437 tests plus 24 Newman checks. Task 12's accepted backend baseline is 441 regressions; the final frontend report distinguishes inherited evidence from newly executed verification.

## Business workflows

| Area | Capabilities |
| --- | --- |
| Catalog and warehouse | Products, units and conversions, barcodes, batches, partners, warehouses, locations, and warehouse assignments |
| Purchasing and sales | Purchase orders and goods receipts, sales orders, stock reservations, goods issues, and fulfillment history |
| Inventory | Balances, movement history, product valuation, warehouse transfers, signed adjustments, and reconciliation |
| Stocktaking | Full and targeted blind counts, recounts, independent variance review, linked adjustment drafts, and investigation |
| Reporting | Inventory, fulfillment, warehouse distribution, batch expiry, stocktaking, dashboard KPIs, and bounded CSV export |

## Architecture

Java 21 and Spring Boot 4 form a modular monolith backed by PostgreSQL 16. Flyway manages the schema, Maven builds the application, and Docker supports local setup and isolated PostgreSQL integration tests.

```mermaid
flowchart LR
    Client[API clients and Postman] --> REST
    subgraph App[Spring Boot modular monolith]
        REST[Versioned REST API] --> Auth[Identity and access control]
        REST --> Workflow[Catalog, warehouse, purchasing, sales and stocktaking]
        Workflow --> Inventory[Inventory posting and valuation]
        REST --> Reports[Read-only reports and exports]
    end
    Auth --> DB[(PostgreSQL)]
    Inventory --> DB
    Workflow --> DB
    Reports --> DB
    Flyway[Flyway migrations] --> DB
```

### Database relationships

Selected relationships from [the Flyway schema](backend/src/main/resources/db/migration). Receipts and issues may also exist without a linked order. Stocktaking corrections link reviewed variances to stock adjustments.

```mermaid
erDiagram
    WAREHOUSES ||--o{ LOCATIONS : contains
    LOCATIONS ||--o{ STOCK_BALANCES : holds
    PRODUCTS ||--o{ STOCK_BALANCES : tracked_in
    PRODUCTS ||--o{ BATCHES : identifies
    PURCHASE_ORDERS o|--o{ GOODS_RECEIPTS : fulfilled_by
    SALES_ORDERS o|--o{ GOODS_ISSUES : fulfilled_by
    WAREHOUSES ||--o{ STOCKTAKING_SESSIONS : hosts
    STOCKTAKING_SESSIONS ||--o{ STOCKTAKING_COORDINATES : includes
    STOCKTAKING_COORDINATES ||--o| STOCKTAKING_VARIANCE_REVIEWS : reviewed_in
    STOCKTAKING_VARIANCE_REVIEWS ||--o{ STOCKTAKING_CORRECTIONS : corrected_by
    STOCK_ADJUSTMENTS ||--o| STOCKTAKING_CORRECTIONS : linked_by
```

Bearer sessions support revocation. Access depends on effective permissions and active warehouse scope. Financial evidence requires additional grants, and blind counts restrict access to expected stock. Transfer and adjustment posting use transactional updates, deterministic locking and idempotent replay. Independent approval applies where required. Moving weighted-average valuation uses authoritative scale-12 value and immutable posting evidence.

[Authorization matrix](backend/docs/AUTHORIZATION_MATRIX.md) · [Inventory valuation policy](backend/docs/INVENTORY_VALUATION_POLICY.md)

## Run locally

Install JDK 21, Docker with Compose, PowerShell, and OpenSSL or an equivalent RSA key generator. From the repository root, create a local key pair if none exists. Keep the keys in the ignored `backend/secrets/` directory.

```powershell
if ((Test-Path backend/secrets/jwt-private.pem) -or (Test-Path backend/secrets/jwt-public.pem)) {
    throw 'A JWT key already exists. Reuse the pair or restore the missing key.'
}
New-Item -ItemType Directory -Force backend/secrets | Out-Null
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out backend/secrets/jwt-private.pem
openssl pkey -in backend/secrets/jwt-private.pem -pubout -out backend/secrets/jwt-public.pem
```

Copy [`.env.example`](.env.example) to the ignored root `.env` if one does not exist. Set `DB_PASSWORD` to the password of the existing PostgreSQL role, or choose a local password for a new volume. Use single quotes around a literal Compose value that contains a dollar sign. Changing the file does not update an initialized PostgreSQL role.

```powershell
docker compose up -d postgres
```

For host startup, set `DB_PASSWORD` in the launching PowerShell session through your local credential provider. Compose reads its own `.env` file and the host process uses its shell environment. Optionally set `DB_URL` and `DB_USERNAME` for a different database. For initial administrator provisioning on a fresh instance, use the optional `APP_ADMIN_*` settings in the [backend environment template](backend/.env.example) and [development guide](backend/docs/DEVELOPMENT_SETUP.md), supplying the password privately and disabling bootstrap afterward.

```powershell
.\backend\run-dev.ps1
```

In another terminal, check `http://127.0.0.1:8080/actuator/health`. To run the backend in Compose instead, use `docker compose up -d --build backend`. For first-time administrator provisioning, the host startup path exposes the bootstrap environment settings directly.

## API and testing

The REST API is under `/api/v1`. See the [API conventions](backend/docs/API_STANDARDS.md), [authentication](backend/docs/API_AUTHENTICATION.md), [reporting API](backend/docs/REPORTING_API_DESIGN.md), and [Postman assets](backend/postman). Import the [Task 11 collection](backend/postman/StockFlow-Task11.postman_collection.json) and [local environment](backend/postman/StockFlow-Task11-Local.postman_environment.json). Sign in with `POST /api/v1/auth/login` and set the environment?s `access_token` locally from the response. Keep exported credentials and session tokens out of Git.

Run the automated suite with Docker running for PostgreSQL integration tests.

```powershell
Set-Location backend
.\mvnw.cmd clean verify
```

The [v0.11.0 acceptance report](backend/docs/TASK11_FINAL_ACCEPTANCE_REPORT.md) records the released artifact, authenticated verification, fingerprint preservation, and session revocation. [Release notes](RELEASE_NOTES_v0.11.0.md)

## Measured performance

These are HTTP medians from isolated local PostgreSQL fixtures. The [benchmark report](backend/docs/TASK11_PERFORMANCE_REPORT.md) documents dataset sizes, warm-up, samples, and query plans.

| Workload | Before | After |
| --- | ---: | ---: |
| Broad purchasing report | 3,090 ms | 32 ms |
| Broad sales report | 2,594 ms | 30 ms |
| Purchasing CSV | 3,905 ms | 159 ms |
| Sales CSV | 2,650 ms | 177 ms |
| Narrow purchasing report | 23 ms | 26 ms |

The broad dashboard completed 30 of 30 requests at a 5.00 s median and 5.18 s P95. Dashboard latency and the narrow purchasing regression remain limitations. The measurements establish no production SLA. The [benchmark runner](backend/scripts/verification/benchmark-phase117.ps1) accepts `-JavaExecutable` and otherwise uses `JAVA_HOME` or `PATH`.

## Roadmap

Task 12 completes the frontend acceptance milestone as an unpublished local release candidate. Task 13 production infrastructure and deployment require separate owner approval, followed by system acceptance for v1.0.0. Supplier returns, customer returns, and posted-document reversal remain conditional v1.0.0 launch requirements. Operational recovery restrictions and infrastructure gates are documented in the candidate acceptance report.
