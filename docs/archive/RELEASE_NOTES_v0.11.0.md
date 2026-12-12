# v0.11.0 — End Business Backend

StockFlow WMS adds warehouse-scoped reports, dashboard KPIs, and CSV export to its inventory, purchasing, sales, transfer, adjustment, and stocktaking workflows.

- **Reporting.** Nine JSON projections cover stock quantities, valuation, movement history, purchasing, sales, warehouse distribution, batch expiry, stocktaking, and the dashboard. Eight CSV variants share the reporting rules and enforce row and byte limits.
- **Authorization.** Reports honor domain permissions, active warehouse scope, financial redaction, and blind-count confidentiality. Transfer evidence requires access to both warehouses.
- **Release verification.** 437 automated tests and 24 Newman requests and assertions passed. Authenticated run `P118-011FED098AB5` preserved accepted business and audit fingerprints, verified session revocation, and ended with HTTP 200 UP. The release contains 134 business endpoints, 154 v1 handlers, 48 application tables, 42 Flyway migrations, six roles, and 76 permissions.
- **Local measurements.** Broad purchasing and sales report medians fell from 3,090 to 32 ms and 2,594 to 30 ms. Their CSV medians fell from 3,905 to 159 ms and 2,650 to 177 ms. The broad dashboard completed all 30 samples at a 5.00 s median and 5.18 s P95. Narrow purchasing increased from 23 to 26 ms. These measurements describe isolated local fixtures.
- **Remaining work.** The frontend is a scaffold and production hardening remains pending. Supplier returns, customer returns, and posted-document reversal remain conditional v1.0.0 launch requirements.

Release commit `PRIVATE-RELEASE-LEDGER`. See the [accepted release manifest](../../backend/docs/TASK11_RELEASE_MANIFEST.md) and [performance report](../../backend/docs/TASK11_PERFORMANCE_REPORT.md).
