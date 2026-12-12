# Task 11 release manifest

**v0.11.0 — End Business Backend.** Based on published v0.10.0 commit `PRIVATE-RELEASE-LEDGER` and the reviewed Task 11 changes. Final acceptance passed and publication was approved.

## Candidate scope

Inventory quantities, valuation and movement history, Purchasing and Sales fulfillment, warehouse distribution and expiry, Stocktaking and correction reporting, Dashboard and eight CSV exports. Current report, domain, financial, reviewer and warehouse grants remain in force. Flyway remains V42. [Final acceptance](TASK11_FINAL_ACCEPTANCE_REPORT.md) · [API](REPORTING_API_DESIGN.md) · [Authorization](AUTHORIZATION_MATRIX.md)

## Tested artifact inventory

| Item | Measured value |
| --- | --- |
| Executable | `backend/target/stockflow-0.0.1-SNAPSHOT.jar` |
| Size | 68,151,408 bytes |
| SHA-256 | `8ED73F75F230852819E25BB20509389FB3CA3D0862075D9042C341BC19D08682` |
| Automated tests | 437 passed, zero failures, errors, or skips |
| Application mappings | 134 business endpoints, 154 v1 handlers, 10 reporting mappings |
| Reporting projections | Nine JSON views and eight CSV variants on one export mapping |
| Database and authorization | 42 Flyway migrations through V42, 48 application tables, six roles, 76 permissions |

The Phase 118 executable, Phase 118 loopback copy and Phase 117 benchmark executable share the same checksum. Maven evidence (private evidence: `backend/logs/task11-phase118-clean-verify.log`)

## Authenticated evidence

Read-only run P118-011FED098AB5 returned RESULT PASS. The complete Newman suite passed 24 requests and 24 assertions in its own session. The independent verifier passed four additional probes and verified the tested JAR, Flyway V42, Hibernate, 48 application tables, six roles and 76 permissions. All 25 business fingerprints, V34 state, both audit histories, V38/V40 posting evidence and all six stocktaking fingerprints were preserved. Both verification sessions were revoked, their bearers returned HTTP 401, and final health was HTTP 200 UP. The earlier verifier exited before authentication. The retry reused the same tested JAR. Authenticated evidence (private evidence: `backend/logs/task11-phase118-P118-011FED098AB5.log`)

## Approved publication procedure

1. Freeze the verified candidate source. Review the complete diff against v0.10.0, confirm the release branch and prior tag, and verify the expected upstream main reference and availability of v0.11.0.
2. Scan the candidate diff for credentials, private keys, tokens, sensitive configuration and populated Postman values. Exclude ignored task specifications, local credentials, logs, build outputs and generated binaries from the source commit. Retain acceptance evidence separately.
3. Verify the selected binary against the accepted SHA-256. The Maven snapshot filename is retained. A packaging or version change that alters binary bytes requires new artifact acceptance.
4. Commit reviewed files, create the annotated v0.11.0 tag, and atomically push main and the tag without force. Verify local HEAD, remote main and the peeled tag resolve to the same commit. Confirm the final Git and backend state.

The supplier return, customer return and posted-document reversal conditions carry forward to v1.0.0. Task 12 remains separately gated.

Broad Dashboard measured 5.00 s median and 5.18 s P95 in isolated testing. Narrow Purchasing increased from 23 to 26 ms. Production deployment and browser-session hardening, recovery, retention, and capacity validation remain roadmap work.
