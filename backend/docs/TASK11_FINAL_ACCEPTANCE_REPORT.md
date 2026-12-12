# Task 11 final acceptance

**PASS. The v0.11.0 release passed final acceptance.** Phase 11.8 uses the accepted Phase 11.7 baseline with 436 passing tests, Flyway V42 and authenticated run P117-8B6D730E733B. [Implementation record](TASK11_IMPLEMENTATION_REPORT.md)

## Integrated reporting evidence

The isolated journey posts 100 units at 50 VND each, then posts 20 more at the same cost while a report snapshot is open. The snapshot continues to show 100 units and 5,000 VND. Sales reserves 30 and issues 20. A 15-unit transfer moves 750 VND to a second warehouse, a five-unit adjustment removes 250 VND, and an independently reviewed count of 78 against 80 creates and posts a two-unit correction worth 100 VND.

| Check | Independently derived expectation |
| --- | --- |
| Source warehouse and original product | 78 physical, 10 reserved, 68 available, 3,900.000000000000 VND |
| Destination | 15 physical and 750.000000000000 VND |
| Separate batch product | Seven units of a different base unit at 20 VND each. Its expiry on the inclusive two-day boundary qualifies as expiring. |
| Source valuation and distribution | 4,040.000000000000 VND across two stocked products. Warehouse summary carries distinct SKU count without a combined quantity. |
| Purchasing | Two completed purchase orders and 6,000 VND receipt acquisition value. |
| Sales | 20 issued, 10 outstanding, zero remaining allocation capacity, and 1,000 VND issue valuation. |
| Stocktaking | Expected 80, observed 78, reviewed variance −2, one posted correction. Blind CSV omits expected, variance and correction columns. |
| Dashboard | Two completed purchases, one partial sale, one expiring batch, one authorized source transfer leg and exact source valuation. |
| CSV and security | CSV retains exact scale-12 values and expiry classification. A one-warehouse viewer cannot select the destination, see the transfer leg, or read money. |

The test compares JSON, Dashboard and CSV, then matches before-and-after fingerprints for inventory, valuation, reservations, movements, stocktaking, audit and posting evidence. The accepted regressions additionally cover legacy evidence, mixed units, cursor boundaries, role changes, redaction and exact CSV overflow limits. The isolated batch fixture is independently seeded at its stated quantity and cost. Integrated evidence (private evidence: `backend/logs/task11-phase118-focused.log`) · [Reporting security audit](REPORTING_SECURITY_AUDIT.md)

## Performance and acceptance criteria

Phase 11.7 measurements are reused. Broad Purchasing moved from 3,090 to 32 ms, Sales from 2,594 to 30 ms, Purchasing CSV from 3,905 to 159 ms, and Sales CSV from 2,650 to 177 ms. Broad Dashboard returned 30 of 30 responses with HTTP 200, at 5.00 s median and 5.18 s P95. Narrow Purchasing increased from 23 to 26 ms. These two remaining limitations are recorded. The approved criteria require representative measurements, consistent snapshots, bounded execution and documented limitations. They specify no production latency target. The local measurements support those criteria and do not establish a production SLA. [Performance report](TASK11_PERFORMANCE_REPORT.md)

## Build and inventory

Maven clean verify passed 437 tests with zero failures, errors or skips, preserving all 436 accepted cases. The annotation-based runtime count observed 134 business endpoints, 154 v1 handlers and 10 reporting mappings. The migration source inventory contains 42 versioned SQL files. The executable is byte-identical to the accepted Phase 11.7 benchmark JAR. Build evidence (private evidence: `backend/logs/task11-phase118-clean-verify.log`) · [Artifact identity](TASK11_RELEASE_MANIFEST.md)

## Authenticated acceptance

Read-only run P118-011FED098AB5 returned RESULT PASS. The complete Newman suite passed 24 requests and 24 assertions in its own session. The independent verifier passed four additional probes and verified the tested JAR, Flyway V42, Hibernate, 48 application tables, six roles and 76 permissions. All 25 business fingerprints, V34 state, both audit histories, V38/V40 posting evidence and all six stocktaking fingerprints were preserved. Both verification sessions were revoked, their bearers returned HTTP 401, and final health was HTTP 200 UP. The earlier verifier exited before authentication. The retry reused the same tested JAR. Authenticated evidence (private evidence: `backend/logs/task11-phase118-P118-011FED098AB5.log`)

## Launch dependencies

Supplier returns, customer returns and posted-document reversal remain conditional v1.0.0 launch requirements. Launch requires an approved operational exception process or separately approved implementation for each. Stock adjustments do not reproduce return fulfillment or reversal effects. Browser-session and deployment hardening, backup and recovery, retention, and production capacity validation remain roadmap work. [Task 10 launch conditions](TASK10_FINAL_ACCEPTANCE_REPORT.md#known-limitations-and-launch-dependencies)
