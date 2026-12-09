# Task 12 final frontend acceptance — Phase 12.12

Candidate: **0.12.0-rc.1**, local and unpublished. Date: 2026-12-09, Asia/Saigon. This report supersedes earlier proposed stack choices and phase-stop instructions; earlier phase records remain historical evidence.

## Verdict and release boundary

**Phase 12.12: PASS for final frontend acceptance. Consolidated Task 12: PASS.** All final frontend checks and nine authenticated disposable production-build journeys passed. No unresolved Critical or High security/data-integrity defect was found. **v0.12.0-rc.1 is ready for owner review as a local release candidate.** Production launch remains gated by accepted medium operational restrictions and separately approved Task 13 infrastructure/system acceptance. This candidate does not authorize Git operations, publication, deployment or Task 13 work.

## Coverage and supported behavior

Controller-source reconciliation finds **160 unique method/path pairs**: 134 business, 14 administration, six original authentication and six browser adapters. Every handler appears in FRONTEND_API_COVERAGE.md. Five original credential/session operations use the accepted browser equivalents; /auth/me is direct. Original bearer authentication remains available to API clients. Integration coverage does not imply 160 independently executed UI journeys. The source audit checks mappings, while the documented matrix and domain contracts define endpoint-specific grants, validation, lifecycle and warehouse ownership.

The 23 module routes cover catalogs, conversions, barcodes, partners, warehouse/location management, inventory/batches/movements/valuation, purchasing/receiving, sales/reservations/issuing, transfers/adjustments, stocktaking/investigation, audit, dashboard/reports and administration. Account routes cover authentication and account security. Authoritative backend KPIs, eight projections and all eight CSV variants are integrated. No client-estimated business metric or unsupported operation was added.

Acceptance fixed two frontend defects: audit LOCATION discovery now uses the selected warehouse's nested collection and correct grants/search filters; stocktaking creation/commands visibly disable under unresolved correction review. No backend source, migration, business logic or dependency changed in this phase. Package metadata identifies the private release candidate.

## Executed evidence and independent business arithmetic

All mutation/security journeys use fresh disposable PostgreSQL 16 databases migrated through V42 and the production dist served over loopback HTTPS. The reusable command is `./frontend/scripts/verify-release-integrations.ps1` from the repository root with Node 24 on PATH. Its nine cases cover catalog, inventory, purchasing, sales, operations, stocktaking, reports, administration and release security. Individual evidence is ignored local `backend/logs/task12-phase1212-<name>-live.json`. Each database and temporary backend is removed in finally blocks; verification sessions are explicitly revoked.

Final run durations including runner setup: catalog 7.5 s; inventory 6.6 s; purchasing 11.2 s; sales 13.2 s; operations 17.3 s; stocktaking 16.6 s; reports 12.2 s; administration 14.5 s plus read-only audit assertions; release security 19.7 s. All nine have one expected pass, zero unexpected failures and zero skips. The added release-security test initially exposed test-only assumptions about numeric scale and the reconciliation field name; these were corrected against the backend DTO before the final passes. No successful evidence is inferred from those failed attempts.

The report journey constructs a coherent lifecycle through authenticated API-assisted setup and then verifies production dashboard/report/download UI. Dedicated production UI journeys separately exercise document creation and commands. It does not claim every fixture operation was a UI click.

| Independent check | Expected result |
| --- | --- |
| Reporting source product: opening 100, receive 20, issue 20, transfer out 15, adjustment −5, linked count correction −2 | 78 physical, 10 reserved, 68 available; inventory value 780.000000000000 VND |
| Destination transfer pool | 15 physical, value 150.000000000000 VND |
| Separate exact-quantity product | 12.123456 physical, value 121.234560000000 VND |
| Source dashboard | Two stocked SKUs, value 901.234560000000 VND; authoritative fulfillment and trend evidence |
| Purchasing partial receipts | 60 + 40 = 100 received; value 1000; frozen conversion evidence and original posting replay |
| Sales partial issues | 60 + 40 = 100 issued; zero remaining stock/value; ledger value 1000 independent of commercial price 99 |
| Weighted-average adjustment | After transfer: source 80/value 800, destination 20/value 200; intra-warehouse transfer conserves pools. Increase 5 at 20 gives 85/value 900. Decrease 5 consumes round-half-up(900×5/85,12) = 52.941176470588; source ends 80/value 847.058823529412 |
| Stocktaking lifecycle | Recounts, independent review and linked correction yield 95 physical/value 950; immutable attempt/correction history retained |
| New restart/security case | Opening 100/value 1000; decrease 1 ends 99/value 990. Exact replay has no further economic effect. Reserve 0.123456 leaves 98.876544 available. Unposted linked correction changes neither stock nor value |

All eight JSON/CSV projection pairs are compared with lossless numeric parsing and CSV decoding, including exact IDs and scale-bearing values. Financial omission, blind-count isolation, bounded export filters, spreadsheet-formula neutralization and unauthorized warehouse access are checked. Existing unit/browser fixtures cover int64 IDs above Number.MAX_SAFE_INTEGER; ordinary fixture IDs are not presented as large-ID database evidence.

## Security and recovery

The new live case tests ADMIN, WAREHOUSE_MANAGER, ACCOUNTANT, STOREKEEPER, WAREHOUSE_STAFF and VIEWER against representative allowed/denied operations. It also tests same-token partial-grant replacement, commercial versus ledger financial isolation, selector authority and scope denial. Administration acceptance covers same-token warehouse/permission revocation, last-active-administrator protection, password reset invalidation, protected ADMIN roles, delegation and redacted DTO/audit payloads.

Real cookies are checked for Secure, HttpOnly and SameSite=Strict. Missing/incorrect CSRF proofs are rejected. Refresh rotation is compared using in-memory hashes without reporting credential values; two tabs restore concurrently. Browser restart uses an actual persistent Edge profile, which is then removed. A real posting commits before its response is dropped; reload, account switching and browser restart retain the original UUID/version. No automatic write occurs. Explicit replay returns the authoritative result and VERIFIED reconciliation without a second inventory effect. Other four-family cases check identical intent recovery, revocation, stale terms and cross-tab exclusion.

Reservation/correction uncertainty is explicitly tested by committing a real command and dropping the response. Reload preserves only UUID guards, blocks a replacement identity and requires authoritative operator reconciliation. A single reservation and a single linked correction draft are confirmed. Quantity/cost bodies are not persisted. This is a documented operational restriction, not self-service recovery after closure. Token-family revocation and /me rejection are asserted during cleanup.

## Regression and UI evidence

New final-candidate checks: TypeScript, ESLint, 52 unit tests, 17 production Edge regression cases, production build and npm dependency audit. Nine authenticated disposable production-build cases are separate from those 17 mocked API browser cases. The live suite provides business evidence; deterministic browser responses isolate layout, cache and error handling.

The 441 accepted backend tests are inherited, not rerun: `backend/logs/task12-security-regression.log` records zero failures/errors/skips and BUILD SUCCESS. Before/after SHA-256 inventories under `backend/logs/phase1212/backend-source-*.json` verify unchanged backend source, tests and runtime resources during this phase. Maven/configuration was not changed. Historical accepted backend modifications already present in the working tree are preserved.

The production browser audit covers all 23 modules at desktop 1440×900, laptop 1280×800, tablet 768×1024 and mobile 375×812, plus login/account routes. It checks headings, bounded requests, error alerts and root overflow. Native labels, keyboard Tab/Escape, dialogs, unsaved changes, loading/error/empty states, financial revocation and exact searchable selection are exercised. Charts have textual/expandable exact data and accessible labels. Solid charcoal, gray, white, cardboard and kraft styling is preserved; no gradients were introduced. Sanitized screenshots under `backend/logs/phase1212/` contain synthetic data; the live screenshot contains disposable inventory only. Representative mobile login/editor and dashboard captures were visually reviewed. This is sampled browser/keyboard acceptance, not WCAG certification or a screen-reader study.

## Persistent protection

Before/after read-only repeatable-read fingerprint checks compare all 47 accepted business fingerprints. The established AUTH_% audit-event exclusion is unchanged. Persistent metadata remains V42/48 tables/six roles/76 permissions. The owner's accepted persistent report-read evidence `backend/logs/task12-phase129-persistent-read.json` is reused; its session was revoked and that login was not repeated. No persistent mutation/security scenario was run.

Final checks passed: all 47 fingerprints match; backend health UP; zero disposable containers, temporary listeners on 18083/5175/5176/5177 or verification profile directories remain. Evidence: `backend/logs/phase1212/final-verification.json`, `persistent-metadata.txt` and the phase preservation files. Test finally blocks assert verification revocation. The existing owner preview and persistent backend are retained.

A documentation cleanup command accidentally emptied the implementation report during final editing. It was restored from two identical existing local checkpoints: all 67,964 original bytes are preserved unchanged, followed by the new status/phase record. `backend/logs/phase1212/report-restoration.json` records verification. No source, build, test evidence, database or Git history was affected.

## Final bundle and loading measurements

Measured from the same accepted dist archived in the [release manifest](TASK12_RELEASE_MANIFEST.md). Gzip below consistently uses Node gzipSync; it is a sum of independently compressed files, not ZIP size. Vite separately prints entry 365.53 kB / 114.90 kB gzip.

| Measure | Final candidate |
| --- | ---: |
| Initial/largest JS entry | 365,537 B / 113,709 B gzip |
| All JavaScript | 530,373 B / 174,813 B gzip |
| Entire dist, 29 files | 561,775 B / 183,727 B summed gzip |
| Largest lazy chunk: AdministrationPage | 18,960 B / 5,878 B gzip |
| SalesPage | 16,308 B / 5,452 B gzip |
| CatalogPage | 14,668 B / 4,554 B gzip |
| OperationsPage | 14,171 B / 4,774 B gzip |

The inherited pre-optimization entry was 503,865 B / 147,441 B gzip: the candidate retains the approximately 27.5% raw entry reduction. Total route code is larger because it contains the complete workspace and split chunks; entry reduction is not a total-build reduction claim.

Five cold samples each used installed headless Edge, fresh contexts, cache disabled, 4× CPU slowdown, 40 ms latency, 1,250,000 B/s bandwidth and fixed 100 ms synthetic API delay. No business test/build ran concurrently. Login median **1,035.4 ms** (range 965.6–1,185.1); dashboard **1,343.6 ms** (1,328.7–1,751.8). These are end-to-visible frontend loading measurements including controlled network/API delay, not pure render CPU time. Raw resource/navigation timings are in `backend/logs/phase1212/after-performance.json`. The earlier Phase 12.11 medians were 952.6/1,229 ms; this run is slower and establishes neither a new improvement nor statistical significance. No repeat was selected to improve the result. Four dashboard viewport captures have no root overflow.

Separately, the real disposable dashboard API wall time was **110 ms**; paired JSON+CSV projection requests ranged **55–84 ms**. Those fixture timings include loopback transport and are not isolated SQL timings. The inherited Task 11 broad dashboard cohort remained approximately 5.00 s median/5.18 s P95; this small fixture does not supersede it. There is no production capacity/SLA claim.

## Limitations and release impact

| Severity | Remaining limitation | Release impact |
| --- | --- | --- |
| Medium operational | Clearing site data, changing origin/profile or losing recovery storage can lose posting identities | Authoritative backend investigation and operator reconciliation; never allocate a replacement UUID blindly |
| Medium operational | Reservation/correction bodies unavailable after closure; UUID-only guard remains | Requires reconciliation and operator review; no invented safe-clear/status API. In-memory exact replay exists before closure |
| Medium usability | No stocktaking collection/general edit; some expert forensic or partial-grant references require known exact IDs | Supported detail/audit/report paths only; discovery enhancements require separate approval |
| Medium concurrency | Administration full replacements lack optimistic versions and other-account effective-access API | Review current assignments and avoid concurrent administrative replacement; server delegation remains authoritative |
| Medium performance | Broad backend report latency and independent report/CSV snapshots | Bound filters; generated timestamps matter. Local measurements establish no capacity or SLA |
| Launch gate | Trusted TLS/HSTS, network isolation, secret provisioning, backups/restore, monitoring/retention, proxy/rate policy and deployment/load acceptance | Task 13 prerequisites; not implemented or certified here |
| Future launch scope | Supplier/customer returns and posted-document reversal remain inherited conditional v1.0 requirements | Separate product/operational approval before the relevant production launch |

No unresolved Critical or High finding may be accepted as PASS. Medium operational restrictions must be accepted by the owner. This phase prepares an unpublished frontend RC, not a production deployment authorization. No commit, push, tag, publication or extra workspace was created.

## Local previews and reproduction

Start the existing backend with `./backend/run-dev.ps1`, then from frontend use Node 24, `npm ci`, `npm run dev`. Reuse existing ignored local keys/environment; never replace them. Preview: https://localhost:5173/workspace/dashboard, /workspace/reports, /workspace/stocktaking, /workspace/users and /workspace/roles with authenticated grants. For production preview, stop any listener on 5173 that you own, run `npm run build`, then `npm run preview -- --host localhost --port 5173`. The backend browser origin must match exact HTTPS origin; local self-signed certificates are not production TLS.

For deterministic Edge checks, set STOCKFLOW_PRODUCTION_E2E=1, STOCKFLOW_E2E_PORT=5176 and STOCKFLOW_ACCEPTANCE_PHASE=1212, then invoke `node node_modules/@playwright/test/cli.js test --grep-invert 'isolated|live'` from frontend. Use direct Node invocation on Windows to preserve the regex. For controlled performance, after other work stops set STOCKFLOW_ACCEPTANCE_PHASE=1212 and run `node scripts/measure-frontend.mjs after`. No production credential is needed by these synthetic tests. Disposable integration credentials are generated in process and not recorded.
