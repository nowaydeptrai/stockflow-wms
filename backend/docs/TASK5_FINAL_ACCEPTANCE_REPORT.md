# Task 5 final acceptance

**Verdict: PASS — Approved for continued development.** Phases 5.0 through 5.5 passed. The authenticated persistent run closed the final integration gate. Public production deployment remains subject to the hardening requirements below.

## Phase evidence

| Phase | Result | Authenticated persistent run |
| --- | --- | --- |
| 5.0 Warehouse foundation | PASS | c3bef6e16ec8 |
| 5.1 Warehouse management | PASS | W51-1B58BC27C36B |
| 5.2 Location management | PASS | W52-E576CAF80793 |
| 5.3 Authorization | PASS | W53-8B8837BFE046 |
| 5.4 Lifecycle and concurrency | PASS | W54-76BA5077A266 |
| 5.5 Final integration | PASS | W55-4361F033D9EE |

The prior sanitized logs in `backend/logs` were reconciled by run ID and final result. The Phase 5.4 persistent HTTP run verified lifecycle transitions, independent child status, inactive-parent restrictions, stale writes and scoped access. It confirmed six warehouse, nine location and two assignment audit events, cleaned up its fixtures and assignments, revoked verification sessions and preserved unrelated rows.

## Endpoint inventory and architecture

The warehouse module owns the two aggregates. Every location belongs to one immutable warehouse and the nested API checks both IDs. The warehouse is the scope anchor and the lifecycle lock shared with location writes. There are **10 Task 5 endpoints** and **48 combined Catalog, Warehouse and Location endpoints**, including 38 Catalog endpoints. Authentication and administration expose additional routes.

| Method and route | Grant and scope | Request → response | Success |
| --- | --- | --- | --- |
| GET /api/v1/warehouses | WAREHOUSE_READ, visible scope | Page query → WarehousePage | 200 |
| GET /api/v1/warehouses/{id} | WAREHOUSE_READ, visible scope | ID → WarehouseView | 200 |
| POST /api/v1/warehouses | WAREHOUSE_MANAGE and WAREHOUSE_ACCESS_GLOBAL | CreateWarehouse → WarehouseView | 201 |
| PUT /api/v1/warehouses/{id} | WAREHOUSE_MANAGE, visible scope | UpdateWarehouse → WarehouseView | 200 |
| PATCH /api/v1/warehouses/{id}/status | WAREHOUSE_MANAGE and WAREHOUSE_ACCESS_GLOBAL | ChangeStatus → WarehouseView | 200 |
| GET /api/v1/warehouses/{warehouseId}/locations | LOCATION_READ, visible parent | Page query → LocationPage | 200 |
| GET /api/v1/warehouses/{warehouseId}/locations/{locationId} | LOCATION_READ, visible parent and correct owner | IDs → LocationView | 200 |
| POST /api/v1/warehouses/{warehouseId}/locations | LOCATION_MANAGE, active parent and scope | CreateLocation → LocationView | 201 |
| PUT /api/v1/warehouses/{warehouseId}/locations/{locationId} | LOCATION_MANAGE, active parent and correct owner | UpdateLocation → LocationView | 200 |
| PATCH /api/v1/warehouses/{warehouseId}/locations/{locationId}/status | LOCATION_MANAGE, active parent and correct owner | ChangeStatus → LocationView | 200 |

Every route requires a bearer session. Collection requests scope both content and totals before pagination. Global administrative scope permits inactive warehouse reads and metadata edits, and inactive-parent location reads. Operational scope remains active-only for all callers. Only valid owners can access nested resources. Codes are canonicalized on creation and immutable thereafter. All PUT and PATCH requests require a current nonnegative version. HTTP 400 covers invalid input, 401 authentication failure, 403 missing grants, 404 a missing or concealed resource and 409 a duplicate, stale version or applicable lifecycle conflict. Creation, material updates and lifecycle mutations audit atomically. The resource references specify validation limits, defaults, error conditions and audit payloads. [Warehouse API](API_WAREHOUSE_MANAGEMENT.md) · [Location API](API_LOCATION_MANAGEMENT.md)

## Security, persistence and lifecycle

- Phase 5.3 evidence covers all ten routes, effective grants, object and function access, mass assignment, nested ownership, metadata isolation, dormant assignments and same-bearer assignment and role revocation. Denied writes preserve domain rows and successful-change audit counts. Task 3 authorization and Task 4 pricing regression tests passed.
- PostgreSQL 16.16 at `localhost:5432/stockflow` had 35 application tables, 24 successful migrations through V24, six system roles and 67 permissions. The read-only schema capture recorded 22 warehouses, eight locations and zero assignments before the final interactive run. Flyway startup evidence records validation of 24 migrations and successful V24 application. Hibernate uses `ddl-auto: validate` and the V24 backend reached HTTP 200 UP. The clean build also exercised fresh isolated PostgreSQL startup.
- V23 and V24 add warehouse and location version columns and canonical uniqueness globally and per warehouse respectively. Warehouse and location primary keys, location ownership FKs, composite location/warehouse references, assignment keys, balance coordinates and quantity checks, reservation balance/item/product relationships, and audit actor references remain in place. Persistent constraints, indexes and triggers are recorded in `backend/logs/task5-phase55-schema.log`. Applied migration sources were preserved. No V25 or Phase 5.5 production code or permission change was justified.
- Positive physical or reserved stock, ACTIVE reservations and relevant open operational documents protect lifecycle transitions. Warehouse guards also cover warehouse-only document headers and both transfer endpoints. Isolated PostgreSQL tests establish ownership-based dependency isolation, preservation of zero balances and historical references, lock waits, and rollback of both lifecycle writes and audit inserts. Persistent verification uses master and access fixtures.
- Mutations lock the audit actor and then the warehouse, followed by an owned location where required. Scope and lifecycle rules are rechecked after the parent lock. Assignment changes lock affected warehouses in ascending ID order. The tested schedules include concurrent warehouse transitions, location writes waiting on the warehouse lock and atomic audit rollback. Role revocation applies to subsequent requests and already-admitted operations can finish. Future inventory writers still need to implement and test the shared protocol. [Authorization report](WAREHOUSE_AUTHORIZATION_SECURITY_REPORT.md) · [Lifecycle report](WAREHOUSE_LIFECYCLE_CONCURRENCY_REPORT.md)

## Isolated PostgreSQL performance

Run `python -B backend/benchmark-task5.py` from the repository root with Docker and the local PostgreSQL 16 image. The harness applies migration SQL to a fresh, network-disabled container. It seeds 200 warehouses, 20,000 locations, 2,000 assignments, 10,000 balances, 50,000 reservations, and 2,000 receipt headers and lines with 1,000 draft and 1,000 cancelled headers. Reservations comprise 500 ACTIVE and 49,500 RELEASED rows. The cases use exact repository SQL for lifecycle guards and equivalent predicate probes for reads, metadata, assignments and isolated dependency branches.

Each of 17 cases runs one result probe, five warm-ups and 40 `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` samples in one connection for the warm-up and measurement. All 680 measured statements completed without error. The table reports median and nearest-rank P95 from PostgreSQL's Execution Time. The sample plans used shared buffer hits with zero shared blocks read from storage. These figures describe isolated warm SQL, with no application-service, HTTP or production capacity measurement.

| Case | Median ms | P95 ms |
| --- | ---: | ---: |
| Warehouse global page | 0.047 | 0.077 |
| Warehouse scoped page | 0.111 | 0.201 |
| Warehouse scoped count | 0.114 | 0.198 |
| Warehouse detail | 0.043 | 0.112 |
| Warehouse search, status and offset | 0.107 | 0.179 |
| Location page | 0.190 | 0.353 |
| Location detail | 0.040 | 0.064 |
| Location search, status and offset | 0.124 | 0.178 |
| Location count | 0.086 | 0.112 |
| Assignment scope | 0.085 | 0.135 |
| Warehouse dependency, blocked | 0.065 | 0.100 |
| Warehouse dependency, clear | 0.222 | 0.283 |
| Location dependency, blocked | 0.117 | 0.221 |
| Location dependency, clear | 0.127 | 0.169 |
| ACTIVE reservation hit | 0.118 | 0.183 |
| ACTIVE reservation miss | 0.160 | 0.320 |
| Open receipt header | 0.037 | 0.073 |

The reservation branch used `ix_stock_reservations_1` on status and expiry plus the warehouse-leading balance index. The hit stopped at one indexed reservation. The miss read the 500 ACTIVE candidates and joined against 50 balances in the target warehouse, which held 250 historical reservations. The clear warehouse guard used 17 shared buffer hits in the example plan. At 1% active selectivity the observation does not justify the write and maintenance cost of another index. Higher active cardinality, skew and cold-cache performance remain unmeasured. The blocked warehouse case can short-circuit on positive balance, so the separate reservation probe measures the hit directly. Full plans, buffers and samples are in `backend/logs/task5-phase55-benchmark.json`. Phase 5.4's individual guard samples of 2.066 ms and 0.337 ms remain historical isolated SQL samples.

## Regression and final live evidence

- `mvnw.cmd clean verify` completed with BUILD SUCCESS, **160 tests, zero failures, errors or skips**, using PostgreSQL Testcontainers. The source inventory and passing catalog suites preserve Task 4 coverage. The disposable live run also returned HTTP 200 for six catalog collection reads.
- Disposable run `W55-D46E59E02ADF` passed at port 18086 against an isolated database and ephemeral bootstrap admin. It verified nine warehouse, seven location and six assignment audit events, including two scoped mutations, with fixtures retired, temporary assignments removed and verification sessions revoked. The smoke harness remapped the target and admin ID. Its successful preflight label uses the persistent script's wording.
- Persistent run `W55-4361F033D9EE` recorded `RESULT PASS` against `http://127.0.0.1:8080` and PostgreSQL `stockflow` at `localhost:5432`, Flyway V24. It authenticated `admin` (ID 20) and verified its effective grants. Absolute sanitized log path is `C:\Users\PC\Desktop\stockflow-wms\backend\logs\task5-live-W55-4361F033D9EE.log`.
- The persistent HTTP run exercised all five warehouse and five location routes. It verified canonical uniqueness and cross-warehouse location-code reuse, immutable ownership and nested ownership denial, scoped pagination, cross-warehouse and read-only denials, stale versions, same-bearer assignment and role revocation, dormant assignments, independent location status and administrative versus operational scope. Denied operations preserved business and authorization state and successful-change audit counts.
- PostgreSQL confirmed nine warehouse, seven location and six assignment audit events. The two scoped mutation events are included in the warehouse and location counts. Warehouses 24–25, locations 11–12 and users 34–35 ended inactive, with zero temporary assignments and zero unrevoked fixture user sessions. Both fixture users and the administrator verification session logged out, and all three old bearers returned HTTP 401. The verifier confirmed preservation of preexisting warehouse and location records and final HTTP 200 UP.
- The 64-request Postman collection passed static checks for JSON structure, variables, rendered JSON bodies and test-script syntax. Postman, Postman CLI and Newman were unavailable, so collection execution remains unverified. [Postman run instructions](../postman/TASK5_README.md)
- No critical or high Task 5 production defect was demonstrated in the completed checks. Phase 5.5 corrected its local test data and verification assertions during validation. Production code and schema were untouched.

## Readiness and release

Task 5 establishes a warehouse/location and authorization foundation for the Inventory Core Engine. The contract distinguishes implemented application behavior, database constraints and work required before inventory writes can safely participate. Task 6 implementation has not started. [Inventory Readiness Contract and proposed roadmap](INVENTORY_READINESS_CONTRACT.md)

Remaining requirements include browser refresh-token security and CSRF protection, edge rate limiting, least-privilege PostgreSQL roles, administrator recovery, refresh-session retention and release artifact vulnerability scanning. Historical posting documents must preserve actual applied conversion snapshots. Packaging-unit barcode associations and flat-location extensions such as hierarchy, zones, types and capacity remain deferred.

The local checkpoint is on `main` at `PRIVATE-RELEASE-LEDGER` (v0.4.0), matching the local `origin/main` reference. The index is empty. There are 17 modified and 35 untracked files, including the user brief `task5.md`, which is outside the proposed release. No Task 5 tag exists. The checkpoint is ready for review and awaits separate release authorization.

| Proposed release changes | Contents |
| --- | --- |
| Application | Warehouse and location controllers, DTOs, services, entities and repositories. Warehouse scope and assignment services and assignment repository. |
| Schema | V23 warehouse and V24 location versions and canonical code uniqueness. |
| Tests | Warehouse, location, authorization and lifecycle concurrency integration tests, model tests and updates to persistence and security integrations. |
| Verification | Phase 5.1–5.4 and final Task 5 PowerShell verifiers, plus the Phase 5.4 and Task 5 SQL benchmarks. |
| Postman | Task 5 collection, empty-credential local environment, scenario catalog and run instructions. |
| Documentation | Warehouse and location API references, rules and design, security and concurrency reports, readiness contract, implementation and final acceptance reports, and updates to shared authorization, business, schema, mapping, ERD, structure and security documentation. |

The proposed paths contain no private-key, token, dump, log or build artifacts found by the hygiene review. Local secrets, environment files, verification logs and Maven outputs are ignored. Postman credential and token fields are blank.
