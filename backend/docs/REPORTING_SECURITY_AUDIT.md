# Phase 11.6 reporting security audit

Baseline is Phase 11.5 at Flyway V42 with 429 accepted tests and authenticated run P115-1E5511CB6D0B. The audit covers nine JSON projections, including Dashboard, and all eight allowlisted CSV variants. The authorization matrix records the grant requirements and default-role outcomes. [Authorization matrix](AUTHORIZATION_MATRIX.md#phase-116-route-audit)

## Findings

| Finding | Severity | Evidence and remediation |
| --- | --- | --- |
| Inventory cursor fingerprint conflated an omitted SKU with literal SKU `null` | Low | The initial isolated regression received HTTP 200 when it reused an unfiltered cursor with the literal filter. The request still applied the current grants and warehouse scope. The fingerprint now tags present SKU strings and normalizes their case to match the lookup. The regression requires HTTP 400 for the mismatched cursor and retains successful direct filtering for the literal SKU. Restart any in-progress page sequence started with an explicit SKU before this change. Initial audit run (private evidence: `backend/logs/task11-phase116-audit-initial.log`) |

## Controls exercised

| Area | PostgreSQL and HTTP evidence |
| --- | --- |
| Effective authorization | Each seeded role was exercised against all nine JSON routes and eight CSV variants. Partial grants verified independent order, source, selector, finance and reviewer admissions. Revoking a permission or assigned custom role changed the response with the original bearer. |
| Warehouse and transfer scope | Foreign and nonexistent location IDs return the same guarded response. Tests verify explicit denied warehouses, implicit empty scope after assignment removal, inactive warehouse exclusion, and both-end transfer admission before movement, trend, queue or CSV output. |
| Concurrent authorization | An isolated reader pinned its repeatable-read snapshot, a second transaction removed its warehouse assignment, and the admitted snapshot retained its prior view. Fresh JSON and CSV requests used current scope. Fresh requests using previously issued tokens returned HTTP 401 after account deactivation or session revocation. |
| Financial and blind data | Independent sales commercial and ledger grants, authorized receipt finance, blind count totals, and opt-in reviewer and correction gates are covered. A financial-only discrepancy kept blind-to-cost movement rows, Dashboard buckets and CSV bytes identical. The authorized movement and Dashboard financial projections reported the discrepancy and withheld its amount. |
| Selector and cursor validation | Fractional IDs, repeat parameters, foreign selectors, invalid dates, unsupported variance filters, disallowed posting selectors and malformed or mismatched cursors were rejected. SQL filters bind parameters within the admitted warehouse cohort. |
| CSV and operational integrity | Phase 115 cases cover Unicode, leading zeros, exact decimals, formula-prefix handling, quoting and parsing. The exact 10,000-row and 5 MiB boundaries were exercised. HTTP overflow returned no download headers. The role matrix left balance, reservation, valuation, movement, audit, document and posting fingerprints unchanged. |

## Boundaries and limitations

A page cursor is a continuation boundary. Requests resolve current permissions and scope independently of cursor contents. A new request uses committed authorization, while an already admitted read-only snapshot can finish under its pinned view. This audit makes no claim that a revocation aborts an in-flight response.

Blind stocktaking keeps expected snapshots and variance-derived facts behind the reviewer grant. Independent Inventory and document grants still expose their own authorized facts. This audit preserves those existing permissions. CSV preserves bytes for text identifiers and exact decimals, while spreadsheet auto-formatting still requires text-column import where applicable.

Broad-cohort Purchasing, Sales, Dashboard and CSV workload measurements remain Phase 11.7 work. No new permission or migration is required by the demonstrated finding.

## Acceptance

Full Maven clean verify passed 435 tests with zero failures, errors, or skips. The read-only authenticated run P116-9708F1E0D204 passed all three Newman probes, verified the running JAR and V42, preserved all tracked business and audit evidence, and finished with session revocation, HTTP 401 for the revoked bearer, and HTTP 200 UP. Persistent legacy mutation probes were intentionally skipped. Build evidence (private evidence: `backend/logs/task11-phase116-clean-verify.log`) · Authenticated evidence (private evidence: `backend/logs/task11-phase116-P116-9708F1E0D204.log`)
