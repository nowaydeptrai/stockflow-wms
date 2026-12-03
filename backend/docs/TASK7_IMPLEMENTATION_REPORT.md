# Task 7 implementation report

## Phase 7.0 — Purchasing Foundation and Domain Design

**Verdict: PASS.** The design deliverables and P1–P12 policy approval are complete. The approval instruction authorizes Phase 7.1 only.

This phase delivers a schema assessment, decision register, proposed API and lifecycle, security model, conversion and valuation policies, and a transaction and migration roadmap. Production endpoints, schema, entities, repository code, grants, tests and the Task 6 integration contract are unchanged. No purchasing operation was performed against persistent development data.

### Repository and release evidence

Local HEAD and the local tag v0.6.0 resolve to `PRIVATE-RELEASE-LEDGER` with subject `feat(inventory): complete inventory core engine`. The initial working tree contained the untracked task5.md, task6.md and task7.md. The two new files are this report and PURCHASING_FOUNDATION_DESIGN.md. Existing tracked files were unchanged.

The baseline uses Java 21, Spring Boot 4.0.10, PostgreSQL 16, Spring Data JPA/Hibernate, Flyway and Spring Security with RS256. The accepted evidence records PostgreSQL 16.16 for persistent development, PostgreSQL JDBC 42.7.15 and Tomcat 11.0.29. It records 27 successful migrations, 39 application tables, six roles, 67 permissions and 56 business endpoints (38 Catalog, five Warehouse, five Location and eight Inventory). The migration chain in source is V1–V27. The purchasing and receiving packages have no public routes. The design proposes routes only. [Task 6 final acceptance](TASK6_FINAL_ACCEPTANCE_REPORT.md)

### Review and verification scope

Reviewed task7.md in full and consulted task6.md, the Task 6 final and implementation reports, Inventory posting, transactions, valuation, readiness, security/concurrency, business rules and API documents, Catalog and Warehouse rules, and the authorization matrix, database design, data dictionary, entity mapping, ERD and project structure. All referenced documentation paths exist. Inspected the V1–V27 schema chain, the four document entities and shared document mapping, the purchase order repository and inventory JDBC source adapter, catalog and warehouse dependencies, access and audit services, numbering function and representative integration tests. The data dictionary and ERD describe the current schema and the proposed changes are recorded separately in the design.

The existing Surefire XML before the clean build totaled 200 tests with zero failures, errors and skips. The first fresh Maven attempt stopped before compilation due to the sandbox blocking Maven Central. A sandboxed offline attempt could read the host Maven cache but could not acquire its file lock. The escalated offline run reused that cache and the Docker-backed isolated database. Its final result is recorded below.

Persistent evidence is carried forward from Task 6 run `P68-5FCBCB5E0671`, with sanitized log at `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase68-P68-5FCBCB5E0671.log`. The accepted report records all eight Inventory fingerprints preserved, verification-session revocation followed by HTTP 401, and final HTTP 200 UP. Phase 7.0 generated no new persistent run ID and made no fresh persistent health, schema, fingerprint or revocation claim. The design-only phase has no purchasing routes to verify against persistent PostgreSQL.

### Fresh baseline run

From the backend directory, the fresh run used:

```powershell
.\mvnw.cmd -o '-Dmaven.repo.local=C:/Users/PC/.m2/repository' clean verify
```

Maven exited 0 with BUILD SUCCESS in 3:32. Surefire recorded 200 tests passed, zero failures, zero errors and zero skips. Fresh XML is under `C:/Users/PC/Desktop/stockflow-wms/backend/target/surefire-reports`. Testcontainers used PostgreSQL 16.16. Flyway applied all 27 migrations to isolated PostgreSQL, ending at V27. A source count confirms 39 CREATE TABLE statements in V1–V27. Resolved components include Hibernate 7.2.25.Final, Flyway 11.14.1, Spring Security 7.0.9 and Testcontainers 2.0.5. The baseline suites exercised the accepted Inventory and authorization behavior. Purchasing workflow verification begins when the corresponding implementation exists.

### Exit gate and authorization

P1–P12 are approved with the amendments and prerequisites in the foundation design. V15 and the authorization matrix confirm the existing receipt approval code is GOODS_RECEIPT_APPROVE. It applies to pending and confirmed unposted receipt cancellation. Draft receipt cancellation uses GOODS_RECEIPT_UPDATE. The approved financial grants are PURCHASE_COST_READ (ADMIN and ACCOUNTANT) and PURCHASE_PRICE_WRITE (ADMIN). Initial receiving uses existing eligible batch IDs. An operational, authorized pre-registration workflow must be identified before Phase 7.3. Document-level replay requires a finalized canonical request contract before Phase 7.4.

Phase 7.0 meets the design, regression and policy gates. No fresh authenticated persistent run was performed for Phase 7.0.

## Phase 7.1 — Purchase Order Management

### Pre-migration persistent profiling

Read-only aggregates against stockflow on 127.0.0.1:5432 confirmed PostgreSQL 16.16, 27 successful migrations at V27, six roles and 67 permissions. All four purchasing/receipt tables were empty. No purchasing/receipt movements, linked posting evidence, formatted legacy codes, numbering counters for either document type, or pinned inventory currency rows were present. Therefore there were no local rows to adopt or backfill. The migration still preserves unresolved history on other V27 installations. No credentials or business row contents were emitted.

### Implemented contract

The purchase order endpoints are under /api/v1/purchase-orders. POST creates a draft and returns 201 with Location. GET lists scoped orders or reads one by ID. PATCH /{id} edits an existing draft and returns its incremented version. There are four new endpoints, for 60 combined business endpoints. The eight Inventory reads continue under their existing contracts. Approval, cancellation, goods receipt endpoints and posting are outside this phase.

Creation accepts warehouseId, supplierId, optional expectedDeliveryOn, note and lines. A new line requires productId, orderUnitId, positive quantity and positive unitPrice. PATCH requires version. Omitted fields are preserved. clearExpectedDeliveryOn and clearNote remove optional fields. In lines, omit id to add or provide the existing id to edit. removeLineIds removes eligible draft lines. Duplicate operations, foreign line IDs and referenced line changes are rejected. A successful line-only edit advances the same document version. Header creation time serves as order date.

List filters are warehouseId, supplierId, status, code, createdFrom inclusive and createdBefore exclusive. Sort by createdAt, code or status in either direction, with an ID tie-breaker. Pages are zero-based, default to 20 and cap at 100. SQL applies current active warehouse scope and legacy eligibility before list counting and pagination. A hidden detail returns 404, an explicit unassigned warehouse filter returns 403, invalid parameters return 400, a stale version or invalid state returns 409, and business validation returns 422. Standard authentication and response envelopes apply.

Document operations require PURCHASE_ORDER_READ, PURCHASE_ORDER_CREATE or PURCHASE_ORDER_UPDATE respectively plus scope. A move requires scope over both warehouses. PURCHASE_COST_READ adds currency and line price to authorized projections. PURCHASE_PRICE_WRITE guards priced line creation and changes to product, order unit, price or conversion basis. A change of supplier on a priced draft also requires that grant. Quantity-only edits may preserve the approved basis. If the catalog snapshot has drifted, the edit returns 409 until an authorized user explicitly reviews the commercial basis. Financial filters, sorting, aggregates and cost overrides are excluded. Audit events include actor, warehouse, supplier, state, version and line quantities with financial fields omitted.

### Schema and transactions

V28 adds warehouse, currency and line conversion snapshot fields to the existing purchase order tables, an index on warehouse ownership, and the two approved permissions. It preserves existing rows and the 39-table count, and adds no new table or receipt column. Scope and currency must be paired, and a populated line snapshot must be complete, positive and structurally consistent with its conversion direction. A row without warehouse/currency or with incomplete line evidence is excluded from ordinary APIs. The existing purchasing entities remain available to baseline callers. The scoped draft repository uses the existing tables and shared transaction manager directly.

A draft write holds actor and shared unit coordination, then ordered product, supplier and warehouse locks. Edits then lock and recheck the purchase order and its version before changing any line. Master data and permissions are validated through existing authorization and conversion machinery. Number allocation uses V11 in the creation transaction with a DH prefix and the Asia/Ho_Chi_Minh server year. Allocation skips collisions with existing committed codes. Audit commits with document changes. These operations do not invoke stock posting or modify inventory currency, reservations, balances, movements or valuation.

Phase 7.2 will add the approved submission, approval and cancellation transitions and applicable open-PO warehouse lifecycle dependency. Phase 7.3 still needs an approved usable existing-batch pre-registration workflow. Phase 7.4 still needs its exact canonical document replay contract. Short close, inline batch registration, cost overrides and unsupported accounting remain deferred.

### Verification and acceptance

**Phase 7.1 verdict: PASS.** The approved draft-management scope and authenticated persistent verification are accepted. Phase 7.2 has not begun.

The full Maven clean verify finished with 206 passing tests, zero failures, zero errors and zero skips. All 200 baseline cases remain in the suite. The existing persistence and route inventory assertions account for the approved migration, two grants and four new paths while still checking the existing inventory route allowlist. Six new isolated PostgreSQL integration tests cover draft creation and versioning, duplicate product lines, add/remove rollback, scoped access and assignment revocation, financial omission and indirect price protection, conversion drift, legacy exclusion, master-data validation and concurrent numbering. The draft mutation test checks all eight Inventory fingerprints. Maven evidence is in backend/target/surefire-reports and the ignored backend/logs/task7-phase71-clean-verify-final.log.

Persistent stockflow upgraded from V27 to V28 and started with Hibernate schema validation. The host JVM's Asia/Saigon default was rejected by PostgreSQL during the first startup attempt. Starting with -Duser.timezone=UTC resolved it. The explicit Asia/Ho_Chi_Minh document numbering zone is independent of that launch setting. Persistent PostgreSQL confirms 28 successful migrations, 39 application tables, six roles and 69 permissions. The exact new grants are PURCHASE_COST_READ to ADMIN and ACCOUNTANT and PURCHASE_PRICE_WRITE to ADMIN.

Preflight P71-B526CA0F4949 passed at C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase71-P71-B526CA0F4949.log. Anonymous PO, Inventory balances and Inventory valuation calls returned HTTP 401. Initial and final health returned HTTP 200 UP. The 13 purchasing, numbering and Inventory fingerprints matched both the preflight snapshot and the pre-V28 snapshot. All 13 tables had zero rows. The database has zero active warehouses, 24 inactive warehouses and five existing products. Populated authorization and mutation checks were performed in isolated PostgreSQL. No persistent purchasing or stock fixtures were created.

### Final acceptance review

Authenticated run **P71-BD3D6E3701D5** returned **RESULT PASS**. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase71-P71-BD3D6E3701D5.log`. The verifier used the loopback backend at `http://127.0.0.1:8080` and persistent PostgreSQL database `stockflow` at local port 5432. Administrator login and identity returned HTTP 200 for admin ID 20. The expected effective purchasing, warehouse, Inventory, batch and financial grants passed.

The live PO list returned HTTP 200 with an empty authorized page and the expected page fields. PO detail for a missing ID returned HTTP 404. The financial selector and invalid page size returned HTTP 400. Anonymous PO access returned HTTP 401. With zero active warehouses, the verifier confirmed empty authorized Inventory availability and valuation results and HTTP 403 for the tested explicit inactive-warehouse Inventory requests. Populated PO details, warehouse-scope enforcement, financial DTO protection, conversion snapshots and draft writes were verified in isolated PostgreSQL.

All 13 persistent business-data fingerprints were unchanged. Logout returned HTTP 200, the verification session family was revoked, and the verification bearer returned HTTP 401 on PO, Inventory batch and valuation reads. Final backend health returned HTTP 200 UP.

The accepted baseline is 206 passing tests, including all 200 v0.6.0 cases, with zero failures, errors or skips. Persistent PostgreSQL verified 28 successful migrations, 39 application tables, six system roles and 69 permissions. There are four PO endpoints, eight Inventory read endpoints and 60 combined business endpoints. Existing test results and migration evidence were reused for this acceptance review. The review changed documentation only. The release commit and tag remain unchanged, and no changes were staged.

### Phase 7.2 readiness

Authenticated Phase 7.1 acceptance is complete. Phase 7.2 is ready for separate implementation authorization. The approved lifecycle work comprises:

- Submit DRAFT to PENDING_APPROVAL with PURCHASE_ORDER_UPDATE, then approve to CONFIRMED with PURCHASE_ORDER_APPROVE. Recheck warehouse scope and the expected version. Allow the same actor with both grants and record separate submission and approval audit events.
- Revalidate the full snapshot and operational eligibility at submission. Require explicit review of drift and freeze supplier, warehouse, quantities, prices, and conversion facts. Revalidate eligibility on approval without changing the submitted terms.
- Allow authorized cancellation from draft, pending and confirmed only with zero posted fulfillment, no open linked receipts and a reason. Use PURCHASE_ORDER_CANCEL and shared lock ordering. Preserve terminal history and block deactivation of warehouses with applicable open purchase orders.
- Verify edit, submit, approve, cancel and warehouse deactivation races in PostgreSQL. Retain optimistic version checks and atomic audit. Establish zero inventory, movement, reservation and valuation effects for every lifecycle action.

## Phase 7.2 — Purchase Order Lifecycle Management

### Starting baseline and migration justification

HEAD remains the accepted v0.6.0 commit. Phase 7.1 is present in the working tree with authenticated run P71-BD3D6E3701D5 and 206 passing cases. Read-only persistent profiling confirmed stockflow V28, 28 successful migrations, 69 permissions, zero active warehouses, and zero purchase order headers, order lines and goods receipt headers. The pre-V29 comparison captured 13 business-data fingerprints.

V12 already supplies the legal status graph and completed-document protection. It allowed pending or confirmed PO terms and lines to change through direct persistence writes. V29 therefore adds PO-specific header preservation and replaces only the PO line guard with one that locks both old and new parents in ID order and permits changes only under draft parents. It also prevents changes to header terms in the same update that submits or cancels the order. It retains V12 transition checks. V29 adds trigger functions and changes a trigger. It adds no table, column, grant, data update or legacy backfill. Unresolved legacy orders remain excluded by V28 purchasing admission. Any eventual evidence-based adoption of frozen legacy records requires a separately controlled migration.

### API and lifecycle

The four existing purchase order routes remain. The three new operations return HTTP 200 with the same Detail response as the existing draft operations, containing order and lines under the standard ApiResponse envelope. The order contains identity, code, status, version, scope and existing metadata. Lines retain stable identity, quantities, unit and conversion evidence. The existing permission-gated projection omits order currency and line price unless the actor also has PO read and purchasing cost read. There are seven PO routes, eight existing Inventory reads and 63 combined business endpoints.

| Method and path | Required body | Permission | Source and destination |
| --- | --- | --- | --- |
| POST /api/v1/purchase-orders/{id}/submit | version | PURCHASE_ORDER_UPDATE, plus existing UNIT_READ and PRODUCT_READ for catalog resolution | DRAFT to PENDING_APPROVAL |
| POST /api/v1/purchase-orders/{id}/approve | version | PURCHASE_ORDER_APPROVE | PENDING_APPROVAL to CONFIRMED |
| POST /api/v1/purchase-orders/{id}/cancel | version, reason | PURCHASE_ORDER_CANCEL | DRAFT, PENDING_APPROVAL or CONFIRMED to CANCELLED, subject to blockers |

All operations require an authenticated actor, supported document and active warehouse scope. Version is an expected nonnegative integer. Cancellation requires a nonblank reason of at most 500 characters. Invalid request fields return 400, missing authentication 401, missing authority or lost scope at admission 403, invisible or missing document 404, stale version, invalid state, conversion drift or cancellation blockers 409, and invalid dependent business data 422 or the existing catalog missing-resource response. Repeating a successful command with its original version returns 409. Same-actor submission and approval are permitted with both capabilities and are recorded separately. No role grants changed.

Submission validates all persisted lines using the shared catalog resolver and compares definition ID and version, direction, factor, base unit and base quantity for the stored entered unit and quantity. Drift requires an authorized review through the draft API. Approval rechecks active supplier, product, warehouse, order/base units and the retained definition's active status where applicable. An active definition's later factor/version changes do not alter approved historical terms. Both transitions verify pinned currency compatibility and a representable strictly positive cost from the frozen order basis. Header fields and line facts freeze on submission. Cancellation preserves the number, lines and audit history. Inactive supplier or product does not bar otherwise authorized cancellation.

### Transactions, warehouse dependencies and receiving handoff

Submission and approval acquire actor share, shared unit advisory key (941401,2), sorted product rows, supplier share, then warehouse and PO header write locks. They recheck state, version, scope and the candidate line set under these locks. Cancellation takes actor share, warehouse then PO header, without requiring catalog eligibility. It checks open linked receipts in DRAFT, PENDING_APPROVAL and CONFIRMED, and conservatively blocks completed receipts or linked RECEIPT ledger evidence, including a movement associated with a cancelled receipt. Header and available line relationships participate in the lookup. No received quantity is editable or inferred.

The warehouse deactivation path retains its existing lock and blockers. Under that lock it now checks open POs in DRAFT, PENDING_APPROVAL and CONFIRMED. A draft reassignment locks old and new warehouses by ascending ID. Cancellation frees only that PO's dependency. Status, version, actor/time and nonfinancial business audit commit together. No lifecycle action invokes inventory posting or writes inventory, reservations, movements, valuation or fulfillment.

Future receipt writers must take warehouse coordination and the same PO header lock, before receipt header or line writes, and reread PO state and ownership. Receipt posting retains the Task 6 lock order through inventory valuation before document locks. Receipt creation, submission, approval and posting must reject cancelled or otherwise ineligible sources after admission. Both cancellation and receipt posting must check committed receipt/ledger evidence after locking the PO. Read-only reconciliation should use a consistent snapshot of committed evidence. This phase verifies current cancellation and warehouse races. Future receipt writers and their concurrency are Phase 7.3 and 7.4 prerequisites.

### Verification command

The existing verifier supports Phase 72 and checks persistent reads, safe error responses, unchanged business data and revocation of only its own administrator session. Run from the workspace root with a masked local password prompt:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-phase63-read-local.ps1 -Phase 72
```

### Acceptance evidence

**Phase 7.2 verdict: PASS.** Implementation, isolated PostgreSQL verification and authenticated persistent verification are accepted. Phases 7.0 and 7.1 remain PASS.

Maven clean verify succeeded with 218 passing tests, zero failures, errors or skips. All 206 accepted tests remain. The existing persistence and exact route assertions were updated for V29 and the three new route mappings. Twelve additional purchasing scenarios exercised lifecycle and SQL freeze guards, snapshot review and historical preservation, tenant and financial boundaries, cancellation conditions and receipt evidence, warehouse dependencies, caller and audit rollback, concurrent submits and approvals, approval versus cancellation, edit versus submission, warehouse deactivation versus submission and draft reassignment, and real lock waits for conversion and product eligibility changes. The lifecycle inventory test preserved all eight Inventory fingerprints. The suite used isolated Docker PostgreSQL. Results are in backend/target/surefire-reports and backend/logs/task7-phase72-clean-verify.log.

Persistent stockflow applied V29 and initialized Hibernate with schema validation. Preflight P72-C16F657BABE0 verified 29 successful migrations, 39 application tables, six roles, 69 permissions, administrator identity ID 20, anonymous HTTP 401, and final HTTP 200 UP. The 13 persistent fingerprints matched both the preflight snapshot and the pre-V29 snapshot. The preflight made no authenticated request and created no verification session. Its sanitized log is C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase72-P72-C16F657BABE0.log. No persistent business fixtures were created.

Phase 7.2 changed the purchasing controller, models, service and JDBC store, the warehouse dependency query, the shared verifier, purchasing and baseline test assertions, and lifecycle documentation. V29 is the only new migration for this phase. The accepted baseline commit and tag are unchanged, and no files were staged. Phase 7.3 remains gated on separate authorization and approval of an operational pre-registration workflow under P11. Future receipt concurrency is not yet verified.

Authenticated run **P72-8C3985E2AD2D** returned **RESULT PASS** against the loopback backend and persistent stockflow on local port 5432. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase72-P72-8C3985E2AD2D.log`. Administrator login and identity returned HTTP 200 for admin ID 20. Effective purchasing, lifecycle, Inventory, batch, warehouse and financial grants passed. V29 and Hibernate validation were confirmed by the database and startup evidence.

There were zero active warehouses. The authorized PO list returned HTTP 200 with the expected empty page and the missing detail returned HTTP 404. A filter for an inactive warehouse returned HTTP 403. Financial sorting and an invalid page size returned HTTP 400. The three missing-order lifecycle requests returned HTTP 404, a blank cancellation reason returned HTTP 400, and anonymous submission returned HTTP 401. This run checked live reads, safe rejections and page fields. Populated financial projection, conversion, lifecycle mutation, rollback and lock behavior remain covered by isolated PostgreSQL.

The verifier preserved all 13 fingerprints, logged out with HTTP 200, confirmed revocation of the verification session family and rejected the revoked bearer with HTTP 401 for PO, batch and valuation reads. Final health was HTTP 200 UP. The accepted baseline is 218 passing tests including all 206 previous cases, zero failures, errors or skips, 29 migrations, 39 tables, six roles, 69 permissions, seven PO endpoints, eight Inventory reads and 63 combined business endpoints. The accepted suite was reused for this review.

### Phase 7.3 decision required under P11

The Phase 7.3 instruction subsequently approved the dedicated pre-registration endpoint and the restricted ID handoff. [Batch pre-registration options](PURCHASING_FOUNDATION_DESIGN.md#batch-pre-registration-decision-for-phase-73)

## Phase 7.3 — Batch Pre-registration and Goods Receipt Management

### Starting baseline and migration

Local HEAD remains PRIVATE-RELEASE-LEDGER. Phase 7.2 is accepted in the workspace, with 218 passing tests and authenticated run P72-8C3985E2AD2D. Persistent read-only profiling at V29 found zero purchase orders, receipts, receipt lines, receipt movements, batches or receipt numbering counters, and zero active warehouses. The 13 business-data fingerprints were captured before V30. V30 adds receipt snapshots, currency and composite source ownership, and PO-compatible freeze guards to existing V6 tables. It preserves unresolved legacy records, which remain hidden from ordinary receipt access. Previously applied migrations and existing tables are retained.

### Implemented contract

Option A is approved and implemented as POST /api/v1/inventory/batches using existing BATCH_MANAGE and explicit active warehouse authorization. Returns HTTP 200 and the committed ID for new metadata and for exact retries. Conflicting dates return 409. The current service validates exact per-product identity, dates and active tracking. The adapter completes actor share, shared unit, product and then warehouse coordination in one transaction. It rechecks scope before commit and rolls back a new batch and audit on failure. The ID is handed to the receipt preparer. No balance is created and ordinary batch discovery stays unchanged. [Batch API](API_BATCH_MANAGEMENT.md)

Seven Goods Receipt routes cover create, list, detail, draft edit, submit, approve and cancel. An eligible CONFIRMED PO supplies warehouse, supplier, source line and product. V6 ownership and V30 context/snapshot guards enforce the relationships. The PN allocator uses V11 atomically and the Asia/Ho_Chi_Minh server year. Version advances on each successful edit and transition. PENDING_APPROVAL and CONFIRMED terms are frozen. CONFIRMED is unposted. Cancellation follows the approved draft UPDATE versus pending/confirmed APPROVE authority, requires a reason and excludes posting evidence. [Goods Receipt API](API_GOODS_RECEIPT.md)

The receipt keeps original quantity/unit, base quantity, definition identity/version, factor and direction. Submission requires explicit acknowledgment of the exact disclosed packaging changes at the expected version. Phase 7.3 rejects submission on drift and maintains the frozen snapshot on approval. Cost derives from the frozen order price and factor, normalized once to six decimals, and is independent of the receipt packaging. Costs and currency are omitted without the document read and purchasing financial grants. Drafts can record truthful expiry metadata and disclose the blocker. Submission and approval reject batches with an expiry date. Expiry-tracked receiving remains deferred.

Preparation aggregates candidate receipt splits by PO line against ordered base quantity minus verified committed completed receipt movements and evidence. Inconsistent linked history blocks admission for reconciliation. Drafts and other unposted receipts do not reserve or fulfill quantities. No public or internal posting command was added in this phase. Phase 7.4 needs authoritative recheck under posting locks, including full snapshot validation and durable document/line replay.

Operational receipt writers take actor, shared unit, ordered product, supplier, batch, warehouse, ordered location, PO and receipt locks. Cancellation takes actor, warehouse, PO and receipt locks and allows otherwise eligible documents with inactive master data. Audit and document changes are atomic. Existing warehouse/location receipt blockers use the managed header and line states. The pre-register and receipt APIs have no stock, reservation, movement, valuation or fulfillment write paths.

### Endpoint baseline

Seven Purchase Order endpoints, seven Goods Receipt endpoints, eight Inventory reads and one standalone batch registration. The combined business count is 71. The role and permission counts remain six and 69.

### Acceptance evidence

**Phase 7.3 verdict: PASS.** Implementation, isolated PostgreSQL regression and authenticated persistent verification are accepted. Phases 7.0–7.2 remain PASS.

Maven clean verify returned BUILD SUCCESS with 229 passing tests, zero failures, errors or skips. All 218 accepted cases remain and 11 new PostgreSQL scenarios cover authorized exact batch resolution, immutable expiry metadata, batch identity races, warehouse lock recheck and rollback, use of a batch with no balance, source/line/warehouse/location ownership, split quantities, conversion review and frozen acquisition cost, financial and cancellation authorization, lifecycle races, and rollback after a failed audit or caller transaction. Existing proven history and incomplete evidence were verified with isolated fixtures only. The earlier route assertion now expects the approved registration mapping with invalid input returning HTTP 400. The existing migration and route inventory assertions were updated for V30 and the eight new mappings. The expanded test-only fixture login allowance and explicitly expiry-tracked product setup preserve production rate limits and immutability rules. The final build log is backend/logs/task7-phase73-clean-verify-final.log.

The loopback backend applied V30 and initialized Hibernate schema validation against persistent stockflow. Preflight P73-4040EED43493 verified 30 successful migrations, 39 tables, six roles and 69 permissions. Anonymous receipt reads and batch registration returned HTTP 401. Final health was HTTP 200 UP. All 13 persistent fingerprints matched both the preflight baseline and the pre-V30 baseline after projecting the original receipt columns. No persistent business fixtures were created. The preflight opened no verification session. The absolute sanitized log is C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase73-P73-4040EED43493.log.

From the workspace root, the authenticated verifier uses the existing administrator and a masked local prompt:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-phase63-read-local.ps1 -Phase 73
```

Phase 7.3 changes the existing Inventory batch registration service and adds its narrow controller. It adds the receiving controller, DTOs, service, JDBC store, and V30, and shares the existing purchasing acquisition cost calculation. It updates purchasing/Inventory and route/persistence integration tests, the shared verifier, and API, schema, policy and integration documentation. Nothing was staged. Phase 7.4 awaits contract approval and separate authorization. Its prerequisites include documenting the exact canonical document replay contract, full receipt snapshot and outstanding revalidation under posting locks, and integrated multi-line rollback and replay verification.

### Final authenticated acceptance

Authenticated run **P73-0DA7C3D70F4F** returned **RESULT PASS**. Absolute sanitized log: C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase73-P73-0DA7C3D70F4F.log. Administrator login and identity returned HTTP 200 for admin ID 20 with expected purchasing, lifecycle, receipt, Inventory, batch, warehouse and financial grants. The database was stockflow on loopback port 5432 at V30, and the startup evidence confirmed Hibernate initialization with validation.

With zero active warehouses, PO and receipt lists returned HTTP 200 with empty authorized pages and missing details returned HTTP 404. Inventory list and availability reads returned HTTP 200, while missing balance, batch and movement details returned HTTP 404. Explicit inactive warehouse queries were denied with HTTP 403. Financial selectors and invalid inputs returned HTTP 400, and missing receipt source returned HTTP 404. The verifier confirmed all 13 fingerprints unchanged, logout HTTP 200, revocation of its session family, subsequent HTTP 401 on scoped reads and final HTTP 200 UP. Populated receipt and batch mutation, conflict, snapshot, rollback and financial projection evidence remains isolated PostgreSQL evidence.

The accepted baseline is 229 passing tests including all 218 previous tests, zero failures, errors or skips, 30 migrations, 39 application tables, six roles, 69 permissions, seven PO routes, seven receipt routes, eight Inventory reads, one batch registration and 71 business endpoints. The suite was reused. [Phase 7.4 canonical contract for approval](GOODS_RECEIPT_POSTING_CONTRACT.md)

## Phase 7.4 — Atomic Goods Receipt Posting

### Baseline and approval

The accepted start is local v0.6.0 commit PRIVATE-RELEASE-LEDGER with Phase 7.3 workspace changes, 229 passing cases, authenticated run P73-0DA7C3D70F4F and V30. Read-only persistent profiling found zero goods receipts and movements, no active warehouses, and 69 permissions. The 13 prior business-data fingerprints were captured before applying V31. The Phase 7.4 instruction approved both receipt permissions, global successful-operation UUID uniqueness and preserving other unposted receipts after PO completion. No new financial or accounting policy is introduced.

### Implemented posting behavior

POST /api/v1/goods-receipts/{id}/post accepts exactly one Idempotency-Key UUID and a JSON body with a nonnegative integer version. It requires effective GOODS_RECEIPT_READ and GOODS_RECEIPT_COMPLETE and active warehouse scope. New posting uses UNIT_READ and PRODUCT_READ as required by the existing resolver. Financial output is conditional on PURCHASE_COST_READ. The original PO result is visible with PURCHASE_ORDER_READ. Both first success and identical replay return 200 with durable receipt version/time, operation and line movement references. Unknown fields, duplicate versions, malformed UUIDs and absent values fail validation. Conflicts are generic and disclose no other receipt.

Request identity and frozen receipt context have separate version 1 SHA-256 digests using compact deterministic JSON arrays. V31 adds one append-only goods_receipt_posting_operations row per successful receipt with a globally unique operation UUID, digest and version checks, original committed timestamp, and nonfinancial movement and fulfillment references. Schema uses existing immutable V4/V26 movements and line evidence for authoritative results. Exact reference and context verification precedes response projection. Conflict-safe insert plus a generic HTTP 409 rolls back a UUID race as one transaction. Replay uses the original admitted version and current authorization. No pool state or current catalog factors enter replay decisions.

First posting coordinates actor, shared unit, ordered products, supplier, existing batches, warehouse, ordered locations, ordered existing pools, PO and its lines, receipt and its lines, then balances by unique sorted coordinate. A missing pool remains under warehouse coordination. Any initial currency pin follows source admission and precedes balance writes. Frozen order cost and the full current receipt conversion snapshot must match. The receipt stays CONFIRMED while calling the existing Inventory receive operation for each stable line ID. The caller transaction commits all effects and audit together. It completes the receipt once and completes the PO only on exact fulfillment across all lines. Other unposted receipts remain intact and cancellable, and keep dependency blockers until resolved.

Outstanding capacity uses frozen ordered base quantity and verified committed posting evidence, with all candidate splits aggregated under the PO lock. V31 references participate in verification for Phase 7.4 posting admission. Unresolved legacy history, drift, unsupported expiry and price or currency mismatch fail closed. No stock or valuation code was duplicated. [Canonical API, fingerprint, locks and replay](GOODS_RECEIPT_POSTING_CONTRACT.md)

### Acceptance evidence

**Phase 7.4 verdict: PASS.** Implementation, isolated PostgreSQL regression and authenticated persistent verification are accepted. Phases 7.0–7.3 remain PASS.

The final Maven clean verify returned BUILD SUCCESS with 245 passing tests, zero failures, errors or skips. All 229 accepted tests remain. Fourteen isolated integration cases and two canonical fingerprint tests were added. The existing exact route inventory, CORS and migration inventory assertions now cover the approved posting mapping, Idempotency-Key on configured origins, and V31. Maven evidence is in backend/logs/task7-phase74-acceptance-build.log.

| Isolated scenario | Verified result |
| --- | --- |
| PO for 100 at 50,000 VND, then receipts for 60 and 40 | Quantity 60 and value 3,000,000 after the first receipt. The 50-unit competing prepared receipt was rejected at posting. Final quantity 100 and value 5,000,000, PO complete, and two distinct movement/evidence and document operation records |
| Replay after later fulfillment and valuation changes | Original partial result and original posting timestamp/movement IDs were retained. One receipt posting audit for each original posting and one PO completion audit |
| Weighted average with existing valued stock | Starting 100 units valued at 5,000,000, plus 50 at 80,000, yielded 150 units, value 9,000,000 and average 60,000 |
| Changed packaging | Frozen order factor 12 at 120,000 per carton and receipt factor 24 yielded 120 units and value 1,200,000. A later snapshot change blocked posting |
| Multi-line and concurrent writes | Opposite line order across shared products, split batches and locations, concurrent Inventory issue, competing outstanding capacity, cancellation, warehouse blocking, product and unit lock waits, UUID races and replay all verified |
| Rollback | Forced failure on the second line after observing the first movement, audit rejection and caller rollback left no committed stock, valuation, movement, evidence, business effects or success audit. The same unchanged UUID subsequently succeeded |
| Security | Live per-request receipt grants and warehouse scope gate replay. An authorized operator without financial permission can post and replay with redacted amounts. UUID conflicts expose no other receipt identity |

Persistent stockflow applied V31 and initialized Hibernate schema validation. Preflight P74-0705BC89262D reported 31 successful migrations, 40 application tables, six system roles and 69 permissions. Anonymous posting returned HTTP 401. Final health was HTTP 200 UP. All 13 original fingerprints matched the pre-V31 baseline and the new replay table had zero rows before and after preflight. The verifier compared 14 snapshots in total. No persistent business fixtures or replay rows were created. Absolute sanitized preflight log: C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase74-P74-0705BC89262D.log.

The API now has eight Goods Receipt endpoints, seven PO endpoints, eight Inventory read endpoints and one batch registration endpoint, for 72 combined business endpoints. Phase 7.4 changes the receipt controller, posting DTOs/fingerprint, receipt service and its stores, V31, the existing CORS header allowlist, regression tests, verifier and approved integration documents. No previous migration or Inventory accounting policy changed. Nothing was staged. Phase 7.5 awaits separate implementation authorization.

From the workspace root, the authenticated verifier prompts for the existing administrator password locally and masks it:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-phase63-read-local.ps1 -Phase 74
```

The disjoint-warehouse UUID race also passed by itself on a fresh PostgreSQL container, exercising the initial currency and pool creation path with one committed operation and one conflict. This targeted run is additional verification of an existing case from the 245-test build. Evidence: backend/logs/task7-phase74-first-currency.log.

### Final authenticated acceptance

Authenticated run **P74-CCEC9BE8E934** returned **RESULT PASS** against the Phase 7.4 loopback backend and persistent stockflow on local port 5432. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase74-P74-CCEC9BE8E934.log`. Startup evidence confirms V31 and Hibernate schema validation. Administrator login and identity returned HTTP 200 for admin ID 20 with the expected effective grants, including both receipt posting capabilities.

With zero active warehouses, authorized PO, receipt and applicable Inventory list reads returned HTTP 200 with empty scoped results, and missing details returned HTTP 404. Inactive warehouse filters returned HTTP 403. Financial selectors, invalid input and a missing posting UUID returned HTTP 400. A valid posting request for a missing receipt returned HTTP 404 and anonymous posting returned HTTP 401. All 13 original fingerprints matched, and the new replay table remained empty and unchanged. Logout returned HTTP 200, the verifier session family was revoked and the revoked bearer returned HTTP 401 on reads and posting. Final health was HTTP 200 UP.

Successful posting, persisted quantity and value reconciliation, populated financial protection, atomic rollback and lock schedules were verified in isolated PostgreSQL. The changed-packaging test checked 120 units and 1,200,000 VND against the authoritative pool and independently summed immutable value deltas. The movement evidence preserved factor 24 while the order retained factor 12 and the frozen 10,000 VND base cost. The I67-01 unit-writer registration test remained green. The disjoint UUID test also passed alone on fresh PostgreSQL. The tested schedules establish the stated behavior without a universal deadlock guarantee.

Accepted counts are 245 passing tests including all 229 prior cases, zero failures, errors or skips, 31 migrations, 40 application tables, six roles, 69 permissions, seven PO endpoints, eight Goods Receipt endpoints, eight Inventory reads, one batch registration, and 72 business endpoints. The exact controller mapping checks and V31 migration were reviewed. No fresh Maven run was required. [Phase 7.5 readiness design](PURCHASING_FULFILLMENT_READINESS.md)

## Phase 7.5 — Purchase Fulfillment and Reconciliation

Implemented GET /api/v1/purchase-orders/{id}/fulfillment with active scoped authorization, independent evidence and financial projections, and trace pagination. The shared GoodsReceiptStore history query applies the same posted evidence rules to posting admission and read reconciliation. Operational posting still requires both verified quantity and value. Reads can distinguish quantity evidence from financial discrepancies without leaking financial status to unauthorized users. The read transaction uses PostgreSQL REPEATABLE READ, and trace filters and bounds do not affect order-wide totals. No new table, migration or permission is needed. [Fulfillment API](API_PURCHASE_FULFILLMENT.md)

### Verification and acceptance

**Phase 7.5 verdict: PASS.** Implementation, isolated PostgreSQL verification and authenticated persistent acceptance passed. Phases 7.0–7.4 retain PASS.

Maven clean verify finished with 250 passing tests, zero failures, zero errors and zero skips. The 245 accepted cases remain. Five additional PostgreSQL tests verify partial and exact fulfillment, source-line splits, replay and unposted exclusion, page-independent totals, historical conversion/valuation and unsupported legacy evidence, independent scope and projection grants, a value-only discrepancy that leaves an unauthorized response unchanged, and a writer commit between aggregate and trace reads. The snapshot test pauses between real PostgreSQL queries and confirms REPEATABLE READ. The exact route assertion now includes the fulfillment GET. The unchanged V31, 40 application tables, six roles and 69 permissions were verified. There are 73 combined business endpoints including eight PO routes, eight Goods Receipt routes, eight Inventory reads and one batch registration route.

The small isolated MockMvc probe used one PO line and three posted lines, five warm-up requests and 20 measured calls. Median was 19.55 ms and p95 was 24.63 ms. The sample includes application authorization and PostgreSQL time. It is neither an HTTP network benchmark nor production performance evidence. Aggregate SQL reads full linked history and groups by PO line. Only the trace result is paginated. No index or migration was justified by this sample. Evidence is in backend/logs/task7-phase75-clean-verify.log.

Persistent preflight P75-48A35A7C132E verified V31, Hibernate startup, anonymous fulfillment HTTP 401 and final HTTP 200 UP. The 13 original fingerprints and the V31 replay table matched both within preflight and the pre-start snapshot. Persistent PostgreSQL has zero active warehouses and all 14 fingerprinted tables were empty. No business fixtures or verification sessions were created by preflight. Absolute sanitized preflight log: C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase75-P75-48A35A7C132E.log.

From the workspace root, authenticate using the masked local administrator prompt:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-phase63-read-local.ps1 -Phase 75
```

The worktree contains the fulfillment service and controller mapping, shared receipt evidence query, regression tests, Phase 75 verification changes and API/authorization/readiness documentation. No production migration or grant was added. The checkpoint commit and task briefs are preserved. No staging or release operation was performed. Phase 7.6 has not started.

### Final authenticated acceptance

Authenticated run **P75-473C6023DF57** returned **RESULT PASS** on the Phase 7.5 loopback backend. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase75-P75-473C6023DF57.log`. Administrator login and identity returned HTTP 200 for admin ID 20 with the expected grants. Startup validated all 31 migrations and initialized Hibernate with schema validation.

With zero active warehouses, authorized PO, receipt and Inventory list responses were HTTP 200 with empty scoped results. The fulfillment route returned HTTP 404 for a missing PO, HTTP 400 for invalid page size or the financial selector, and HTTP 401 anonymously and after logout. Explicit inactive PO/receipt warehouse filters returned HTTP 403. All 13 original fingerprints and the empty V31 replay table were unchanged. Logout returned HTTP 200, the verification session family was revoked, and final health was HTTP 200 UP. Populated fulfillment and financial reconciliation, replay exclusion, legacy classification, trace bounds and concurrent committed-snapshot behavior remain isolated PostgreSQL evidence.

Accepted counts remain 250 passing tests including the 245 prior tests, zero failures/error/skips, 31 migrations, 40 tables, six roles, 69 permissions and 73 business routes. Route counts are eight Purchase Order, eight Goods Receipt, eight Inventory GETs, one batch registration and 48 other business routes. Maven evidence was reused. The accepted checkpoint and local task briefs are preserved. [Phase 7.6 audit readiness plan](PURCHASING_SECURITY_AUDIT_READINESS.md)

## Phase 7.6 — Purchasing Authorization and Security Audit

The accepted start is the Phase 7.4 checkpoint with Phase 7.5 workspace changes and 250 tests. The audit covers 17 purchasing/batch routes and all eight Inventory read regressions. P76-01 reproduced fractional draft-version coercion in isolated PostgreSQL. The focused pre-fix test failed with HTTP 200 for input 0.9. The PO draft request now validates the exact nonnegative int64 version before mutation. No schema, permissions, valuation policy or endpoint changes were needed. [Endpoint matrix, finding and scope](PURCHASING_SECURITY_AUDIT_REPORT.md)

**Phases 7.0–7.6 are PASS.** The accepted Maven clean verify remains 254 passing tests, including all 250 previously accepted tests, with zero failures, errors or skips. The inventory remains 31 migrations, 40 application tables, six system roles, 69 permissions and 73 business endpoints. The isolated suite verified the default role-grant matrix and covered all 17 Task 7 routes and eight Inventory reads. P76-01, a Medium finding, is closed. The other purchasing expected-version boundaries do not exhibit the same fractional truncation. [Security audit and finding register](PURCHASING_SECURITY_AUDIT_REPORT.md)

Authenticated persistent run `P76-8E398BCA1AC5` passed administrator login and effective permission checks, scoped reads and safe rejections. All 13 original business-data fingerprints and V31 replay state were preserved. Logout returned HTTP 200, the verification session family was revoked, revoked bearer requests returned HTTP 401, and final health returned HTTP 200 UP. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase76-P76-8E398BCA1AC5.log`. Persistent verification had zero active warehouses. Populated security and rollback evidence came from isolated PostgreSQL. Preflight `P76-567217FE576A` remains separate. [Sanitized authenticated log](../logs/task7-phase76-P76-8E398BCA1AC5.log)

Checkpoint `PRIVATE-RELEASE-LEDGER` remains the local HEAD. Phase 7.7 has a readiness plan and awaits separate authorization. [Phase 7.7 readiness](PURCHASING_SECURITY_AUDIT_REPORT.md#phase-77-readiness)

## Phase 7.7 — Purchasing Concurrency and Transaction Audit

Phase 7.7 reviews the PostgreSQL lock graph and caller transaction across purchasing, Inventory, reservations and master data. New isolated tests use actual PostgreSQL blockers for first pool/currency contention, multi-line overlap, both over-receipt winners, lifecycle conflicts, unit ordering and waiting retries. Failure injection exercises PO completion and V31 insertion. Fulfillment snapshot verification covers commit and rollback. No production implementation or migration changed.

The Phase 77 verifier extends the existing modes. Restart preflight `P77-F82501009111` confirmed V31, the 40 application tables, six system roles, 69 permissions, administrator ID 20, anonymous HTTP 401 and final HTTP 200 UP. All 13 original business fingerprints and the V31 replay table matched the accepted Phase 7.6 baseline. The backend exposed the same 73 business endpoints. The persistent database had zero active warehouses. [Audit report and sanitized evidence](PURCHASING_CONCURRENCY_TRANSACTION_AUDIT.md)

**Phases 7.0–7.7 are PASS.** Maven clean verify returned BUILD SUCCESS with 272 passing tests including all 254 accepted cases, with zero failures, errors or skips. No new production transaction or concurrency finding was demonstrated. The baseline remains 31 successful migrations, 40 application tables, six system roles and 69 permissions. The 73 business endpoints comprise eight PO routes, eight Goods Receipt routes, eight Inventory reads, one batch registration route and 48 other routes. [Full isolated regression log](../logs/task7-phase77-acceptance-build.log)

Authenticated run `P77-7F477330E622` passed with expected effective grants, scoped reads and safe posting rejections. It preserved all 13 business fingerprints and the V31 replay table. Logout returned HTTP 200, the verification session family was revoked, revoked bearer requests returned HTTP 401, and final health returned HTTP 200 UP. Absolute sanitized log: `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase77-P77-7F477330E622.log`. Persistent reads exercised empty scope. The populated concurrency evidence remains isolated. [Sanitized authenticated log](../logs/task7-phase77-P77-7F477330E622.log)

Phase 7.8 awaits separate authorization. [Final integration and release readiness](PURCHASING_CONCURRENCY_TRANSACTION_AUDIT.md#phase-78-readiness)

## Phase 7.8 — Purchasing integration and final acceptance

The authorized review preserves the approved P1–P12 policies and existing production implementation. The final isolated regression adds an end-to-end purchasing and Inventory reconciliation journey and a measured four-line posting workload. The isolated SQL benchmark exercised 8,000 POs and 38,632 movements, and the consolidated Postman collection passed static coverage checks. Phase 78 preflight `P78-217C8B9E37D5` preserved the 13 business fingerprints and the V31 replay table. [Final acceptance](TASK7_FINAL_ACCEPTANCE_REPORT.md) · [Performance evidence](PURCHASING_PERFORMANCE_REPORT.md)

**Phases 7.0–7.8 and overall Task 7 are PASS.** Maven clean verify passed 274 cases with zero failures, errors or skips, preserving all 272 previously accepted tests. The artifact matched the running loopback build's 435 application and dependency entries by SHA-256. The accepted baseline remains 31 successful migrations, 40 application tables, six roles, 69 permissions and 73 business endpoints. Tested sources and migrations were unchanged during final acceptance. [Final Maven log](../logs/task7-phase78-acceptance-build.log)

Authenticated Phase 78 run `P78-C8710DC2A96A` passed administrator authentication, effective grant checks, scoped reads and safe rejections. It preserved the 13 original business fingerprints and V31 replay state, revoked the verification session family, returned HTTP 401 for the revoked bearer and finished with HTTP 200 UP. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task7-phase78-P78-C8710DC2A96A.log`. Persistent verification exercised empty scope. Populated integration and mutation evidence came from isolated PostgreSQL. The 50-path v0.7.0 candidate is ready for separate publication authorization. [Sanitized authenticated log](../logs/task7-phase78-P78-C8710DC2A96A.log) · [Final acceptance](TASK7_FINAL_ACCEPTANCE_REPORT.md)
