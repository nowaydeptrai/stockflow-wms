# Task 4 final acceptance report

**Verdict** PASS. Approved for continued development. Persistent authenticated run T4-354A1F674C41 passed all mandatory checks. Public production release also depends on the outstanding Task 3 hardening items.

## Scope and phase status

| Phase | Result |
| --- | --- |
| 4.0 Catalog foundation | Schema and business rules established |
| 4.1 Categories | Passed implementation, regression and live verification |
| 4.2 Units and conversions | Passed implementation, regression and live verification |
| 4.3 Products and financial fields | Passed implementation, regression and live verification |
| 4.4 Barcodes | Passed authenticated live run P44-4A8AAD743420, audit and cleanup |
| 4.5 Suppliers and customers | Passed authenticated live run P45-09E3F024D687, audit and cleanup |
| 4.6 Integrated acceptance | Passed regression, schema, role and performance audits and the authenticated persistent run |

StockFlow uses Java 21, Spring Boot 4.0.10, JPA with Hibernate, PostgreSQL 16.16, Flyway and the Maven wrapper. The catalog remains inside the modular monolith. Controllers validate and map request shapes, application services enforce grants and transaction rules, repositories access the existing persistence model, and explicit DTOs control serialization.

## Complete catalog endpoint inventory

All paths are relative to /api/v1 and require an authenticated bearer. Read endpoints return 200. POST returns 201 with Location. PUT and PATCH return 200. List and lookup inputs are query parameters. All positive IDs, statuses, page limits, allowlisted sorts, versions and resource-specific DTO bounds follow the linked contracts. The common validation and authentication errors are 400, 401 and 403 as applicable. Missing or ineligible lookups can return 404, duplicate/stale/current-state conflicts return 409, and business-policy violations can return 422. No catalog DELETE is implemented. Mutations that change persisted state audit with the transaction.

| Method | Path | Grant | Request DTO | Response data |
| --- | --- | --- | --- | --- |
| GET | /categories | CATEGORY_READ | query | CategoryPage |
| GET | /categories/{id} | CATEGORY_READ | path | CategoryView |
| GET | /categories/tree | CATEGORY_READ | none | List of CategoryNode |
| POST | /categories | CATEGORY_MANAGE | CreateCategory | CategoryView |
| PUT | /categories/{id} | CATEGORY_MANAGE | UpdateCategory | CategoryView |
| PATCH | /categories/{id}/status | CATEGORY_MANAGE | ChangeCategoryStatus | CategoryView |
| GET | /units | UNIT_READ | query | CatalogPage of UnitView |
| GET | /units/{id} | UNIT_READ | path | UnitView |
| POST | /units | UNIT_MANAGE | CreateUnit | UnitView |
| PUT | /units/{id} | UNIT_MANAGE | UpdateUnit | UnitView |
| PATCH | /units/{id}/status | UNIT_MANAGE | ChangeStatus | UnitView |
| GET | /unit-conversions | UNIT_READ, PRODUCT_READ for explicit product scope | query | CatalogPage of ConversionView |
| GET | /unit-conversions/{id} | UNIT_READ, PRODUCT_READ for product row | path | ConversionView |
| GET | /unit-conversions/quantity | UNIT_READ, PRODUCT_READ when productId is supplied | query | QuantityView |
| POST | /unit-conversions | UNIT_MANAGE, PRODUCT_UPDATE for scoped row | CreateConversion | ConversionView |
| PUT | /unit-conversions/{id} | UNIT_MANAGE, PRODUCT_UPDATE for scoped row | UpdateConversion | ConversionView |
| PATCH | /unit-conversions/{id}/status | UNIT_MANAGE, PRODUCT_UPDATE for scoped row | ChangeStatus | ConversionView |
| GET | /products | PRODUCT_READ | query | ProductPage |
| GET | /products/{id} | PRODUCT_READ | path | ProductView |
| GET | /products/sku/{sku} | PRODUCT_READ | path | ProductView |
| POST | /products | PRODUCT_CREATE plus applicable price write grants | CreateProduct | ProductView |
| PUT | /products/{id} | PRODUCT_UPDATE plus applicable price write grants | UpdateProduct | ProductView |
| PATCH | /products/{id}/status | PRODUCT_DELETE for INACTIVE, PRODUCT_UPDATE for ACTIVE | ChangeStatus | ProductView |
| GET | /products/{id}/barcodes | PRODUCT_READ | query | CatalogPage of BarcodeView |
| POST | /products/{id}/barcodes | PRODUCT_UPDATE | CreateBarcode | BarcodeView |
| PUT | /products/{id}/barcodes/{barcodeId} | PRODUCT_UPDATE | UpdateBarcode | BarcodeView |
| PATCH | /products/{id}/barcodes/{barcodeId}/status | PRODUCT_UPDATE | ChangeStatus | BarcodeView |
| GET | /products/barcode?barcode={value} | PRODUCT_READ | query | LookupView |
| GET | /suppliers | SUPPLIER_READ | query | CatalogPage of PartnerView |
| GET | /suppliers/{id} | SUPPLIER_READ | path | PartnerView |
| POST | /suppliers | SUPPLIER_MANAGE | CreatePartner | PartnerView |
| PUT | /suppliers/{id} | SUPPLIER_MANAGE | UpdatePartner | PartnerView |
| PATCH | /suppliers/{id}/status | SUPPLIER_MANAGE | ChangeStatus | PartnerView |
| GET | /customers | CUSTOMER_READ | query | CatalogPage of PartnerView |
| GET | /customers/{id} | CUSTOMER_READ | path | PartnerView |
| POST | /customers | CUSTOMER_MANAGE | CreatePartner | PartnerView |
| PUT | /customers/{id} | CUSTOMER_MANAGE | UpdatePartner | PartnerView |
| PATCH | /customers/{id}/status | CUSTOMER_MANAGE | ChangeStatus | PartnerView |

Lists default to page 0 and size 20 with size capped at 100. Barcode listing returns both lifecycle states for the owner. The category tree has a 100-node response cap and hierarchy depth of 32. All PUT and status mutations require the current version. Barcode PUT verifies the immutable value and has no material change audit. The other lifecycle and audit rules are documented per endpoint. [Categories](API_CATEGORY_MANAGEMENT.md) · [Units and conversions](API_UNIT_MANAGEMENT.md) · [Products](API_PRODUCT_MANAGEMENT.md) · [Barcodes](API_BARCODE_MANAGEMENT.md) · [Partners](API_PARTNER_MANAGEMENT.md)

## Database, business integrity and concurrency

The persistent inventory has 35 application tables, 22 successful migrations, six roles and 67 permissions. Flyway validated through V22 and Hibernate schema validation completed on the current backend. Metadata inspection covered the seven catalog tables, actor FKs, document FKs, lifecycle checks and version defaults, primary and unique constraints, barcode and partner canonical policies, and conversion pair indexes. Product quantities and pricing use numeric(20,6). Conversion factors use numeric(24,12). The expiry tracking trigger preserves its creation-time setting. Audit rows are append-only. Read-only checks confirmed that all catalog fixtures from the final run were inactive.

- Category and unit advisory lock acquisition follows category, then unit, then product row when applicable. Conversion writers use the unit lock shared with product lifecycle writes. Barcode writes take the product row lock and recheck eligibility under READ COMMITTED. Quantity preview uses a REPEATABLE READ snapshot. Partner writes use separate row locks. JPA versions protect writes and unique constraints arbitrate concurrent insertions.
- PostgreSQL regression tests exercise category hierarchy races, cross-resource category/unit/product eligibility, conversion duplicates and precedence, barcode duplicate and product deactivation races, partner concurrency and both product and partner audit rollback. Future operational writers still need to participate in the lifecycle lock protocol.
- Partner deactivation preserves purchase, receipt, sale and issue records, including drafts. Historical FK preservation was tested in isolated PostgreSQL. The persistent integration scenario uses dedicated catalog fixtures and leaves operational documents untouched.
- V17 through V22 implement catalog-specific changes. Phase 4.6 introduces no schema migration. The existing category, unit and SKU unique constraints reserve stored identifiers. The partner canonical unique indexes also protect trimmed/uppercased legacy equivalents. Barcode values use case-sensitive exact matching with a canonical-storage check and a unique value across lifecycle states.

## Local performance assessment

A disposable PostgreSQL 16.16 container loaded V1 through V22 into an isolated database on Docker Desktop with 16 CPUs and approximately 31 GiB of RAM available to the engine. The development database received no benchmark data. The dataset contained 500 categories, 100 units, 10,000 products, 20,000 barcodes, 1,000 suppliers, 5,000 customers and 450 active product-specific conversions.

Run `python backend/scripts/benchmarks/benchmark-task4.py` from the repository root with Docker and a cached postgres:16 image. Pgbench used prepared statements with 25 warm-up transactions per client per workload. Each timed transaction executed one SQL statement. Measurements include local client and database execution, excluding HTTP, authentication, Hibernate, serialization and Java tree assembly. The query shapes mirror the targeted repository operations. Paginated HTTP requests can additionally issue a count query and resolve session grants.

| Query | Clients | Samples | Median ms | P95 ms | Errors |
| --- | ---: | ---: | ---: | ---: | ---: |
| SKU | 1 | 200 | 0.349 | 0.556 | 0 |
| SKU | 4 | 400 | 0.214 | 0.346 | 0 |
| Barcode | 1 | 200 | 0.128 | 0.385 | 0 |
| Barcode | 4 | 400 | 0.212 | 0.369 | 0 |
| Category tree at response cap | 1 | 200 | 0.668 | 0.913 | 0 |
| Product name | 1 | 200 | 0.671 | 0.933 | 0 |
| Product category | 1 | 200 | 0.157 | 0.382 | 0 |
| Product status | 1 | 200 | 2.415 | 4.110 | 0 |
| Product deep page | 1 | 200 | 3.226 | 4.319 | 0 |
| Supplier search | 1 | 200 | 1.636 | 2.372 | 0 |
| Customer search | 1 | 200 | 7.675 | 10.381 | 0 |
| Customer search | 4 | 400 | 7.896 | 10.842 | 0 |
| Conversion pair before fix | 1 | 200 | 0.146 | 0.335 | 0 |
| Conversion pair indexed | 1 | 200 | 0.124 | 0.267 | 0 |

The run measured 3,400 transactions in total. Each query also ran EXPLAIN ANALYZE with buffer statistics. The exact SKU and barcode reads used their unique indexes. Category-filtered products used the category FK index. Deep pagination scanned the SKU index with incremental sort. Status count used a sequential scan. Literal substring partner search scanned candidates, and customer search had the largest measured latency. The category tree query reads at most 101 eligible rows for its 100-node response cap.

Association-bearing reads use entity graphs for product/category/unit and barcode product/base-unit relationships. Partner reads have no entity associations in their DTOs. Conversion preview performs a bounded set of individual lookups, including a possible fallback. The benchmark did not measure end-to-end N+1 counts or production load. The revised conversion query uses the existing unordered-pair index. The original predicate performed a sequential scan and rejected 449 irrelevant rows. No additional index was required. Raw timings and plans are in backend/logs/task4-phase46-benchmark.json.

## Authorization and pricing

All 67 permission definitions and role assignments were compared with the documented matrix with zero discrepancies. ADMIN holds 67 grants, WAREHOUSE_MANAGER 35, STOREKEEPER 23, WAREHOUSE_STAFF 17, ACCOUNTANT 17 and VIEWER 7. The following groups cover every catalog and related financial/audit grant. [Full matrix](AUTHORIZATION_MATRIX.md)

| Grant group | Roles |
| --- | --- |
| CATEGORY_READ, UNIT_READ, PRODUCT_READ | All six |
| SUPPLIER_READ, CUSTOMER_READ | ADMIN, WAREHOUSE_MANAGER, ACCOUNTANT |
| CATEGORY_MANAGE, UNIT_MANAGE, PRODUCT_CREATE, PRODUCT_UPDATE, PRODUCT_DELETE, SUPPLIER_MANAGE, CUSTOMER_MANAGE | ADMIN |
| INVENTORY_COST_READ | ADMIN, ACCOUNTANT |
| PRODUCT_COST_UPDATE, PRODUCT_PRICE_READ, PRODUCT_PRICE_UPDATE, AUDIT_READ | ADMIN |

Service-boundary checks enforce grants on every catalog operation. PostgreSQL-backed tests cover current-session permission revocation, supplier/customer grant separation, cross-product barcode ownership and warehouse-independent catalog access. Writes accept declared DTO fields, and scoped routes and versioning protect ownership and lifecycle state. Search uses bound parameters, escaped literal wildcards and allowlisted sorts. Page sizes are bounded.

Reference cost visibility requires PRODUCT_READ and INVENTORY_COST_READ. Sale price visibility requires PRODUCT_READ and PRODUCT_PRICE_READ. Their write grants are independent of reads and of the base product operation. Operational barcode lookup omits both. Product audit payloads record price-change indicators and versions without amounts. Partner audits record field names and presence flags without contact values. Regression covered protected field reads and writes, sort restrictions and audit omission. All 38 live anonymous route checks returned 401.

## Regression, live verification and Postman

- The final Maven clean verify run passed **134 tests with zero failures, errors or skips** using PostgreSQL Testcontainers. This preserved the entire baseline. Build succeeded.
- Persistent authenticated run T4-354A1F674C41 returned RESULT PASS. The verifier reached http://127.0.0.1:8080, authenticated the existing admin account (ID 20), matched its effective grants to PostgreSQL, and checked the stockflow database on port 5432 at V22. The sanitized evidence is in backend/logs/task4-live-T4-354A1F674C41.log.
- The run exercised all seven catalog resources and covered category hierarchy, duplicate and stale writes, direct and reciprocal HALF_UP conversion, protected pricing, immutable barcode identity and expiry tracking, partner lifecycle and cross-resource dependencies. The viewer was denied pricing and barcode writes, and both revoked bearers returned 401.
- The verifier confirmed 11 redacted creation audits by actor 20. Read-only PostgreSQL checks reconciled inactive categories 6 and 7, units 6 and 7, products 5 and 6, conversion 4, barcodes 5 and 6, supplier 3, customer 3 and viewer 28. Both administrator 20 and viewer 28 had zero unrevoked refresh sessions. Health returned HTTP 200 UP after cleanup.
- The collection has 14 folders and 99 requests. Static validation parsed literal and templated JSON bodies, compiled Postman JavaScript test/prerequest code, resolved variable prerequisites and verified 38 unique catalog method/path templates with successful cases. Newman was unavailable. Postman execution was not performed. A disposable authenticated PowerShell run (T4-871A9C38BEE6) exercised the shared scenario, verified 11 redacted creation audits and inactive fixture state, and confirmed logout. The PowerShell verifier uses the collection's shared request and assertion definitions and adds fallback cleanup and read-only PostgreSQL audit checks.
- Live verifier, schema, grant and anonymous-request logs reside under the ignored backend/logs directory. [Runner instructions](../postman/TASK4_README.md)

## Defects, limitations and release readiness

The acceptance audit corrected the Phase 4.5 report from pending to PASS after reviewing its successful authenticated log. A medium-severity performance defect in conversion lookup prevented a direct match on the first column of the existing pair index. Separate indexed product and global branches now distinguish equality and null scope. A Windows quoting issue in the live verifier grant comparison was fixed and the isolated flow passed. No critical or high production-code defect was identified in the scope exercised.

Barcodes identify the product directly. Packaging-unit barcodes are deferred. Future operational documents must snapshot entered and applied conversion details and preserve historical quantities. Purchasing and sales must lock and recheck partner eligibility, and inventory workflows must do likewise for product, unit and tracking invariants. The benchmark measures local SQL behavior. Production workload and API capacity remain unmeasured.

Public deployment still requires the browser refresh-cookie and CSRF design, edge rate limiting, least-privilege migration and runtime database roles, administrator recovery and refresh retention procedures, and vulnerability scanning against release artifacts. [Task 3 acceptance](TASK3_FINAL_ACCEPTANCE_REPORT.md)

The release checkpoint is prepared on main, with PRIVATE-RELEASE-LEDGER preserved as the Phase 4.3 ancestor. Ignore checks exclude local RSA keys, logs and Maven outputs. The tracked-path scan found no private-key, local secret, log, target or dump files. The new Postman environment template contains no credential values. Intended Task 4 changes include the Phase 4.4 barcode and Phase 4.5 partner implementation and V21/V22, the final Postman artifacts, the secure live verifier, the isolated benchmark and catalog/acceptance documentation.

## Task 5 preparation

Build warehouse and location master-data APIs on the existing V3 tables. Warehouse code is globally unique. Location code is unique per warehouse, and the location/warehouse composite key protects existing operational relationships. Review existing stock and document FKs before choosing lifecycle dependencies.

Reuse WAREHOUSE_READ, WAREHOUSE_MANAGE, LOCATION_READ and LOCATION_MANAGE with the Task 3 warehouse assignment check and explicit WAREHOUSE_ACCESS_GLOBAL behavior. Define who can create a warehouse before an assignment exists. Specify lock acquisition order and historical reference protection before exposing deactivation. Use Task 4 conventions for stable identifiers, bounded queries, optimistic versions and append-only audit. Acceptance should cover cross-warehouse isolation, grant revocation, safe concurrent mutations, dependency-aware deactivation, preservation of quantities, PostgreSQL regression, and authenticated live cleanup. Task 5 implementation has not started.
