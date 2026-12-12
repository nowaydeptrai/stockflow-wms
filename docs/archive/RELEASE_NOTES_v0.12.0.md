# v0.12.0 release notes — DRAFT

Local candidate: **0.12.0-rc.1**, 2026-12-09. Not tagged, published or deployed. Owner approval is required before release operations.

StockFlow now provides an authenticated industrial warehouse workspace across 23 modules: catalog and warehouse management, inventory and valuation, purchasing and partial receiving, sales reservations and partial issuing, transfers, adjustments, blind stocktaking and independent review, linked corrections, operational audit, dashboard, eight reports/CSV variants, and user/role/permission administration.

The frontend integrates all 134 business and 14 administration endpoints, six original authentication operations through accepted browser mappings, and six browser adapters. Backend permissions, warehouse scope, exact decimal evidence and lifecycle rules remain authoritative. Financial visibility and blind-count projections have independent gates. Posting recovery uses durable account/document-bound UUID/version metadata for receipt, issue, transfer and adjustment posting with explicit authoritative replay.

Initial JavaScript is approximately 366 kB, reduced from the accepted 504 kB baseline through lazy feature loading. Node 24 is required; use the existing ignored environment and key material, start `./backend/run-dev.ps1`, then `npm ci` and `npm run dev` from frontend. Default local URL: https://localhost:5173. Production requires a trusted same-origin HTTPS deployment configured separately.

Final evidence, exact sizes/timings, local artifact checksums and inherited/new test distinctions are in the [acceptance report](../../frontend/docs/TASK12_FINAL_ACCEPTANCE_REPORT.md) and [manifest](../../frontend/docs/TASK12_RELEASE_MANIFEST.md). The 441 backend regressions are inherited where source/configuration remained unchanged; they are not newly rerun frontend acceptance tests.

Known medium operational limits remain: loss of browser recovery metadata requires backend reconciliation; reservation/correction uncertainty after closure retains only a UUID guard and requires operator review; stocktaking discovery/general editing and some forensic references are limited by current APIs; administrative full replacements have no optimistic versions; broad reports can be slow and separate JSON/CSV requests can observe different snapshots. No unsupported discovery, retry, clear-guard or reversal endpoint was invented.

Task 13 remains a separate gate for trusted TLS/HSTS, network isolation, secrets, deployment, backups/restore, monitoring/retention and realistic load/system acceptance. Returns and posted-document reversal retain their inherited conditional v1.0 launch scope. This draft does not authorize production launch.
