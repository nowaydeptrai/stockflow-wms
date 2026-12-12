# Task 11 implementation report

## Phase 11.0 — PASS

Completed the reporting foundation review against v0.10.0. Local main and the peeled release tag matched commit `PRIVATE-RELEASE-LEDGER`. Reused the accepted 408 passing tests with zero failures, errors or skips, 124 business endpoints, 144 v1 handlers, Flyway V42, 48 application tables, six roles and 76 permissions. The release manifest identifies the tested JAR by SHA-256 `7657304D5E52BE9CED779CFB0A5615208DE5F59AAE30C58D235E46F86DA2DB53`. The accepted Newman run passed 19 requests and assertions. P104-F623EE63FC58 preserved all 25 business fingerprints, V34 state, both audit histories, V38/V40 posting evidence and all six stocktaking fingerprints. That run revoked the session, verified HTTP 401 on the revoked bearer and finished with HTTP 200 UP. These are inherited results. Phase 11.0 involved no rebuild, live acceptance replay, schema change or runtime implementation. [Release evidence](TASK10_RELEASE_MANIFEST.md) · [Final acceptance](TASK10_FINAL_ACCEPTANCE_REPORT.md)

The review found reusable quantity, valuation, movement, fulfillment, stocktaking and audit projections. Grouped reporting, KPI composition and bounded export are gaps. V42 is the proposed starting schema. Plan verification and performance measurements belong to implementation. The working tree contains five new design/report documents on main, and the local master specification remains ignored.

[Foundation](REPORTING_FOUNDATION_DESIGN.md) · [Business rules](REPORTING_BUSINESS_RULES.md) · [API design](REPORTING_API_DESIGN.md) · [KPI dictionary](REPORTING_KPI_DICTIONARY.md)

## Phase 11.1 — Decisions for separate approval

1. Approve the three Inventory reporting projections and selectors. Use balance-only populations for current quantity, product/base-unit grouping for quantities, warehouse distinct-SKU summaries, and warehouse/product valuation pools with no location or batch valuation.
2. Approve current REPORT_READ plus domain and selector grants, active warehouse scope, and both-end transfer admission. Keep optional movement value segregated behind Inventory cost and applicable source financial grants. Monetary fields, sort keys, totals and evidence status must never influence the nonfinancial result.
3. Approve the evidence rules. Use immutable movement snapshots, exact V26 valuation, scope-first coverage, and separate zero, absent, unknown and contradictory outcomes. Defer historical as-of valuation and configured stock thresholds.
4. Approve strict bounded filters, 90-day movement windows, 50/100 paging, deterministic keyset cursors and read-only REPEATABLE READ for related results. Start on V42, reuse the Phase 104 verifier pattern for Phase 111, and bring any demonstrated index requirement back with isolated PostgreSQL plan evidence.

CSV remains a Phase 11.5 proposal. No later phase is authorized by this checkpoint.

## Phase 11.1 — PASS

The four inventory reporting decisions were approved. Implemented quantity, valuation and movement reports with current grants and active warehouse scope, exact decimal financial strings, historical unit evidence, independent financial gating and cursor pagination. V15 already seeds REPORT_READ and no schema or permission migration was introduced. The accepted V42 capture was refreshed before running the new verifier. [Reporting API](REPORTING_API_DESIGN.md)

Maven clean verify passed 412 tests with zero failures, errors, or skips, preserving all 408 accepted cases. The four PostgreSQL cases cover decimal precision, absent and contradictory pools, pagination and scope, historical units and date bounds, transfer and financial visibility, and reports pinned to a read snapshot while a receipt commits. The isolated fact-selection plan returned two target movements among 3,000 unrelated rows using ix_stock_movements_1 in 0.172 ms. This is a scoped SQL probe, not an end-to-end benchmark. The initial focused run exposed decimal conversion loss in the JSON test reader and used a stale transfer version in its fixture. Monetary values now use decimal strings, and the fixture uses the admitted version. Build evidence (private evidence: `backend/logs/task11-phase111-clean-verify.log`)

The tested and running JAR match SHA-256 `E008F061583064851B0996710CA653DD7BE4D91913E0320E336664729059CDB3`. Authenticated run P111-1C6D45C2B2E4 returned RESULT PASS. It verified the tested JAR, V42, Hibernate, and all three Newman probes. It preserved all 25 business fingerprints, V34, both audit histories, V38/V40 posting evidence and all six stocktaking fingerprints. Its session family was revoked, the bearer returned HTTP 401 and health returned HTTP 200 UP. The first verifier exited during row-log writing before sign-in. The verifier now retries transient log-write errors. The build artifact was reused. Verified inventory is 127 business endpoints, 147 v1 handlers, 48 application tables, six roles and 76 permissions. Authenticated evidence (private evidence: `backend/logs/task11-phase111-P111-1C6D45C2B2E4.log`) Baseline fingerprint capture (private evidence: `backend/logs/task11-phase111-v42-fingerprints.log`)

## Phase 11.2 — Decisions for separate approval

1. Approve set-oriented PO and SO reporting with warehouse and supplier/customer grouping, retaining order and line identity before rollup.
2. Approve exact definitions for open, partial, completed, outstanding and allocation capacity. Use separate document-date and verified posting-date bases and retain incomplete or inconsistent historical evidence.
3. Approve separate purchase commercial, receipt acquisition, sales commercial, and issue valuation projections with the existing domain/financial grant intersections and no monetary influence on quantity outcomes.
4. Approve bounded date filters, cursor and repeatable-read contracts and evidence-driven plans on V42. Keep dashboard, exports and additional reporting domains in their later phases.

## Phase 11.2 — PASS

All four Phase 11.2 policies were approved. Purchasing and Sales now share a scoped order reporting contract with stable line identity and warehouse or partner summaries. Verified posting-date selection admits order cohorts; quantities remain cumulative over each selected order. Commercial amounts are separated from receipt acquisition and issue valuation. V42 and the existing permission registry are retained. [Reporting API](REPORTING_API_DESIGN.md) · [KPI dictionary](REPORTING_KPI_DICTIONARY.md)

Maven clean verify passed 416 tests with zero failures, errors, or skips, preserving all 412 accepted cases. Four new PostgreSQL cases cover duplicate lines, split receipts and issues, concurrent receipt visibility, reservation capacity, date and warehouse validation, frozen conversion and commercial precision, and cancelled orders. A focused rerun of an existing case also confirmed unsupported legacy issue evidence suppresses unverified quantity and value. The focused implementation runs caught a result-column alias and a posting-date SQL predicate error, both corrected before the full build. Full build (private evidence: `backend/logs/task11-phase112-clean-verify.log`) · Legacy regression (private evidence: `backend/logs/task11-phase112-legacy-regression.log`)

The tested and running JAR match SHA-256 `F2A3B1AE496ADAE48B3F70CCEE8898DB1719B3807899F0E0298409F5B238AFE8`. The Phase 112 V42 baseline capture matched the accepted Phase 111 capture byte-for-byte. Broad authorized cohorts can scan substantial order history. No production latency claim or additional index is based on these functional fixtures. V42 baseline (private evidence: `backend/logs/task11-phase112-v42-fingerprints.log`)

Authenticated run P112-1DF59E73C760 returned RESULT PASS. It verified the tested JAR, Flyway V42, Hibernate startup, and both Newman reporting probes. It preserved all 25 business fingerprints, V34 state, both audit histories, V38/V40 posting evidence and all six stocktaking fingerprints. The verification session family was revoked, both new routes returned HTTP 401 for the revoked bearer, and final health returned HTTP 200 UP. The inventory is 129 business endpoints, 149 v1 handlers, 48 application tables, six roles and 76 permissions. Authenticated evidence (private evidence: `backend/logs/task11-phase112-P112-1DF59E73C760.log`)

## Phase 11.3 — Approved decisions

1. Approve warehouse summary, batch and expiry reporting, and stocktaking progress and variance reporting. Keep quantities within compatible product and historical base-unit boundaries.
2. Approve business-local expiry dates and a bounded horizon. Report expired, expiring, undated and zero-stock states independently. Keep operational quantity at the current read snapshot and retain inactive master-data references.
3. Approve current `REPORT_READ`, the relevant domain grants and active warehouse scope for each projection. Preserve blind-count protections and distinguish explicit zero, omitted observations, recounts, stale evidence and correction history. Keep monetary and investigation evidence behind their existing separate gates.
4. Approve bounded filters, deterministic cursors, repeatable-read snapshots and isolated PostgreSQL plan checks. Keep V42 unless a demonstrated query-plan issue warrants an additive migration. Capacity, FEFO, low-stock settings, Dashboard and exports require separate approval.

## Phase 11.3 — PASS

The four approved policies are implemented on V42 with the existing permission registry. Warehouse distribution and expiry use scoped balances. Stocktaking reports distinguish observed zero, unobserved, expired, stale, prior attempts, zero and nonzero variance, and linked correction history. Blind results exclude reviewer and correction-derived signals. [API contract](REPORTING_API_DESIGN.md) · [KPI dictionary](REPORTING_KPI_DICTIONARY.md) · [Authorization](AUTHORIZATION_MATRIX.md)

Six focused PostgreSQL cases passed. They cover compatible warehouse quantities, expiry boundaries and undated and zero-stock batches, inactive references, scoped pagination, blind progress, distinct zero and omitted observations, reviewer variance, stale and expired evidence, recounts and replacement history, and a receipt committing during a repeatable-read report. The first focused run identified a missing SQL separator in the blind projection. It was corrected before the full build. Focused evidence (private evidence: `backend/logs/task11-phase113-focused.log`)

An isolated PostgreSQL 16 plan probe used 40,000 balances across 50 warehouses and 20,240 count attempts, including 240 selected attempts and 40 recounts. The expiry fact slice used the existing balance coordinate index and took 1.397 ms. The latest-attempt slice used the session and predecessor indexes and took 0.269 ms. These are individual SQL executions on a reduced fixture reproducing existing keys, without application, authorization, detailed variance or correction overhead. The probes support retaining V42 for the scoped selectors. Broad rollups remain unbenchmarked. Plan evidence (private evidence: `backend/logs/task11-phase113-plans.log`)

Carry the broad authorized Purchasing and Sales cohort workloads forward to Phase 11.7, including unfiltered order history and posting-date selection. Measure the plan and authenticated latency with skewed, isolated fixtures before considering an additive index.

Maven clean verify passed 419 tests with zero failures, errors, or skips, preserving all 416 accepted cases. The tested and loopback JARs match SHA-256 `142EFDD1F403394DEB36265E3CA84C18A205CB0AD314F323FD8F887DB6B3D46F`. The Phase 113 V42 baseline capture matches Phase 112 byte-for-byte. Full build (private evidence: `backend/logs/task11-phase113-clean-verify.log`) · Baseline fingerprint capture (private evidence: `backend/logs/task11-phase113-v42-fingerprints.log`)

Authenticated run P113-4EDFCCCD44DE returned RESULT PASS. Verified matching JAR identity, Flyway V42, Hibernate startup, all three Newman probes, 132 business endpoints, 152 v1 handlers, 48 application tables, six roles and 76 permissions. The run preserved all 25 business fingerprints, V34 state, transfer and adjustment audit, V38/V40 posting evidence and all six stocktaking fingerprints. The verification session family was revoked, all three new routes rejected the revoked bearer with HTTP 401, and final health returned HTTP 200 UP. Authenticated evidence (private evidence: `backend/logs/task11-phase113-P113-4EDFCCCD44DE.log`)

## Phase 11.4 — Approved decisions

1. Approve a frontend-ready dashboard with independent Inventory and expiry, Purchasing, Sales, warehouse operations, and trend sections. Include authorized transfer, adjustment, stocktaking and correction queues. Reuse detailed-report evidence and definitions for the same scope and snapshot.
2. Approve section-level current permission checks and active warehouse scope. Omit unauthorized sections and retain independent financial, source-document and blind-count restrictions.
3. Approve explicit business-local half-open windows with daily or monthly buckets under the existing bounds. Use verified posting evidence for trends and separate zero, undefined, unavailable and contradictory results.
4. Approve a bounded read-only repeatable-read response and comparisons with detailed reports under isolated concurrent workloads. Retain V42 absent demonstrated query-plan need. Export and later phases require separate approval.

## Phase 11.4 — PASS

The four approved policies are implemented through the scoped dashboard route on V42. Current counts and bounded trends reuse report valuation, movement, order fulfillment, batch, and stocktaking facts. Fixed-size queue summaries apply the domain grants and both-end transfer rules. Blind progress and separately authorized financial fields retain their existing boundaries. [Reporting API](REPORTING_API_DESIGN.md) · [KPI dictionary](REPORTING_KPI_DICTIONARY.md) · [Authorization](AUTHORIZATION_MATRIX.md)

Sixteen focused PostgreSQL cases passed after the final sharing and authorization changes. They exercise all four reporting phases and the existing correction workflow. Dashboard assertions cover exact V26 value and posting trends, zero and missing evidence, scope, both-end transfer admission, blind and opt-in correction views, clipped monthly boundaries, and dashboard/detail consistency while a receipt commits. Focused evidence (private evidence: `backend/logs/task11-phase114-focused.log`)

A PostgreSQL 16 probe measured one seven-day movement slice with 126,668 movements across 50 warehouses and 5,000 transfer documents. A warehouse bitmap index narrowed the ledger scan, and the transfer side used a sequential scan. The SQL took 17.873 ms. A separate scoped transfer queue count scanned 5,000 documents and took 0.769 ms. These are individual executions on a reduced isolated fixture, excluding authorization, full fulfillment and application overhead. The measurements did not justify an index change. Plan evidence (private evidence: `backend/logs/task11-phase114-plans.log`)

Carry broad-cohort Purchasing, Sales and Dashboard latency and query-plan benchmarks forward to Phase 11.7. Include sparse and wide warehouse scope, deep economic history, and requests that combine current order summaries with trends.

Maven clean verify passed 423 tests with zero failures, errors, or skips, preserving all 419 accepted cases. The tested and running JARs match SHA-256 `30B10757B34CC85199F668260127A686C25F98E0BAB97F77AF2BC6399E66631E`. The Phase 114 V42 baseline matched the Phase 113 capture byte-for-byte. Full build (private evidence: `backend/logs/task11-phase114-clean-verify.log`) · Baseline fingerprint capture (private evidence: `backend/logs/task11-phase114-v42-fingerprints.log`)

Authenticated run P114-D7A7AE2DF507 returned RESULT PASS. It verified the tested JAR, Flyway V42, Hibernate, and the dashboard Newman probe, and preserved all 25 baseline fingerprints, V34 state, both audit histories, V38/V40 posting evidence and all six stocktaking fingerprints. The verification session family was revoked, the dashboard returned HTTP 401 for the revoked bearer, and final health returned HTTP 200 UP. The tested inventory is 133 business endpoints, 153 v1 handlers, 48 application tables, six roles and 76 permissions. Authenticated evidence (private evidence: `backend/logs/task11-phase114-P114-D7A7AE2DF507.log`)

## Phase 11.5 — Approved decisions

1. Approve a synchronous UTF-8 CSV export allowlist, consistent strict filters, deterministic sorting, and bounded cursor pagination. Reuse the detailed report populations, scope, projection, evidence, and financial or reviewer permissions.
2. Approve deterministic CSV headers and column ordering, exact decimal and timestamp representations, preservation of leading zeros in identifier text, safe attachment filenames, and spreadsheet formula-injection protection for untrusted text.
3. Approve bounded exports at 10,000 rows and 5 MiB, with 10-second statement and 20-second request budgets. Evaluate row and byte caps in one read-only snapshot before sending the file and return HTTP 413 on overflow.
4. Approve authorization, financial redaction, deep paging, byte-cap, round-trip and concurrency verification with separate Phase 115 persistent evidence. Keep XLSX, background exports, new grants, migrations and later reporting phases outside this approval unless separately justified.

## Phase 11.5 — PASS

The four approved policies are implemented as one allowlisted endpoint for the eight flat reports on V42. CSV uses the detailed projections and their current authorization, shared keyset sort and strict filters, an encoded byte cap and a row look-ahead. The service buffers a complete authorized snapshot before a download response. No new permission, storage, or schema objects were added. [CSV contract](REPORTING_API_DESIGN.md#phase-115-csv-exports) · [Authorization](AUTHORIZATION_MATRIX.md#phase-115-csv-exports)

Twenty-one focused cases passed across inventory, order reports, operational reporting, dashboard and CSV. The CSV tests verified eight report names, strict selectors, stable ordering and cursor continuation, exact signed and scale-12 decimals, leading zeros and Unicode through round-trip parsing, formula text handling, exact row and encoded byte boundaries, and HTTP 413 without download headers when the row cap is exceeded. They also verified source and financial redaction, blind stocktaking, and unchanged CSV bytes when a receipt commits during a pinned read snapshot. Focused evidence (private evidence: `backend/logs/task11-phase115-focused.log`)

Carry broad-cohort Purchasing, Sales, Dashboard and CSV export benchmarks to Phase 11.7. Measure near-cap encoded payloads, overflow and bounded memory alongside deep history and scoped latency.

Maven clean verify passed 429 tests with zero failures, errors, or skips, preserving all 423 accepted cases. The tested and running JARs match SHA-256 `BEF49B01EF5E9FB3614E1082A4BFB618CF046EDBE59DD30E3D93DC3A3972F542`. The Phase 115 V42 baseline matched the Phase 114 capture byte-for-byte. Full build (private evidence: `backend/logs/task11-phase115-clean-verify.log`) · Baseline fingerprint capture (private evidence: `backend/logs/task11-phase115-v42-fingerprints.log`)

Authenticated run P115-1E5511CB6D0B returned RESULT PASS. It verified tested JAR identity, Flyway V42, Hibernate startup and all eight CSV Newman probes. It preserved all 25 baseline fingerprints, V34 state, transfer and adjustment audit, V38/V40 posting evidence and all six stocktaking fingerprints. The session family was revoked, CSV export rejected the revoked bearer with HTTP 401, and final health returned HTTP 200 UP. The tested inventory is 134 business endpoints, 154 v1 handlers, 48 application tables, six roles and 76 permissions. Authenticated evidence (private evidence: `backend/logs/task11-phase115-P115-1E5511CB6D0B.log`)

## Phase 11.6 — Approved decisions

1. Approve an audit of all Task 11 JSON report, dashboard and CSV routes across the six seeded roles and representative partial-grant combinations. Verify current permissions, active warehouse restrictions, both-end transfer evidence and revocation.
2. Approve financial and blind-count disclosure checks across selectors, totals, evidence status, cursors, queues and CSV headers and values. Include partial scope, absent and contradictory data, and missing source grants.
3. Approve strict filter, cursor, error-envelope and CSV injection/overflow review. Fix demonstrated security defects with targeted regressions while preserving the accepted operational contracts and V42 unless evidence requires a separately approved change.
4. Approve the reporting security audit and authorization matrix update, full regression and authenticated Phase 116 verification. Performance work and later phases require separate approval.

## Phase 11.6 — PASS

The four approved decisions were audited across all nine JSON projections and eight CSV variants. The initial focused run demonstrated one low-severity cursor binding defect. The fix separates an omitted SKU from the literal SKU `null`, preserving current scope and permission checks. Existing SKU-filtered cursors should restart after this change. [Reporting security audit](REPORTING_SECURITY_AUDIT.md) · [Authorization matrix](AUTHORIZATION_MATRIX.md#phase-116-route-audit)

Twenty-seven focused cases passed, including six new audit regressions. The six-role matrix left operational and audit fingerprints unchanged. Previously issued bearers observed committed role, permission, scope, account and session changes on fresh requests. The concurrent reader retained its already admitted snapshot. The financial-only fixture reported a discrepancy for authorized cost evidence while preserving redacted JSON rows, Dashboard trends and CSV bytes. Focused verification (private evidence: `backend/logs/task11-phase116-focused.log`)

Carry broad-cohort Purchasing, Sales, Dashboard and CSV benchmarks into Phase 11.7 with the other reporting workloads. V42 and the permission registry are retained.

Maven clean verify passed 435 tests with zero failures, errors, or skips, preserving all 429 accepted cases. The tested and starting loopback JARs match SHA-256 `120DBFAA093CB3E0BFB6708EAC07896E52D4D2A79393B757BD5601351D1F547D`. The Phase 116 baseline matched the accepted Phase 115 V42 capture byte-for-byte. Full build (private evidence: `backend/logs/task11-phase116-clean-verify.log`) · Baseline fingerprints (private evidence: `backend/logs/task11-phase116-v42-fingerprints.log`)

Authenticated run P116-9708F1E0D204 returned RESULT PASS. It verified tested JAR identity, Flyway V42, Hibernate, and all three Newman security probes. It preserved all 25 business fingerprints, V34 state, both audit histories, V38/V40 posting evidence and all six stocktaking fingerprints. The verification session was revoked, Dashboard and CSV rejected the revoked bearer with HTTP 401, and final health returned HTTP 200 UP. The inventory remains 134 business endpoints, 154 v1 handlers, 48 application tables, six roles and 76 permissions. The persistent run used read-only SQL and business HTTP reads, skipping 84 legacy negative mutation probes while retaining isolated regression coverage. Authenticated evidence (private evidence: `backend/logs/task11-phase116-P116-9708F1E0D204.log`)

## Phase 11.7 — Approved decisions

1. Approve isolated PostgreSQL fixtures covering representative warehouse scope, valuation, deep movements, Purchasing and Sales fulfillment, expiry, Stocktaking, Dashboard and near-cap CSV. Include sparse, skewed and broad authorized cohorts.
2. Approve authenticated request timing and PostgreSQL query plans with dataset cardinalities, warmups, median, P95 and measurement limits. Include deep cursors, bounded export overflows and memory observations.
3. Approve controlled concurrent operational posting and report reads with observed lock behavior and snapshot validation. Optimize demonstrated bottlenecks and record before-and-after evidence. Any additive migration requires a measured justification.
4. Approve full regression and authenticated Phase 117 verification after approved changes. Keep production performance claims, unrelated tuning and final Task 11 acceptance out of scope at this checkpoint.
## Phase 11.7 — PASS

The approved benchmark uses the accepted Phase 11.6 JAR and disposable loopback PostgreSQL. Equivalent datasets support comparison of measured changes. V42 remains the baseline. [Performance report](TASK11_PERFORMANCE_REPORT.md)

The optimization narrows the eligible ORDER-page headers and routes only evidence-bearing order keys through the existing fulfillment validators. Twenty-eight focused report cases passed. The new regression checks order cursor continuation, posting-date cohort admission, grouped fulfillment, exact acquisition value and CSV row preservation. Maven clean verify passed 436 tests with zero failures, errors or skips, preserving all 435 accepted cases. The tested artifact is SHA-256 `8ED73F75F230852819E25BB20509389FB3CA3D0862075D9042C341BC19D08682`. The Phase 117 V42 capture matched Phase 116 byte-for-byte. Full build (private evidence: `backend/logs/task11-phase117-clean-verify.log`) · Baseline fingerprints (private evidence: `backend/logs/task11-phase117-v42-fingerprints.log`)

The 20 workload comparisons found baseline broad Purchasing and Sales medians of 3,089.5 and 2,594.0 ms, reduced to 31.8 and 29.7 ms. Near-cap Purchasing and Sales CSV fell to 159.0 and 176.6 ms. Broad Dashboard improved from 27 timeouts in 30 requests to all 30 successful, with a 5.00 s median and 5.18 s P95. Narrow Purchasing increased from 23.0 to 26.3 ms. Broad Dashboard's remaining repeated Purchasing calculation is documented as a limitation. The observed receipt lock did not block the valuation report, and the report reflected exactly five units and 250 VND after commit. [Performance evidence](TASK11_PERFORMANCE_REPORT.md)

Authenticated run P117-8B6D730E733B returned RESULT PASS. It matched tested JAR identity, verified Flyway V42, Hibernate startup and all four Newman probes, and preserved 25 business fingerprints, V34 state, both audit histories, V38/V40 posting evidence and all six stocktaking fingerprints. Session revocation and revoked bearer HTTP 401 passed. Final health was HTTP 200 UP. The first run stopped at administrator sign-in and still verified business preservation and health. The retry used the same JAR without rebuilding. Both persistent runs used read-only business probes. Authenticated evidence (private evidence: `backend/logs/task11-phase117-P117-8B6D730E733B.log`)

## Phase 11.8 — Approved decisions

1. Approve integrated isolated acceptance from receipt and inventory through allocation, issue, transfer, adjustment, stocktaking correction, reconciled reporting, Dashboard and CSV, with independently calculated expected values.
2. Approve full Maven regression and the complete Task 11 Newman suite against the tested artifact. Include the reporting security findings, measured performance limitations, and independent authenticated Phase 118 verification with business-state preservation.
3. Approve the final acceptance report, performance report, and release manifest tied to the tested artifact. Update README and record verified metrics, deferred work and a release-readiness verdict.
4. Approve preparation of the v0.11.0 release plan. Publication and Task 12 remain subject to separate approval.
## Phase 11.8 — PASS

The isolated integrated journey passed with independently derived stock, valuation, fulfillment, count, expiry, Dashboard and CSV expectations. It also verified a report snapshot across a receipt commit and matched operational fingerprints before and after reporting. The final candidate remains on V42. Integrated evidence (private evidence: `backend/logs/task11-phase118-focused.log`) · [Final report](TASK11_FINAL_ACCEPTANCE_REPORT.md) · [Release plan](TASK11_RELEASE_MANIFEST.md)
Maven clean verify passed 437 tests with zero failures, errors or skips. The tested executable matches the Phase 117 benchmark and the running Phase 118 copy at SHA-256 `8ED73F75F230852819E25BB20509389FB3CA3D0862075D9042C341BC19D08682`. Build evidence (private evidence: `backend/logs/task11-phase118-clean-verify.log`)

Read-only run P118-011FED098AB5 returned RESULT PASS. The complete Newman suite passed 24 requests and 24 assertions in its own session. The independent verifier passed four additional probes and verified the tested JAR, Flyway V42, Hibernate, 48 application tables, six roles and 76 permissions. All 25 business fingerprints, V34 state, both audit histories, V38/V40 posting evidence and all six stocktaking fingerprints were preserved. Both verification sessions were revoked, their bearers returned HTTP 401, and final health was HTTP 200 UP. The earlier verifier exited before authentication. The retry reused the same tested JAR. Authenticated evidence (private evidence: `backend/logs/task11-phase118-P118-011FED098AB5.log`)
