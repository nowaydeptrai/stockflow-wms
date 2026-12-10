# StockFlow WMS frontend

The private v0.12.0-rc.1 candidate provides the complete Task 12 operational workspace. Spring Boot owns permissions, warehouse scope, authoritative metrics and business rules. See the [final acceptance report](docs/TASK12_FINAL_ACCEPTANCE_REPORT.md) and [release manifest](docs/TASK12_RELEASE_MANIFEST.md) for verification, local artifacts and launch restrictions.

Use Node 24 LTS (verified with 24.22.3). From this directory, bootstrap the pinned
pnpm distribution once into a new local directory, then start the frontend:

```powershell
node docker/install-pnpm.cjs ../.temp/frontend-tools/pnpm
$env:Path = "$(Resolve-Path ../.temp/frontend-tools/pnpm);$env:Path"
pnpm install --frozen-lockfile
pnpm run dev
```

Open https://localhost:5173. Vite serves HTTPS with a local development certificate, then proxies /api to the loopback backend. Production uses a trusted HTTPS ingress.

Run `pnpm run typecheck`, `pnpm run lint`, `pnpm test`, `pnpm run build` and
`pnpm run test:e2e`. The bootstrap refuses to overwrite an existing installation;
reuse its executable or choose a new directory for an upgrade. On Linux, add that
installation directory to `PATH` instead of using the PowerShell assignment.
`pnpm-lock.yaml` is the install/audit lockfile; its two YAML documents include both
the package manager and application dependencies. `package-lock.json` is retained
as the historical migration baseline, not an installation input. The pnpm import
preserved all 227 application package/version pairs. Do not regenerate dependencies
with npm or use unsupported overrides.

The live Playwright check uses an existing test account from the local credential provider. Its environment variables, startup steps and cleanup contract are in the [development setup](../backend/docs/DEVELOPMENT_SETUP.md#phase-121-local-browser-development).

See [architecture](docs/FRONTEND_ARCHITECTURE.md), [API coverage](docs/FRONTEND_API_COVERAGE.md) and [browser security](docs/FRONTEND_SECURITY_DESIGN.md).

For disposable transfer/adjustment integration verification, use Node 24 and run from the repository root:

```powershell
./frontend/scripts/verify-catalog-isolated.ps1 -NodeExecutable (Get-Command node).Source -Operations
```

This reuses the existing backend against a temporary PostgreSQL V42 database, executes the authenticated Edge workflow, revokes verification sessions and removes disposable resources. It does not use the persistent business database. Preview routes are `/workspace/stock-transfers` and `/workspace/stock-adjustments`.

Run the Task 10 stocktaking/audit acceptance against disposable PostgreSQL V42 with:

```powershell
./frontend/scripts/verify-catalog-isolated.ps1 -NodeExecutable (Get-Command node).Source -Stocktaking
```

Use Node 24. The runner reuses the existing isolated fixture and cleanup contract; it does not mutate the persistent business database. Preview routes are `/workspace/stocktaking` and `/workspace/audit`.

Phase 12.10 administration preview routes are `/workspace/users` and `/workspace/roles`. The latter includes the independently gated permission registry. Run the authenticated administration workflow against disposable V42 (Node 24 and Docker required):

```powershell
./frontend/scripts/verify-catalog-isolated.ps1 -NodeExecutable (Get-Command node).Source -Administration
```

The runner verifies all 14 administration mappings, same-token revocation, password-reset invalidation and redacted audit evidence, then revokes sessions and removes disposable resources. It does not mutate persistent administrator accounts. Existing backend regressions are reused. See the Phase 12.10 implementation report for the exact coverage and remaining API limits.

Phase 12.11 audit reports cover [UI/UX](docs/PHASE1211_UI_UX_AUDIT.md), [security and durable recovery](docs/PHASE1211_SECURITY_AUDIT.md), and [performance](docs/PHASE1211_PERFORMANCE_AUDIT.md). Native lookups are debounced/paginated and posting identity survives reload/closure without storing payloads or credentials. Non-posting unknown outcomes that need a lost quantity/cost payload remain guarded for authoritative reconciliation.

For reproducible cold-load measurements after a production build, from frontend run `node scripts/measure-frontend.mjs before` or `after` using Node 24. Each command uses a temporary preview on 5177 and synthetic responses, writes ignored local evidence and removes its listener. Do not compare results from different builds/conditions as a production benchmark. Production browser regression can use STOCKFLOW_PRODUCTION_E2E=1 and an unused STOCKFLOW_E2E_PORT. Normal owner preview remains https://localhost:5173.
