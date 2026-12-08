# Task 6 final acceptance

**Phase 6.8 verdict — PASS. Task 6 overall verdict — PASS.** The implementation is ready for a separately authorized v0.6.0 release and for Task 7 development.

## Baseline and regression

Phase 6.7 run `P67-05CC3BB2C102` passed. The final Maven `clean verify` passed 200 tests, including all 199 baseline tests, with zero failures, errors or skips. The application uses Java 21, Spring Boot 4.0.10, PostgreSQL JDBC 42.7.15 and Tomcat 11.0.29. The PostgreSQL server is 16.16. V27 remains current with 27 successful migrations, 39 application tables, six roles, 67 permissions, eight public Inventory GETs and 56 business endpoints.

The eight inventory tables are `batches` for lot metadata, `stock_balances` for physical and reserved coordinates, `stock_reservations` for source-bound commitments, `stock_movements` for the append-only physical ledger, `inventory_valuation_currency` for the pinned currency, `inventory_valuations` for authoritative warehouse/product pools, `stock_posting_evidence` for immutable conversion and applied-value facts, and `stock_reservation_operations` for immutable operation identity and consumption links.

## Isolated integration

`InventoryQueryIntegrationTests.goldenInventoryLifecycleReconcilesIndependentQuantityAndValue` exercised actual internal posting and reservation services against disposable PostgreSQL. The receipt of 100 units at 70,000 VND used ten packages and a factor of ten. The independently calculated checkpoints were verified against balances, active reservations, the signed ledger, authoritative pool and signed applied value evidence.

| Operation | Physical | Reserved | Available | Inventory value (VND) |
| --- | ---: | ---: | ---: | ---: |
| Receive 100 at 50,000 | 100 | 0 | 100 | 5,000,000 |
| Receive 100 at 70,000 | 200 | 0 | 200 | 12,000,000 |
| Reserve 50 | 200 | 50 | 150 | 12,000,000 |
| Issue 30 | 170 | 50 | 120 | 10,200,000 |
| Release 50 | 170 | 0 | 170 | 10,200,000 |
| Reserve 40 | 170 | 40 | 130 | 10,200,000 |
| Consume 40 | 130 | 0 | 130 | 7,800,000 |
| Deplete 130 | 0 | 0 | 0 | 0 |
| Receive 20 at 80,000 | 20 | 0 | 20 | 1,600,000 |

The reserved issue applied −2,400,000 VND and the depletion applied exactly −7,800,000 VND. Final reconciliation verified 20 units and 1,600,000 VND from zero opening, six movements with posting evidence, four reservation-operation records and ten business audit records. Duplicate reserve, consume and converted receipt requests reused the original effects. Conflicting replay and oversell were rejected. After conversion retirement the historical factor and signed value were preserved, and an authorized valuation read returned the new 80,000 VND average.

The preserved PostgreSQL regressions cover tracked batches, populated balance and availability, authorization and warehouse scope, history immutability and duplicate identity constraints, independent warehouses and balance pools, lifecycle lock waits, reservation races, caller rollback and read snapshots. I67-01 remains closed and the receipt/consumption race passed again. No new production defect was demonstrated. The tested concurrency schedules are bounded.

## Performance and client verification

The disposable benchmark measured 13 SQL cases on up to 40,000 movement rows and 10,000 balances. Sample P95s ranged from 0.155 ms to 1.869 ms. A separate 20-commit service sample measured 102.392 ms median and 147.601 ms P95. HTTP and sustained throughput were outside those measurements. [Benchmark details and limitations](INVENTORY_PERFORMANCE_REPORT.md)

The Inventory Postman collection contains 17 requests. Static checks verified JSON structure, variable references, the eight route shapes, expected statuses and assertion syntax. The structure targets Postman Collection v2.1. The environment leaves credentials blank. Postman CLI and Newman were unavailable. [Collection](../postman/StockFlow-Task6.postman_collection.json) · [Environment](../postman/StockFlow-Task6-Local.postman_environment.json) · [Usage](../postman/TASK6_README.md)

## Persistent verification

The rebuilt backend started at `http://127.0.0.1:8080` against persistent PostgreSQL `stockflow` on `localhost:5432`. Flyway validated all 27 migrations with V27 current. Hibernate initialized with schema validation enabled. Preflight `P68-C3A69225B2E4` recorded anonymous HTTP 401 for Inventory and Valuation, all eight empty inventory fingerprints preserved, and final HTTP 200 UP. The repository-relative sanitized preflight log is `backend/logs/task6-phase68-P68-C3A69225B2E4.log`.

Authenticated run `P68-5FCBCB5E0671` returned `RESULT PASS`. The repository-relative sanitized log is `backend/logs/task6-phase68-P68-5FCBCB5E0671.log`. Administrator `admin` (ID 20) authenticated with the expected inventory, batch, financial and warehouse grants. All eight Inventory read routes were exercised. Five list routes returned HTTP 200 with empty authorized pages and three missing details returned HTTP 404. The product-filtered valuation list returned an empty page with zero active warehouses. Explicit inactive warehouse requests returned HTTP 403, invalid parameters and unsupported selectors returned HTTP 400, and page field allowlists passed. The seven non-financial response contracts were preserved. Isolated PostgreSQL covered populated response fields, denial without cost access and financial warehouse isolation.

All eight persistent inventory fingerprints matched. The verification session family was revoked, the revoked bearer returned HTTP 401 for batch and valuation reads, and final health returned HTTP 200 UP. Populated costing and mutations ran in disposable PostgreSQL.

The final verifier can be rerun from the repository root using the masked administrator prompt.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-phase63-read-local.ps1 -Phase 68
```

## Future workflow requirements

- **Task 7 receiving.** Own document authorization and confirmed source identity. Use persisted header and line IDs for the posting identity. Supply positive base-unit cost in the pinned currency and preserve entered quantity, unit and conversion snapshot. Use existing product, warehouse, location and lot checks. Coordinate all locks before document mutation, then commit documents and inventory together. Retry failures in a fresh transaction and return original evidence on replay.
- **Task 8 issuing.** Validate sales and issue source ownership and grants, availability and warehouse scope. Use stable reservation UUIDs, full release or consumption, and the ordinary issue path for unreserved stock. Use costing at posting time. Commit document transitions, reservation effects, movement, value and audit together. Define cancellation and multi-line lock protocols before enabling document writes.
- **Task 9 transfers and adjustments.** Decide both-leg valuation, adjustment basis, reservation coordination, cancellation and compensating postings before enabling commands. Verify grants and scope at each endpoint and take warehouse and coordinate locks in deterministic order. Hold both legs and approval evidence in one transaction.

## Deferred policy register

| Pending decision | Current behavior | Follow-up |
| --- | --- | --- |
| Partial release and consumption | Full-operation checks reject partial quantities. | Task 8 must approve residual ownership and replay semantics. |
| Automatic reservation expiry | No expiry scheduler mutates stock. | Task 8 must define time, actor and transaction policy. |
| Batch expiry boundaries, near-expiry and FEFO | Dated operational posting fails closed where eligibility is unresolved. Metadata remains readable. | Tasks 7–9 must approve business date, cutoff and allocation policy. |
| Zero-cost receipt and supplier returns | Receipt cost must be positive. Return posting is deferred. | Task 7 must approve cost basis and receipt/return workflow. |
| Customer returns | No return posting operation. | Task 8 must approve inspection, source ownership and cost basis. |
| Transfer, relocation, adjustments and reversals | Internal engine supports receipts and issues under the approved policies. | Task 9 must approve both-leg and compensating valuation rules. |
| Legacy opening valuation | Unknown openings remain insufficient evidence. | Approve an independently substantiated opening and recovery process. |
| Public financial summary and historical-cost routes | Financial access is restricted to the approved valuation list. | Future reporting needs an approved scoped contract. |
| Document conversion snapshots and packaging barcodes | Posting evidence preserves applied conversion. | Tasks 7 and 8 must persist document snapshots, with packaging barcode links requiring separate catalog approval. |

Public deployment still requires browser refresh-token and CSRF design, edge rate limits, least-privilege database roles, audited administrator recovery, refresh-token retention, release-image scanning, monitoring, recovery exercises and production-scale load testing. Already-admitted requests follow the existing grant snapshot. Future multi-line workflows require their own concurrency verification.

## Release assessment

Local `main` and live GitHub `main` both resolve to `PRIVATE-RELEASE-LEDGER`. The existing `v0.5.0` tag points to `PRIVATE-RELEASE-LEDGER`. Remote `v0.6.0` was absent. The Maven artifact version remains `0.0.1-SNAPSHOT`. The later Inventory work remains in the working tree. Logs, build outputs and local RSA material are ignored, and user briefs stay outside the proposed release.

The release adds warehouse-scoped stock and batch reads, atomic inventory posting and reservations, immutable movement and conversion evidence, moving weighted average valuation, protected financial queries and repeatable integration verification. It is ready for a separate, explicitly authorized v0.6.0 release. Public deployment still requires the hardening listed above.

### Proposed release files

- `backend/docs/API_BATCH_MANAGEMENT.md`
- `backend/docs/API_INVENTORY_BALANCE.md`
- `backend/docs/API_INVENTORY_VALUATION.md`
- `backend/docs/API_STOCK_MOVEMENT.md`
- `backend/docs/AUTHORIZATION_MATRIX.md`
- `backend/docs/DATABASE_DESIGN.md`
- `backend/docs/ENTITY_MAPPING.md`
- `backend/docs/INVENTORY_API_DESIGN.md`
- `backend/docs/INVENTORY_BUSINESS_RULES.md`
- `backend/docs/INVENTORY_PERFORMANCE_REPORT.md`
- `backend/docs/INVENTORY_POSTING_INTEGRATION_CONTRACT.md`
- `backend/docs/INVENTORY_READINESS_CONTRACT.md`
- `backend/docs/INVENTORY_SECURITY_CONCURRENCY_AUDIT.md`
- `backend/docs/INVENTORY_TRANSACTION_DESIGN.md`
- `backend/docs/INVENTORY_VALUATION_POLICY.md`
- `backend/docs/PROJECT_STRUCTURE.md`
- `backend/docs/TASK6_FINAL_ACCEPTANCE_REPORT.md`
- `backend/docs/TASK6_IMPLEMENTATION_REPORT.md`
- `backend/postman/StockFlow-Task6.postman_collection.json`
- `backend/postman/StockFlow-Task6-Local.postman_environment.json`
- `backend/postman/TASK6_README.md`
- `backend/scripts/benchmarks/benchmark-task6.py`
- `backend/scripts/verification/verify-phase63-read-local.ps1`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/api/InventoryValuationController.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/api/StockMovementQueryController.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/application/BatchRegistrationService.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/application/InventoryValuationQueryService.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/application/ReservationService.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/application/StockMovementQueryModels.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/application/StockMovementQueryService.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/application/StockPostingService.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/domain/MovingAverage.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/infrastructure/InventoryValuationQueryRepository.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/infrastructure/ReservationTransactionRepository.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/infrastructure/StockMovementQueryRepository.java`
- `backend/src/main/java/com/nguyentandung/stockflow/wms/inventory/infrastructure/StockPostingRepository.java`
- `backend/src/main/resources/db/migration/V26__add_atomic_stock_posting_evidence.sql`
- `backend/src/main/resources/db/migration/V27__protect_reservation_operations.sql`
- `backend/src/test/java/com/nguyentandung/stockflow/wms/inventory/domain/MovingAverageTests.java`
- `backend/src/test/java/com/nguyentandung/stockflow/wms/InventoryQueryIntegrationTests.java`
- `backend/src/test/java/com/nguyentandung/stockflow/wms/PersistenceIntegrationTests.java`
- `backend/src/test/java/com/nguyentandung/stockflow/wms/SecurityIntegrationTests.java`
