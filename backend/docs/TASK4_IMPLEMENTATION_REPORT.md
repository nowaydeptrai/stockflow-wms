# Task 4 implementation report

## Phase 4.0 · Catalog foundation and business rules

Phase 4.0 established the catalog design against the code and applied PostgreSQL schema at V16, the Task 3 authorization model and API conventions. Its three deliverables were this assessment, the [catalog business rules](CATALOG_BUSINESS_RULES.md) and the [catalog API inventory and permission design](CATALOG_API_DESIGN.md). Application source, Flyway migrations and existing tests were left as found during that phase. The assessment and results below describe the Phase 4.0 baseline.

## Schema and mapping assessment

All seven tables have identity bigint primary keys, required timestamp columns and nullable created_by and updated_by FKs to users. Each has indexes for the actor FKs. PostgreSQL supplies timestamp defaults and JPA populates its inherited timestamp fields. AuditableEntity models actors as lazy references. Category, unit, product, supplier and customer inherit SoftDeletableEntity and have nullable deleted_at and a required ACTIVE/INACTIVE status, defaulting to ACTIVE. Conversions and barcodes inherit AuditableEntity directly. The seven tables have no optimistic-locking version columns and the seven entities have no @Version field.

| Table and mapping | Fields, constraints and access paths |
| --- | --- |
| categories → Category | Required unique code (60), required name (160), optional parent FK indexed by parent_id. The check prevents a row parenting itself. Longer cycles and parent status require transaction-level checks. Products reference categories. |
| units → Unit | Required unique code (40) and name (120). Products use units as their base and conversions reference both unit endpoints. |
| products → Product | Unique required SKU (80), required name (200), optional category and required base unit, both FK-indexed. Batch and expiry booleans default false. Min stock and prices are required with default zero. Max stock is nullable. All four decimal fields are numeric(20,6). Checks reject NaN, negative values, max below min and expiry without batch tracking. Unique (id, track_batch) supports composite references. V4 fixes expiry tracking after creation and requires an expiry date for applicable batches. |
| unit_conversions → UnitConversion | Optional product and required, distinct unit endpoints. Factor is required, defaults to one and is numeric(24,12), strictly positive and non-NaN. The ordered composite unique key uses NULLS NOT DISTINCT, including global definitions. Both endpoint FKs are indexed, and product_id leads the unique index. The reciprocal pair can still be inserted independently. |
| product_barcodes → ProductBarcode | Required globally unique barcode (128) and required indexed product FK. No associated unit, lifecycle fields or version. |
| suppliers → Supplier | Required unique code (60) and name (200). Nullable email (254), phone (40) and text address. Purchase orders and goods receipts reference suppliers. |
| customers → Customer | Same field lengths and nullability as suppliers, with a separate code namespace. Sales orders and goods issues reference customers. |

Product references also exist in batches, balances, movements, reservations and purchasing, receiving, sales, issuing, transfer and adjustment lines. The composite batch-policy FKs protect existing dependent data. None of those references directly enforces base-unit immutability. Document lines store quantities without a conversion FK or factor snapshot. The existing constraints and indexes cover identity and common joins. Name and substring search and multi-filter performance remain to be measured with a representative dataset.

The catalog module currently has domain mappings and two infrastructure repositories. ProductRepository looks up an exact SKU on an undeleted row. ProductBarcodeRepository looks up an exact barcode whose product is undeleted. Both can return an inactive product, so future operational lookups must explicitly check status. JPA associations are lazy, and no controllers or application services currently expose these tables.

## Task 3 compatibility and design decisions

- Keep the feature-module layout, authenticated bearer session flow, shared response envelope and method-level permissions. Resolve effective grants through Task 3, and keep company-wide catalog permissions independent of warehouse scope. Live catalog-related grants match the Task 3 matrix. The complete seeded matrix is covered by the existing PostgreSQL authorization tests.
- Reuse the existing catalog grants for resource access, barcode mutations and conversion operations. Require explicit field-level authorization for pricing. Phase 4.3 will define new pricing grant names and assignments. No grant was added in Phase 4.0.
- Keep stable identifiers and FKs for historical display. Use deactivation and transactionally append sanitized audit records using the existing system audit infrastructure. Use version checks for stale edits and serialized validation for cross-row invariants. Introduce necessary version and child lifecycle columns in later owning phases with new migrations.
- Use deterministic direct and reciprocal conversion, product scope first, with a single rounding boundary. Global compatibility needs an explicit list of approved pairs. The existing persistence model permits conflicting reciprocal rows and cannot express retirement for conversion or barcode records.
- Existing Task 3 production release conditions still apply, including browser refresh and CSRF, edge rate limiting, least-privilege database roles and audited recovery, refresh retention, and release artifact scanning. See the [Task 3 final acceptance report](TASK3_FINAL_ACCEPTANCE_REPORT.md).

## Verification

Verification ran on 30 November 2026 in the development workspace.

| Check | Observed result |
| --- | --- |
| Maven wrapper clean verify | BUILD SUCCESS, 80 tests, 0 failures, 0 errors, 0 skipped. PostgreSQL-backed suites used Docker Testcontainers. Maven also built the executable JAR. |
| Persistent development database | PostgreSQL 16.16 at localhost:5432/stockflow. A read-only schema inspection found 35 application tables, 16 successful migrations through V16, six roles, 64 permissions, and zero rows in each of the seven catalog tables. |
| Existing development launcher | Started the dev profile with the existing keys and bootstrap disabled. Runtime was Java 21.0.13.1. Flyway validated all 16 migrations and applied none. Hibernate initialized with schema validation enabled. Live metadata confirmed the product expiry, batch expiry and append-only audit triggers. |
| GET /actuator/health | HTTP 200, UP at 127.0.0.1:8080. Backend left running. |
| Administrator compatibility | Login and GET /api/v1/auth/me returned HTTP 200. The live account had ADMIN, 64 effective permissions and global warehouse access. Logout returned HTTP 200, the revoked bearer received HTTP 401, and the database had zero unrevoked admin sessions. |

The regression run covers 13 administration integration tests, 5 bootstrap unit tests, 12 authentication integration tests, 9 authorization integration tests, 13 persistence integration tests, 25 security integration tests, 1 application-context test and 2 warehouse-scope unit tests. The existing Task 3 Postman artifacts were reviewed for local testing conventions. This phase exercised the existing authentication and health APIs. Catalog HTTP and lifecycle tests belong to the phases that implement those endpoints.

Local diagnostic output is in the ignored backend/logs directory under task4-phase40-verify.log, task4-phase40-schema.log and task4-phase40-live.log.

## Phase 4.0 implementation constraints

- Implement and test the proposed concurrency and lifecycle contracts before exposing mutations. Category cycle checks and reciprocal conversion conflict checks require coordination across rows. The current lookup repositories do not enforce active status.
- Conversion retirement, barcode retirement and optimistic versions need migrations in their owning phases. Barcode-to-unit association is currently unavailable. Confirm global unit compatibility rules, pricing authorization and any price visibility requirements before their endpoints are implemented.
- The live catalog is empty, so performance and legacy identifier normalization have yet to be verified against a populated environment. Existing PostgreSQL integrity and Task 3 regression results establish the baseline for the next phase.

## Phase 4.1 · Category management

**Acceptance verdict: PASS for Phase 4.1.** The live baseline before deployment matched Phase 4.0 with PostgreSQL 16.16, 35 application tables, 16 migrations, six roles, 64 permissions and an empty category table. The existing 80-test baseline is preserved. Phase 4.2 has not started.

### Implemented endpoints

| Method | Path | Required permission |
| --- | --- | --- |
| GET | /api/v1/categories | CATEGORY_READ |
| GET | /api/v1/categories/{id} | CATEGORY_READ |
| GET | /api/v1/categories/tree | CATEGORY_READ |
| POST | /api/v1/categories | CATEGORY_MANAGE |
| PUT | /api/v1/categories/{id} | CATEGORY_MANAGE |
| PATCH | /api/v1/categories/{id}/status | CATEGORY_MANAGE |

The service uses explicit method authorization and the current Task 3 session grants. Category access is company-wide. The existing role and permission seeds cover these operations. Requests and responses use DTOs, with Bean Validation, explicit field mapping and the shared response envelope. HTTP DELETE is unavailable under the deactivation policy. See [request and response examples](API_CATEGORY_MANAGEMENT.md).

### Persistence and concurrency

- V17 adds `categories.version bigint NOT NULL DEFAULT 0`. Existing rows get version 0 without changes to their data or relationships. The entity maps the column with JPA @Version. Both change endpoints require the current version, and stale versions and optimistic write conflicts return 409. No-op requests preserve the current version.
- Every category write opens a READ COMMITTED transaction and acquires `pg_advisory_xact_lock(941401, 1)` before looking up hierarchy state. Competing transactions wait, then read the committed hierarchy in subsequent statements. The lock covers validation, write and audit through commit. This serializes independent category writes too, which trades write throughput for a single, easy-to-verify coordination rule.
- Ancestor validation and subtree traversal enforce a 32-level limit, reject cycles and prevent active children from using inactive or deleted ancestors. Deactivation checks active children and active product references. Inactive categories remain available by ID and retain historical product references. The tree loads at most 101 rows in a bounded query, returns at most 100 active nodes and rejects disconnected or over-depth data. List pagination uses a deterministic sort and fetches parent associations without per-row queries.
- A PostgreSQL unique constraint remains the authority for duplicate canonical codes. The API normalizes new identifiers and keeps them immutable. Status, name and parent changes append audit events with the authenticated actor and before/after values in the same transaction. A rollback removes both the change and its audit write.

### Automated and live verification

`.\mvnw.cmd clean verify` returned BUILD SUCCESS with **99 tests, 0 failures, 0 errors, 0 skips**. This includes the 80 existing tests, seven category unit tests and 12 PostgreSQL integration tests. The migration count and route inventory assertions were updated to account for V17 and the six additional handlers while retaining the existing table list and 20 auth-handler checks. PostgreSQL tests exercised lock contention, reciprocal reparenting, concurrent duplicate codes, stale updates, lifecycle and historical reference protection, immediate grant revocation and audit rollback.

| Live check | Result |
| --- | --- |
| Launcher, PostgreSQL and schema | run-dev.ps1 started the dev profile on Java 21.0.13.1. Flyway validated 17 migrations, applied V17 and Hibernate initialized with schema validation. The database retained 35 application tables, six roles and 64 permissions. |
| Health and administrator identity | Health HTTP 200 UP. Login and /api/v1/auth/me HTTP 200 with ADMIN and CATEGORY_MANAGE. |
| Create and read | Root and child creation HTTP 201. Filtered list, detail and tree HTTP 200 with the expected parent-child relationship. |
| Update and lifecycle | Rename, deactivation and reactivation HTTP 200. Duplicate code, stale update and deactivating a parent with an active child each returned HTTP 409. A cycle returned HTTP 422. |
| Authorization and session cleanup | No bearer returned 401. The verification viewer read categories with 200 and received 403 on create. Both sessions were revoked and subsequent bearer requests returned 401. PostgreSQL confirmed zero unrevoked sessions for the administrator and fixture viewer. |
| Audit and fixture cleanup | PostgreSQL confirmed seven category audit rows for the two verification categories with the administrator actor. Both categories and the fixture viewer were deactivated. The backend remains running at 127.0.0.1:8080. |

Verification ran on 30 November 2026. Build and startup logs are under backend/logs as task4-phase41-verify.log and task4-phase41-live.log.

### Files and remaining limitations

- Application source added CategoryController, CategoryModels, CategoryService and CategoryRepository, and updated Category. Database changes are limited to V17.
- Tests added CategoryServiceTests and CategoryIntegrationTests and updated the affected assertions in PersistenceIntegrationTests and SecurityIntegrationTests.
- Documentation added API_CATEGORY_MANAGEMENT.md and updated this report, CATALOG_BUSINESS_RULES.md, CATALOG_API_DESIGN.md, DATABASE_DESIGN.md, DATA_DICTIONARY.md, ENTITY_MAPPING.md and PROJECT_STRUCTURE.md.
- The advisory lock coordinates application writes. Direct SQL imports must preserve normalization, version and hierarchy invariants. Future product writes that attach or activate a category reference must coordinate with category deactivation before committing.
- Live data consisted of dedicated verification records, so large-catalog search performance has not been measured. The paginated list remains available when the tree exceeds its node cap.

## Phase 4.2 · Unit and unit conversion management

**Acceptance verdict: PASS for Phase 4.2.** The verified starting point was PostgreSQL 16.16, 35 tables, 17 migrations, six roles and 64 permissions. Units, conversions and products were empty. The live conflict check found no reciprocal definitions. Phase 4.3 has not started.

### Implemented endpoints

| Resource | Read | Create, update and lifecycle |
| --- | --- | --- |
| Conversions | GET /api/v1/unit-conversions, GET /api/v1/unit-conversions/{id}, GET /api/v1/unit-conversions/quantity | POST /api/v1/unit-conversions, PUT /api/v1/unit-conversions/{id}, PATCH /api/v1/unit-conversions/{id}/status |

All routes reuse UNIT_READ or UNIT_MANAGE. Product scope also requires PRODUCT_READ for reads or PRODUCT_UPDATE for writes. Lists restrict product-scoped rows at query time, and services check current session authorities. Catalog access is company-wide. [API contracts, filters and examples](API_UNIT_MANAGEMENT.md)

### Behavior, persistence and concurrency

- Unit codes are trimmed, canonicalized to uppercase ASCII, immutable and reserved. Units are deactivated only when no active products or conversions depend on them. Inactive rows and existing FKs preserve history.
- The global allowlist approves unordered pairs by canonical unit code. The default pairs are G/KG, L/ML and CM/M. Product definitions require an active product with its base unit as one endpoint. Product-specific definitions take precedence, with a retired definition blocking fallback. Otherwise an approved global pair can be used. Identity requests validate the unit and any product and need no definition.
- Direct calculations multiply by the stored BigDecimal factor. Reciprocal calculations divide by it. Inputs use numeric(20,6), factors numeric(24,12), and outputs round once to six places with HALF_UP. The service returns the stored factor, direction, applied definition ID and version. Results outside the quantity range, including nonzero values rounded to zero, fail explicitly.
- V18 adds versions to units and conversions, plus conversion status and a unique unordered-pair index with NULLS NOT DISTINCT. Retired pairs stay reserved. A conflicting pre-existing reciprocal pair causes V18 to stop with the conflicting IDs, preserving existing rows. The original 17 migrations were not edited.
- JPA @Version advances on material updates. Both change endpoints require the current version. Stale or duplicate writes return 409. Unit and conversion writes acquire PostgreSQL transaction lock (941401, 2) under READ COMMITTED before checking dependencies and writing. The lock serializes all catalog unit writes. Quantity preview uses one read snapshot. Business writes and audit events commit together.

### Automated and live verification

`.\mvnw.cmd clean verify` returned BUILD SUCCESS with **109 tests, 0 failures, 0 errors, 0 skips**. This preserves all 99 existing tests and adds three decimal and validation unit tests and seven PostgreSQL Testcontainers integration tests. PostgreSQL coverage includes scope precedence, direct database reciprocal uniqueness, rounding inputs, dependency protection, competing writes, permission revocation and transactional audit rollback.

| Live check | Observed result |
| --- | --- |
| Database and startup | The existing dev launcher applied V18 and validated all 18 migrations. Hibernate validated the updated schema. PostgreSQL retained 35 application tables, six roles and 64 permissions. |
| Health and compatibility | Health returned 200 UP. Administrator login, /api/v1/auth/me and the existing category tree returned 200. |
| Unit endpoints | Creation returned 201. Filtered list, detail and rename returned 200. A stale edit returned 409. |
| Conversion endpoints | Creation returned 201. List, detail, factor update, retirement and both previews returned 200. The fixture multiplied 1.234567 to 1234.567 and recovered 1.234567 by division. |
| Negative cases | Zero factor returned 400. A same-unit definition and retired preview returned 422. Reciprocal duplicate, stale conversion update and unit deactivation with an active conversion returned 409. |
| Authorization | Missing bearer returned 401. The verification viewer could read units with 200 and was denied conversion creation with 403. Revoked administrator and viewer bearers returned 401. |
| Audit and cleanup | PostgreSQL confirmed eight unit and conversion events with the administrator actor. The two units, conversion and viewer were retired or deactivated. Both accounts had zero unrevoked sessions. The backend was restored to its default pair approvals and left running on 127.0.0.1:8080. |

The live run on 30 November 2026 used a temporary explicit pair approval for two dedicated units, preserving the real unit code namespace. Product-specific scenarios used isolated PostgreSQL tests. Build and runtime logs are in backend/logs under task4-phase42-verify.log, task4-phase42-live.log and task4-phase42-final-live.log.

### Files and next-phase requirements

- Added UnitController, UnitModels, UnitService, UnitCatalogSupport, UnitConversionService, QuantityConversionService, UnitRepository and UnitConversionRepository. Updated Unit, UnitConversion and ProductRepository. Added V18.
- Added QuantityConversionServiceTests and UnitIntegrationTests. Updated the existing migration-count and API-route assertions to reflect the added migration and 11 handlers.
- Added API_UNIT_MANAGEMENT.md and updated this report, CATALOG_BUSINESS_RULES.md, CATALOG_API_DESIGN.md, DATABASE_DESIGN.md, DATA_DICTIONARY.md, ENTITY_MAPPING.md, ERD.md and PROJECT_STRUCTURE.md.
- Phase 4.3 product writes that affect both protections must take category lock (941401, 1) before unit lock (941401, 2). Recheck active category and unit references within that transaction. Block product deactivation or base-unit changes that would leave incompatible active definitions, or retire the definitions through an audited operation first.
- The allowlist controls compatibility at the application boundary. Operators must keep it consistent across instances and retire affected definitions before removing an approval. Direct SQL writers must preserve application lifecycle invariants. Large-catalog throughput has not been measured.
- Future document and inventory phases must snapshot entered quantity and unit, the applied conversion ID and version, stored factor and direction, and resulting base-unit quantity where reconstruction is needed. Existing document quantities and inventory values are unaffected by this phase.

## Phase 4.3 · Product management

**Acceptance verdict: PASS for Phase 4.3.** The verified baseline had 18 migrations, 35 application tables, six roles, 64 permissions, no products and HTTP 200 UP. Phase 4.4 has not started.

### Implemented endpoints and authorization

| Method | Path | Permission |
| --- | --- | --- |
| GET | /api/v1/products | PRODUCT_READ |
| GET | /api/v1/products/{id} | PRODUCT_READ |
| GET | /api/v1/products/sku/{sku} | PRODUCT_READ |
| POST | /api/v1/products | PRODUCT_CREATE |
| PUT | /api/v1/products/{id} | PRODUCT_UPDATE |
| PATCH | /api/v1/products/{id}/status | PRODUCT_DELETE to deactivate, PRODUCT_UPDATE to reactivate |

Routes are company-wide and use Task 3 effective grants. The shared response envelope wraps explicit DTOs. V20 adds PRODUCT_COST_UPDATE, PRODUCT_PRICE_READ and PRODUCT_PRICE_UPDATE for ADMIN only. Reference cost visibility reuses INVENTORY_COST_READ, held by ADMIN and ACCOUNTANT. Sale price visibility uses PRODUCT_PRICE_READ. Both require PRODUCT_READ, including when returning a mutation response. The underlying route grant and a matching financial write grant are required for a non-null pricing input. Unprivileged responses omit both price fields. Omitted or null pricing fields preserve prices on edit and default to zero on create. Price-based filters and sorts are unavailable.

### Data integrity and integration

- V19 adds a bigint version defaulted to zero and mapped with JPA @Version. Existing rows retain their data. Both update endpoints require the current version and reject stale changes with 409. PostgreSQL SKU uniqueness remains the authority for concurrent duplicates. Canonical SKUs are immutable and remain reserved when a product is inactive.
- Product writes acquire category advisory lock (941401, 1) followed by unit and conversion advisory lock (941401, 2) under READ COMMITTED. Updates and status edits then select the product row FOR UPDATE before dependency checks. Category and unit deactivation already read active product dependencies under their corresponding locks. The conversion writer holds the unit lock while checking product status and base-unit eligibility. The common ordering prevents conflicting catalog decisions across transactions.
- New or active products require an active base unit and an active category when one is supplied. Reactivation rechecks both references and tracking. Retire active product-specific conversions before changing product status. A base-unit change may preserve a compatible active conversion only when the new unit remains an endpoint. Retired definitions remain available as history and are revalidated before reuse.
- Any batch, stock balance, movement, reservation or purchasing, receiving, sales, issuing, transfer or adjustment line blocks a base-unit or batch-policy change. This includes zero balances and noncompleted documents. Deactivation preserves historical references, barcodes, stored quantities and valuation. The existing V4 trigger fixes expiry tracking after creation. The service rejects expiry without batch tracking or changing expiry on an existing product before writing.
- The service audits creation, detail edits, category and unit changes, tracking changes, pricing changes and status transitions in the business transaction. General before/after payloads exclude price fields. Pricing events carry the changed field through their action and the resulting version, without amounts.
- Listings load associations with an entity graph and apply deterministic allowlisted sorting. A live EXPLAIN used the existing category FK index for a category-filtered substring query. SKU uniqueness and the base-unit FK already have indexes. Leading-wildcard text search can scan candidate rows and has not been benchmarked at catalog scale.

### Automated and live verification

`.\mvnw.cmd clean verify` passed **119 tests, 0 failures, 0 errors, 0 skips**, preserving the existing 109 tests. Added two product unit tests and eight PostgreSQL Testcontainers integration tests covering validation, precision, historical references, authorization, competing edits, cross-resource lifecycle races and transactional rollback.

| Live check | Observed result |
| --- | --- |
| Startup and database | run-dev.ps1 started the backend. Flyway applied V19 and V20 and validated 20 migrations. Hibernate initialized with schema validation. PostgreSQL has 35 application tables, six roles and 67 permissions. |
| Admin and resources | Health, administrator login and identity returned 200. Category, two units, product and product conversion returned 201. Product detail, normalized SKU lookup, filtered list, update and conversion preview returned 200. Two packs at factor 24 returned 48 base units. |
| Negative and lifecycle checks | Missing relationships returned 404. Invalid thresholds and an expiry edit returned 422. Duplicate SKU, stale version and active dependencies returned 409. Retiring the conversion allowed product deactivation and reactivation with 200. |
| Pricing | An editor with PRODUCT_READ and PRODUCT_UPDATE saw neither price in detail, list or SKU results. An ordinary edit returned 200, both price submissions returned 403, and an administrator read back the preserved amounts. An unauthenticated read returned 401. |
| Audit and cleanup | PostgreSQL confirmed ten product audit rows for the administrator and editor without price keys. Product, conversion, category, units and editor were left inactive. The editor was detached from the temporary role and the role was removed. Both verification sessions were revoked, and revoked bearers returned 401. The backend remains UP on 127.0.0.1:8080. |

Verification ran on 30 November 2026. Build and startup logs are under backend/logs as task4-phase43-verify.log and task4-phase43-live.log. [API contract and examples](API_PRODUCT_MANAGEMENT.md)

### Changed files and next-phase requirements

- Added ProductController, ProductModels and ProductService. Updated Product, ProductRepository and UnitConversionRepository. Added V19 and V20.
- Added ProductServiceTests and ProductIntegrationTests. Updated the existing migration, registry and route inventory assertions for this phase.
- Added API_PRODUCT_MANAGEMENT.md. Updated this report, CATALOG_BUSINESS_RULES.md, CATALOG_API_DESIGN.md, API_CATEGORY_MANAGEMENT.md, API_UNIT_MANAGEMENT.md, AUTHORIZATION_MATRIX.md, DATABASE_DESIGN.md, DATA_DICTIONARY.md, ENTITY_MAPPING.md, ERD.md and PROJECT_STRUCTURE.md.
- Barcode operations in Phase 4.4 must preserve product identity, keep inactive products out of operational lookup, and preserve the pricing visibility policy. Any write whose eligibility depends on product lifecycle must coordinate with the product row lock and recheck state before commit. Future document and inventory writers must likewise recheck eligibility after locking the product.
- Bulk catalog throughput and search on large datasets remain unmeasured. The shared catalog advisory locks serialize product writes with category and unit writes. Direct SQL writers must follow the same application invariants.

## Phase 4.4 - Barcode management

Phase 4.4 implements five endpoints on the existing branch at checkpoint PRIVATE-RELEASE-LEDGER. Barcode definitions identify products directly. [Barcode routes, contracts and examples](API_BARCODE_MANAGEMENT.md)

| Method and path | Required permission |
| --- | --- |
| GET /api/v1/products/{id}/barcodes | PRODUCT_READ |
| POST /api/v1/products/{id}/barcodes | PRODUCT_UPDATE |
| PUT /api/v1/products/{id}/barcodes/{barcodeId} | PRODUCT_UPDATE |
| PATCH /api/v1/products/{id}/barcodes/{barcodeId}/status | PRODUCT_UPDATE |
| GET /api/v1/products/barcode?barcode={value} | PRODUCT_READ |

- Barcode values are case-sensitive JSON strings. Surrounding Java whitespace is stripped, leading zeros and internal characters are preserved, and the result must contain 1 to 128 Unicode code points. ISO controls and malformed Unicode are rejected. The lookup receives one percent-encoded query value.
- Identifiers and ownership are immutable. PostgreSQL keeps the global unique reservation across retirement. PUT verifies the current identifier and version. Corrections retire the old definition and register a new one. PATCH changes status and advances the optimistic version. Stale versions return 409 and incorrect nested owners return 404.
- Registration and reactivation require an active product. Administrative listing includes retired barcode definitions for inactive products. Operational lookup includes the product base unit and tracking configuration and returns 404 for ineligible definitions or products. Product status changes preserve independent barcode status.
- Packaging-unit association would require cross-resource eligibility checks when units, base units, conversion definitions or products change. Definitions remain product-level. Quantity conversion and snapshots belong to operational flows that accept quantities in alternate units.
- Barcode writes acquire the existing product row lock before checking state or loading a barcode definition. They take no category or unit advisory locks. The database unique constraint handles between-product races. Registration, retirement and reactivation audit allowlisted values with the actor and IDs in the same transaction.
- Barcode DTOs omit financial values for all callers. The Phase 4.3 Product Management grants and assignments remain in effect. V20 grants PRODUCT_COST_UPDATE, PRODUCT_PRICE_READ and PRODUCT_PRICE_UPDATE to ADMIN. Reference cost visibility also uses the existing INVENTORY_COST_READ grant.
- V21 adds status and version with defaults ACTIVE and 0 plus status and canonical-value checks. It preserves the original table, product FK index and global unique constraint. A noncanonical legacy value blocks the migration and is preserved for explicit review.

**Acceptance verdict** PASS. Authenticated live verification run P44-4A8AAD743420 completed successfully against the persistent development database.

### Verification on 1 December 2026

The live PostgreSQL 16.16 database was at V20 with an empty product_barcodes table. StockFlow started via run-dev.ps1, validated 21 Flyway migrations, applied V21 and initialized Hibernate with schema validation. The final live inventory contains 35 application tables, 21 migrations, six roles and 67 permissions. Health returned HTTP 200 UP at 127.0.0.1:8080. All five barcode routes returned HTTP 401 when called without credentials. Run P44-4A8AAD743420 verified login as administrator 20, barcode registration, lookup, authorization, lifecycle and price omission. PostgreSQL confirmed six committed audit events and inactive fixtures. Both verification sessions were revoked and their bearers returned 401.

The final Maven clean verify run passed 125 tests with zero failures, errors or skips. This includes 119 existing cases, four new PostgreSQL Testcontainers integration cases and two new normalization unit cases. The barcode integration cases verified competing registrations and status changes, product deactivation races, permission revocation, price omission, committed audit content and rollback. Logs are under backend/logs as task4-phase44-verify.log and task4-phase44-live.log.

### Interactive live verification

From the repository root in the VS Code PowerShell terminal, run:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\archive\task4\verify-phase44-live.ps1
```

The verifier prompts for the password of the existing local administrator and checks the authenticated identity against admin user ID 20. It uses the loopback API and the stockflow-db Docker container for read-only PostgreSQL assertions. Each run uses its own fixture prefix. The verifier checks audit rows and fixture status, deactivates its fixtures, logs out both verification sessions and checks that their bearers return 401. It records only check results and fixture IDs in backend/logs/task4-phase44-live-P44-*.log.

The follow-up Maven clean verify run passed 125 tests with zero failures, errors or skips. The verifier passed PowerShell parsing and an anonymous HTTP and read-only PostgreSQL smoke test. The authenticated results are recorded above.

### Changed files

- Added BarcodeController, BarcodeModels, BarcodeService, V21__add_product_barcode_lifecycle.sql, BarcodeServiceTests and verify-phase44-live.ps1.
- Updated ProductBarcode, ProductBarcodeRepository, ProductIntegrationTests, PersistenceIntegrationTests and SecurityIntegrationTests.
- Added API_BARCODE_MANAGEMENT.md. Updated this report, CATALOG_BUSINESS_RULES.md, CATALOG_API_DESIGN.md, API_PRODUCT_MANAGEMENT.md, API_UNIT_MANAGEMENT.md, AUTHORIZATION_MATRIX.md, DATABASE_DESIGN.md, DATA_DICTIONARY.md, ENTITY_MAPPING.md, ERD.md and PROJECT_STRUCTURE.md.

## Phase 4.5 - Supplier and customer management

**Acceptance verdict** PASS. Authenticated verification run P45-09E3F024D687 passed against the persistent development database.

### Delivered

- Added five routes per resource under /api/v1/suppliers and /api/v1/customers. GET collection and detail use the respective READ grant. POST, PUT and PATCH /{id}/status use the respective MANAGE grant. The catalog now exposes 38 routes. ADMIN manages both resources. ACCOUNTANT and WAREHOUSE_MANAGER have both read grants. No warehouse assignment is required. [Routes and examples](API_PARTNER_MANAGEMENT.md)
- Codes are trimmed, uppercased ASCII identifiers with a 60-character limit and immutable after creation. Each table independently reserves canonical codes across active, inactive and soft-deleted rows. Duplicate and stale writes return 409.
- Names are required and limited to 200 characters. Optional email, phone and address are trimmed and blank values become null. Email is validated, phone strings preserve leading zeros and international prefixes, and address is capped at 2,000 characters. Address permits line breaks and tabs. Listings support literal case-insensitive code, name, email and phone search, status filtering, bounded pages and allowlisted sorting.
- Partner deactivation preserves all referenced documents, including drafts. Administrative detail can resolve inactive partners. Current code and IDs persist through reactivation. Future document writers must lock the partner row and recheck active, undeleted status before assigning a new partner. Approval and posting rules for existing drafts and immutable document snapshots belong to those workflows.
- V22 adds version bigint with default 0 to both existing partner tables and a canonical unique index per table. Legacy spelling is preserved. Canonical collisions stop the migration. All 21 prior migrations and existing document foreign keys remain intact.
- PUT and PATCH serialize per partner row and use JPA @Version. Creation relies on database uniqueness across concurrent requests. Mutations and their append-only audit records commit together. Audit payloads contain actor, identity, state, field names and contact-presence flags. Raw contact values are omitted. Existing AUDIT_READ grants remain in place.
- Large-catalog search performance remains unmeasured. Barcode-to-packaging-unit association stays deferred. Future operations must snapshot applied unit conversions. Task 3 production-hardening requirements remain applicable.

### Verification on 1 December 2026

- Maven clean verify passed 134 tests with zero failures, errors or skips. The suite includes all 125 existing cases, seven PostgreSQL Testcontainers partner cases and two normalization unit cases. PostgreSQL cases verified normalization, separate namespaces, legacy collision protection, both resources' concurrent duplicates and stale writes, lifecycle and document-reference preservation, permission separation and revocation, redacted audit data and audit rollback.
- The latest backend started with run-dev.ps1. Persistent PostgreSQL 16.16 validated 22 Flyway migrations and applied V22. Hibernate initialized with schema validation. The live inventory contains 35 application tables, 22 successful migrations, 6 roles and 67 permissions. Health returned HTTP 200 UP and all ten anonymous partner requests returned HTTP 401. Both partner tables were empty at deployment.
- The interactive verifier passed PowerShell parsing and smoke checks of its HTTP and PostgreSQL helpers. It uses the existing admin account (ID 20), masked password entry, dedicated partners and test accounts, and two generated permission roles for grant isolation. It removes only those fixture roles, deactivates the fixture records, checks audit and cleanup in PostgreSQL and revokes the verification sessions. Run P45-09E3F024D687 authenticated administrator 20, verified both partner lifecycles and grant separation, confirmed five committed audit events per resource, deactivated both partners and all three fixture users, removed temporary roles and revoked all verification sessions. [Interactive command](API_PARTNER_MANAGEMENT.md#live-verification)
- Logs are under backend/logs as task4-phase45-verify.log, task4-phase45-startup.log and task4-phase45-live-P45-*.log after an interactive run.

### Changed files

- Added SupplierController, CustomerController, SupplierService, CustomerService, SupplierRepository, CustomerRepository, PartnerModels and PartnerSupport. Updated Supplier and Customer.
- Added V22__add_partner_versions_and_canonical_code_indexes.sql, PartnerIntegrationTests, PartnerModelsTests and verify-phase45-live.ps1. Updated existing route-count and migration-count assertions.
- Added API_PARTNER_MANAGEMENT.md. Updated this report, CATALOG_BUSINESS_RULES.md, CATALOG_API_DESIGN.md, AUTHORIZATION_MATRIX.md, DATABASE_DESIGN.md, DATA_DICTIONARY.md, ENTITY_MAPPING.md, ERD.md and PROJECT_STRUCTURE.md.

Phase 4.6 final acceptance requires an end-to-end catalog run, security and transaction audits, full regression, Postman artifacts and a final acceptance report under Task4.md.

## Phase 4.6 - Catalog integration and acceptance

Phase 4.5 passed authenticated verification under P45-09E3F024D687. The final regression run passed 134 tests with zero failures, errors or skips. Live PostgreSQL 16.16 contains 35 application tables, 22 migrations, six roles and 67 permissions. All 38 anonymous catalog calls returned 401. The isolated query benchmark measured 3,400 transactions without errors and found a sequential conversion pair scan. The revised query uses the existing unique index, and all 134 tests passed after the fix. The 99-request Postman collection passed static validation. Authenticated persistent run T4-354A1F674C41 returned RESULT PASS against the loopback backend and stockflow PostgreSQL on port 5432 at V22. It verified all seven catalog resources and 38 routes, administrator 20 and effective grants, viewer pricing protection, concurrency contracts and lifecycle dependencies. PostgreSQL confirmed 11 inactive catalog fixtures, 11 redacted creation audits attributed to administrator 20, and inactive viewer 28. Both verification bearers returned 401 after logout, and neither account had an unrevoked refresh session. Final backend health returned HTTP 200 UP. Conversion pair P95 improved from 0.335 ms to 0.267 ms. The Postman collection was statically validated and was not executed through Postman or Newman.

**Final acceptance verdict** PASS. Approved for continued development. [Final acceptance report](TASK4_FINAL_ACCEPTANCE_REPORT.md)
