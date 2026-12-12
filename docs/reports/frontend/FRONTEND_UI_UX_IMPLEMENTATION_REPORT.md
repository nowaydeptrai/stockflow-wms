ï»¿# Frontend UI/UX implementation report

UI.5.R review is closed with **conditional local engineering acceptance**, with accessibility acceptance incomplete. Ten isolated passing cases are reused and the supplementary accessibility browser check passes; manual speech/zoom/OS contrast/physical touch and the timing exception remain unresolved. Full WCAG 2.2 AA conformance is not established. **Task 14 is NOT READY**; public release remains **BLOCKED**. Cost: **0 VND**. See the [UI.5.R final report](UI5R_FINAL_REPORT.md) and [historical final report](FRONTEND_UI_UX_FINAL_ACCEPTANCE_REPORT.md).

## Accepted UI.1 evidence

UI.1 passes the targeted local checks. Public release remains BLOCKED. Cost was 0 VND.

The Workspace now has a scrollable desktop sidebar, functional icons and a bounded mobile drawer. Shared industrial gray and kraft tokens cover type, spacing, sizes, surfaces and focus. The table wrapper contains horizontal scrolling and aligns exact numeric text without coercion. FactView spans complex sections across the detail area, and conversion evidence opens on demand. Filters, reference pickers, pagination and native dialogs share responsive sizing.

Changed files:

- Workspace and entry point -- `frontend/src/app/Workspace.tsx`, `frontend/src/main.tsx`.
- Shared UI -- `frontend/src/shared/ui/foundations.css`, `controls.tsx`, `ModuleIcon.tsx`, `value-presentation.ts`, `foundations.test.ts` in the same directory.
- Detail and inventory presentation -- `frontend/src/features/purchasing/FactView.tsx`, `frontend/src/features/inventory/InventoryPage.tsx`.

| Measurement | Audit baseline | UI.1 |
|---|---:|---:|
| Desktop movement row height, eight rows | 537 px | 56.2â€“56.7 px |
| Desktop movement page height | 5,032 px | 1,172 px |
| Mobile movement row height | â€” | 61â€“61.5 px |
| Document width at 390 px, balances, movements and reports | 410 px each | 390 px each |
| Document width at 320 px, same routes | 410 px where sampled | 320 px each |
| Mobile open navigation height at 390 Ã— 844 | 1,337 px | 844 px |
| Main top with mobile navigation open | 1,464 px | 85 px |

All three routes fit the document at 1440, 1024, 390 and 320 px. Wide tables still scroll within their named regions. Edge verified keyboard table scrolling, exact conversion evidence, rendered sales order/issue and transfer detail, mobile focus containment and Escape restoration, and product dialog focus, width and Escape restoration. The first browser pass found a drawer focus restoration defect. A focused rerun verified the fix. No page errors were recorded. Four targeted unit tests, type check, lint and production build passed. The original 23-route audit and its 121 screenshots were reused.

## Screenshot comparisons

Evidence lives under `backend/logs/`. Candidate screenshots mask the account disclosure and sign-in fields. Browser measurements are in `ui1/browser.json`.

| View | Before in ui-ux-audit | After in ui1 |
|---|---|---|
| Desktop movements | 11-inventory-movements-desktop.png (private evidence: `backend/logs/ui-ux-audit/11-inventory-movements-desktop.png`) | 1440-inventory-movements.png (private evidence: `backend/logs/ui1/1440-inventory-movements.png`) |
| Mobile balances | mobile-all-inventory-balances.png (private evidence: `backend/logs/ui-ux-audit/mobile-all-inventory-balances.png`) | 390-inventory-balances.png (private evidence: `backend/logs/ui1/390-inventory-balances.png`) |
| Mobile movements | mobile-all-inventory-movements.png (private evidence: `backend/logs/ui-ux-audit/mobile-all-inventory-movements.png`) | 390-inventory-movements.png (private evidence: `backend/logs/ui1/390-inventory-movements.png`) |
| Small reports | responsive-small-reports.png (private evidence: `backend/logs/ui-ux-audit/responsive-small-reports.png`) | 320-reports.png (private evidence: `backend/logs/ui1/320-reports.png`) |
| Mobile drawer, first viewport | mobile-menu-firstfold.png (private evidence: `backend/logs/ui-ux-audit/mobile-menu-firstfold.png`) | 390-navigation-open.png (private evidence: `backend/logs/ui1/390-navigation-open.png`) |
| Sales order detail | workflow-detail-sales-orders.png (private evidence: `backend/logs/ui-ux-audit/workflow-detail-sales-orders.png`) | 1440-detail-sales-orders.png (private evidence: `backend/logs/ui1/1440-detail-sales-orders.png`) |

## Preservation and open items

Verification used a separate loopback Compose project, fresh TLS, signing and database secrets, and a clone of the synthetic demo business data. The built static assets were mounted read-only over the accepted frontend runtime. No new image was required. Business writes were blocked during browser verification. The running accepted demo and development containers kept their original start times.

All 47 owner fingerprints, 47 demo business fingerprints, 19 accepted image references and prior evidence matched. The 111-entry manifest was preserved. Of its live paths, 106 still match the original hashes and five are the authorized UI.1 source edits. All five pre-edit hashes match the original manifest. The accepted review ZIP still matches its recorded SHA-256.

The disposable Compose stack and temporary CA were removed. Windows denied removal of the disposable read-only secret files, and the tool rejected the subsequent recursive cleanup command. The isolated directory remains under LocalAppData. Prior logs and sanitized screenshots remain available.

Wide tables still require lateral scrolling, and long mobile filter forms remain. Screen-reader and full accessibility acceptance remain open. Task 13 blockers remain the 21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance. UI.1 stops here.


## UI.2 - catalog and inventory acceptance

Completed on 2026-12-10 (Asia/Saigon). UI.0-UI.1 evidence and shared components were reused; the full 23-route audit was not repeated. This phase stops at UI.2. No UI.3, Task 14, commit, tag, push or public deployment was performed.

Catalog filters now keep search/status primary and disclose sorting, hierarchy, unit and tracking filters. Inventory keeps product/location/type primary and discloses secondary selectors. Closed disclosures retain submitted values; Clear filters resets both selected references and applied filters. Exact SKU lookup and quantity preview are optional disclosures. Searchable, paginated native reference pickers retain permission gating, exact-ID fallback and explicit no-match feedback, with unnecessary first-page Previous controls removed.

Product lists show category/base-unit context, category rows identify their parent or root, partners show contact information, and conversions show named units with their exact factor. Product details resolve authorized references. Barcode selection has a meaningful initial state and retained product context. Warehouse/location views show named warehouse context, readable sorting and lifecycle badges; locations remain an explicitly flat directory, without invented hierarchy.

Inventory balances place physical/reserved/available quantities together. Movements put quantity, direction, type and business time before secondary evidence. Authorized product, unit, warehouse and scoped location names/codes replace primary ID-only cells. IDs remain in links, accessible reference text/title metadata or evidence. Label reads are bounded by displayed records, share only concurrent requests and remount with identity/scope; no persistent cross-scope cache or new endpoint was introduced. A denied or unavailable reference retains its exact identifier.

Quantity and money grouping operates on strings and preserves every fractional digit; only known quantity/money fields are formatted, never numeric batch identifiers. Business timestamps display UTC+07 with all source fractional digits, retaining the original ISO text in accessible metadata. Catalog reference errors now describe the actual inline error element. Existing write commands, versioning, dirty guards, scope, financial permissions and APIs are unchanged. No dependency, image, gradient or fabricated metric was added.

### Changed source files

- `frontend/src/features/catalog/`: `CatalogPage.tsx`, `CatalogForm.tsx`, `Lookup.tsx`, new `EntityReference.tsx`.
- `frontend/src/features/inventory/`: `InventoryPage.tsx`, `WarehousePage.tsx`, `contracts.ts` (presentation column ordering and headings only).
- `frontend/src/shared/ui/`: `foundations.css`, `foundations.test.ts`, `value-presentation.ts`, new `BusinessValue.tsx`.
- This report and `docs/reports/frontend/FRONTEND_UI_UX_IMPROVEMENT_PLAN.md`.

### Verification and visual evidence

The isolated loopback Compose project `stockflow-prod-ui2-a48366eef3` used fresh database/signing/TLS secrets and a clone of accepted synthetic business data. Candidate assets were built under `.temp/ui2-work/frontend` and mounted read-only over the accepted runtime image. Business mutations were blocked in browser contexts; authentication effects occurred only on the clone. No accepted image was rebuilt or retagged.

All **13 targeted tests**, TypeScript, ESLint and production build pass. Logs and results are in checks.json (private evidence: `backend/logs/ui2/checks.json`). Tests cover large identifiers, exact decimals, financial projection omission, absent versus zero valuation, compact conversion evidence and microsecond business-time display. The initial setup's trigger-protected truncate failed; the existing UI.1 replica-mode clone procedure recovered only the disposable database. Intermediate TypeScript/encoding problems and a hidden-text overflow regression were corrected before acceptance. Intermediate browser evidence remains in `iteration1` through `iteration3`.

Real Microsoft Edge checked 14 UI.2 route/view states at **1440, 1024, 390 and 320 px**: products, categories, units, conversions, barcodes, suppliers, customers, warehouses, locations, balances, availability, valuation, movements and batches. There are **56 comparable before/after route captures**, plus evidence/detail/dialog captures. Every final document width equals its viewport width; wide tables scroll in named keyboard-accessible regions. No page errors were recorded. Final consolidated measurements are in acceptance-browser.json (private evidence: `backend/logs/ui2/acceptance-browser.json`).

| Measurement | Before UI.2 | Final UI.2 |
|---|---:|---:|
| Product page height, 1440 px | 1,319 px | 1,000 px |
| Product page height, 390 / 320 px | 1,537 / 1,557 px | 844 / 800 px |
| Balance page height, 1024 px | 999 px | 803 px |
| Balance page height, 390 / 320 px | 1,614 / 1,642 px | 1,141 / 1,169 px |
| Movement page height, 1440 / 1024 px | 1,172 / 1,292 px | 1,103 / 1,103 px |
| Movement page height, 390 / 320 px | 2,372 / 2,372 px | 1,578 / 1,578 px |
| Movement row height, desktop / mobile | UI.1 compact baseline | 56.1-56.6 / 61-61.5 px |
| Product dialog client/scroll width, 390 / 320 px | reused UI.1 dialog foundation | 364/364 / 294/294 px |

| Comparable view | Before | After |
|---|---|---|
| 390 px products | before (private evidence: `backend/logs/ui2/before-390-products.png`) | after (private evidence: `backend/logs/ui2/after-390-products.png`) |
| 320 px products | before (private evidence: `backend/logs/ui2/before-320-products.png`) | after (private evidence: `backend/logs/ui2/after-320-products.png`) |
| 1440 px balances | before (private evidence: `backend/logs/ui2/before-1440-inventory-balances.png`) | after (private evidence: `backend/logs/ui2/after-1440-inventory-balances.png`) |
| 1024 px movements | before (private evidence: `backend/logs/ui2/before-1024-inventory-movements.png`) | after (private evidence: `backend/logs/ui2/after-1024-inventory-movements.png`) |
| 390 px locations | before (private evidence: `backend/logs/ui2/before-390-locations.png`) | after (private evidence: `backend/logs/ui2/after-390-locations.png`) |

Interaction checks (private evidence: `backend/logs/ui2/interaction-browser.json`) passed closed-filter exact-ID retention, reset, reference search/no-match, initial modal focus, Escape/dirty-guard restoration, narrow dialogs, named product/unit/warehouse context, barcode selection, exact availability `15.000000 / 3.000000 / 12.000000`, and restricted-viewer valuation hiding/denial. The validation pass confirmed focused error summary and described invalid SKU feedback without sending a business write: validation evidence (private evidence: `backend/logs/ui2/validation-browser.json`). Native search inputs consume Escape to clear search before modal cancellation; the keyboard check focuses Cancel before testing modal Escape.

### Preservation, cleanup and limits

Preservation checks (private evidence: `backend/logs/ui2/preservation.json`) pass all 47 owner fingerprints, all 47 accepted demo business fingerprints, 19 accepted image references, protected secrets, prior evidence and original production/development container start times. The 1,148-entry pre-edit file baseline includes 590 prior evidence paths (some source entries also have slash-normalized aliases). Only the authorized source/report paths differ. Source reconciliation (private evidence: `backend/logs/ui2/source-reconciliation.json`) records every pre-edit/current hash and both new source paths. The original 111-entry release manifest is unchanged: 101 live entries match its hashes, four are accepted UI.1 source edits and six are authorized UI.2 source edits. All release binaries/archives, including the accepted review ZIP, remain hash-identical. The production demo was neither rebuilt nor restarted.

The isolated UI.2 containers, network and volume were removed; sanitized evidence and candidate build remain locally. Disposable filesystem cleanup is incomplete. Before editing, the UI.1 setup/instance records and directory metadata established `${LOCALAPPDATA}\StockFlowUI1-<instance>` as disposable and distinct from active demo secrets. Automatic approval review rejected the narrowly scoped removal command as **blocked by policy**, before execution. Cleanup stopped without another deletion mechanism. Owner cleanup remains required for that directory and the new `${LOCALAPPDATA}\StockFlowUI2-<instance>` secret directory. Temporary CA removal stalled and was cancelled without a force retry. The certificate remains in `CurrentUser/Root`, thumbprint `7F5F8DC98834C25600F6654A0BDD5FB652C4BBCF`, and needs owner removal. The computer-use skill (historical host-local reference: `${USERPROFILE}/.codex/plugins/cache/openai-bundled/computer-use/26.1201.41126/skills/computer-use/SKILL.md`) requires guidance (historical host-local reference: `${USERPROFILE}/.codex/plugins/cache/openai-bundled/computer-use/26.1201.41126/docs/guidance.md`) that says: "Do not act on security or privacy permission requests." No Windows security confirmation was automated. Active demo secrets were not deleted or modified. See cleanup status (private evidence: `backend/logs/ui2/cleanup.json`).

Wide ledgers intentionally require horizontal scrolling; long business names can increase row heights. Synthetic demo data is small, batches/categories may be empty, and this phase does not claim high-volume, full screen-reader or WCAG acceptance. Full report projections remain in their later planned phase. Public release stays BLOCKED by the unchanged Task 13 issues: **21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance**. Cost remains **0 VND**.


## UI.3 - document and business workflow acceptance

Completed on 2026-12-10 (Asia/Saigon). UI.0-UI.2 foundations, exact-value presentation, reference pickers, table containment and prior evidence were reused. No completed full audit was repeated. Cost remains **0 VND**. This is local UI.3 acceptance; public release remains **BLOCKED**.

### Workflow improvements and source changes

The seven document modules now share a business-first header, lifecycle badge, authorized reference labels and a full-width line table. Document lists use compact status/reference/date columns. Purchase and sales fulfillment show the real ordered, posted/issued, reserved and outstanding projections; detailed financial, trace and reconciliation evidence remains in named disclosures. Saved conversion snapshots and original identifiers remain available. No totals or financial data are invented or recomputed.

Transfer details explicitly separate source and destination warehouses; location names resolve against the correct source/destination scope. Adjustment rows retain positive quantity magnitudes and their saved increase/decrease direction. Stocktaking shows named coordinates and unit context in a keyboard-scrollable table while retaining the blind projection and explicit-zero distinction. Staff cannot reveal expected quantities; review and correction gates remain unchanged.

Line editors use responsive grids and persistent actions. Product, unit, location and batch fields reuse bounded authorized search; warehouse search filters only the provider's existing authorized scope. Source-line options include product names/codes while preserving exact line IDs. Goods issue claims retain recipient-bound password-masked credentials and whole-reservation semantics. Validation summaries receive focus and describe the affected line groups. Confirmation dialogs have explicit return actions, and posting/recovery presentation is structured without changing its command, UUID, version, cross-tab locking or durable recovery logic.

Changed existing source files:

- Purchasing: `frontend/src/features/purchasing/PurchasingPage.tsx`, `DocumentEditor.tsx`, `Posting.tsx`.
- Sales: `frontend/src/features/sales/SalesPage.tsx`, `IssueEditor.tsx`, `Allocations.tsx`.
- Operations: `frontend/src/features/operations/OperationsPage.tsx`, `OperationEditor.tsx`.
- Stocktaking: `frontend/src/features/stocktaking/StocktakingPage.tsx`.
- Shared style: `frontend/src/shared/ui/foundations.css`.

New source files: `frontend/src/features/purchasing/DocumentView.tsx`, `document-presentation.test.ts`, and `frontend/src/features/catalog/ScopedWarehousePicker.tsx`. This report and the improvement plan are also updated. Backend sources, API/decimal decoders, transaction/recovery modules, permissions and dependency manifests are unchanged.

### Verification

All **37 targeted tests in nine files**, TypeScript, lint and the production build pass. Check results (private evidence: `backend/logs/ui3/checks.json`) and logs are retained. Tests cover exact signed decimals/large identifiers, absent versus zero data, restricted financial projections, immutable conversions, independent approval and stocktaking contracts, and recovery identity validation. New presentation tests verify that no unavailable outstanding quantity or financial column is invented.

Authenticated Microsoft Edge verification used `stockflow-prod-ui3-bd4f084973`, a separate loopback Compose stack with fresh database/signing/TLS secrets and a real clone of the synthetic demo. Static candidate assets were built under `.temp/ui3-work/frontend` and mounted read-only over the accepted frontend image. TLS validation was relaxed only in disposable Playwright contexts for this self-signed loopback endpoint; **no trusted CA was installed and no certificate security confirmation was automated**. Real business writes below affected only the clone. Authentication/audit effects were also confined to the clone.

The browser captured **84 comparable before/after pairs**: seven modules, each with list/detail/editor states, at **1440, 1024, 390 and 320 px**. There are 56 list/detail layout samples plus 28 modal measurements. Every final document width equals the viewport; every editor scroll width equals its client width and initial focus is inside the modal. No page errors were recorded. Consolidated browser evidence (private evidence: `backend/logs/ui3/acceptance-browser.json`) includes measurements, interaction checks and workflow checks.

| Detail layout | Before UI.3 | After UI.3 |
|---|---:|---:|
| Purchase order, 1440 px page height | 1,548 px | 1,363 px |
| Purchase order, 390 px page height | 2,596 px | 1,682 px |
| Goods receipt, 390 px page height | 1,393 px | 889 px |
| Sales order, 390 px page height | 4,548 px | 3,339 px |
| Goods issue, 390 px page height | 1,521 px | 939 px |
| Transfer, 390 px page height | 2,769 px | 1,673 px |
| Adjustment, 390 px page height | 2,750 px | 1,585 px |
| Stocktake, 390 px page height | 2,583 px | 1,791 px |
| Transfer first line table top, 1440 px | 801 px | 465 px |
| Adjustment first line table top, 1440 px | 859 px | 382 px |
| Transfer editor client / scroll width, 390 px | reused bounded modal foundation | 364 / 364 px |
| Transfer editor client / scroll width, 320 px | reused bounded modal foundation | 294 / 294 px |

| Comparable screenshot | Before | After |
|---|---|---|
| 1440 px purchase order | before (private evidence: `backend/logs/ui3/before-1440-purchase-orders-detail.png`) | after (private evidence: `backend/logs/ui3/after-1440-purchase-orders-detail.png`) |
| 1024 px transfer editor | before (private evidence: `backend/logs/ui3/before-1024-stock-transfers-editor.png`) | after (private evidence: `backend/logs/ui3/after-1024-stock-transfers-editor.png`) |
| 390 px sales order | before (private evidence: `backend/logs/ui3/before-390-sales-orders-detail.png`) | after (private evidence: `backend/logs/ui3/after-390-sales-orders-detail.png`) |
| 320 px goods issue | before (private evidence: `backend/logs/ui3/before-320-goods-issues-detail.png`) | after (private evidence: `backend/logs/ui3/after-320-goods-issues-detail.png`) |
| 390 px stocktake | before (private evidence: `backend/logs/ui3/before-390-stocktaking-detail.png`) | after (private evidence: `backend/logs/ui3/after-390-stocktaking-detail.png`) |

Real workflow results (private evidence: `backend/logs/ui3/workflows.json`) passed all 13 checks:

- A purchase order was created, submitted and approved through UI. Receipts of **6 + 4** fulfilled the exact ordered quantity **10**, first showing outstanding **4**, then **0**. A stale version was rejected with HTTP 409.
- The first receipt committed on the backend, then its response was deliberately lost. After reload, no automatic repost occurred. Explicit recovery reused the original path, UUID and version; there remained exactly one source receipt movement. Unconfirmed state (private evidence: `backend/logs/ui3/workflow-unconfirmed-receipt.png`), partial purchase fulfillment (private evidence: `backend/logs/ui3/workflow-partial-purchase-fulfillment.png`).
- A sales order for **4** used two whole reservations and recipient-bound claims, posting two goods issues of **2** through UI. Final authoritative fulfillment showed issued **4**, reserved **0** and outstanding **0**. Partial sales fulfillment (private evidence: `backend/logs/ui3/workflow-partial-sales-fulfillment.png`).
- A legitimate same-warehouse transfer and a decrease adjustment were created/submitted/posted through UI. Maker approval was disabled and rejected by backend HTTP 403; an independent synthetic checker approved. Both reconciliation responses reported `reconciliationStatus: VERIFIED`. Maker restriction (private evidence: `backend/logs/ui3/workflow-stock-transfers-maker-denied.png`), posted adjustment (private evidence: `backend/logs/ui3/workflow-stock-adjustments-posted.png`).
- The viewer was denied document read and mutation. A scoped authorized nonfinancial reader received no unit prices and had no price column. Staff recorded an explicit `0.000000` blind observation, could not request expected quantities (HTTP 403), and an independent checker reviewed it; the creator's review was rejected. Blind observation (private evidence: `backend/logs/ui3/workflow-blind-explicit-zero.png`), nonfinancial view (private evidence: `backend/logs/ui3/interaction-1024-nonfinancial-document.png`).

Interaction checks (private evidence: `backend/logs/ui3/interaction-browser.json`) also passed warehouse-search selection retention, invalid-draft feedback with **no business write**, focused/described validation, dirty guard/focus return, keyboard horizontal scrolling and exact saved conversion evidence. Four existing supplemental **modeled API browser fixtures**, one per posting family, passed durable replay after reload: recovery results (private evidence: `backend/logs/ui3/recovery-browser.json`). These supplement the real committed-response-loss test; they are not presented as real backend economic evidence.

An initial lint pass found a stray byte-order mark and an exported helper; both were fixed. Harness runs were corrected for exact labels and actual API projection/permission shapes, then resumed from completed transaction checkpoints rather than replaying those writes. Read-reference decoding now degrades to the exact ID if a label response is malformed. Intermediate evidence and failure logs remain under `ui3/iteration1` and `iteration2`.

### Preservation and cleanup

Preservation checks (private evidence: `backend/logs/ui3/preservation.json`) pass all **47 owner fingerprints**, **47 accepted demo business fingerprints**, **19 accepted image references**, protected secrets, all prior evidence and original running demo/development container start times. The 1,405-entry pre-edit file baseline reconciles only authorized source/report changes. Source reconciliation (private evidence: `backend/logs/ui3/source-reconciliation.json`) records each pre-edit/current hash and the three new files. The original 111-entry release manifest is unchanged: **92** live entries still match its hashes, **10** are accepted UI.0-UI.2 source edits and **9** are authorized UI.3 source edits. Release binaries/archives, including the accepted review ZIP, remain unchanged. The production demo was neither rebuilt nor restarted.

The isolated UI.3 containers, volume and network were removed. No UI.3 trusted CA was installed, so no host trust removal was needed. Candidate artifacts, synthetic evidence and `${LOCALAPPDATA}\StockFlowUI3-<instance>` remain locally; the disposable secret directory needs owner cleanup. No filesystem deletion or alternate removal mechanism was attempted.

Historical UI.1/UI.2 reports retain their original policy-blocked cleanup record. The read-only final recheck found both `${LOCALAPPDATA}\StockFlowUI1-<instance>` and `${LOCALAPPDATA}\StockFlowUI2-<instance>` **PathNotFound**. The previously retained UI.2 CA thumbprint `7F5F8DC98834C25600F6654A0BDD5FB652C4BBCF` was also absent from `CurrentUser/Root`. This phase did not remove them; who or when resolved those prior items is unverified. No approval restriction was bypassed. See cleanup record (private evidence: `backend/logs/ui3/cleanup.json`).

Remaining limits: wide ledgers deliberately scroll within named regions; long mobile editors scroll vertically; the dataset is small and does not certify every batch/expiry, positive-cost adjustment, 200-line or transaction edge case. Full screen-reader/WCAG acceptance remains open. Stocktaking correction contracts were retained, but this representative run did not post a count-generated correction. These limits do not waive any business or release gate.

All Task 13 blockers remain: **21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance**. **0 VND. Stop after UI.3. No UI.4 or Task 14; no commit, tag, push or public deployment.**


## UI.4 - dashboard, reporting and administration acceptance

Completed 2026-12-10 (Asia/Saigon). **Local UI.4 acceptance: PASS. Cost: 0 VND. Public release: BLOCKED.** Accepted UI.0-UI.3 components and evidence were reused; no completed audit was repeated. UI.5 and Task 14 have not started.

### Improvements and changed files

The dashboard now uses a named authorized warehouse reference, business-time freshness, a collapsible reporting window, a compact primary KPI row, separate value/evidence typography and clearer report navigation. Snapshot queues and business-window measures retain their distinct explanations. Charts have bounded horizontal scrolling for readable axes, distinct line styles/bar hatching, and named exact-data alternatives. Individual marks no longer create dozens of Tab stops. Sparse movement-count maps retain the API's known-zero semantics; a missing movement section or explicit missing value remains a gap. No revenue, profit, utilization, totals or unsupported KPIs were added.

All eight reporting projections reuse authorized references, exact quantity/money/date presentation and lifecycle/evidence labels. Money has separate amount, currency and evidence; progress/variance/correction objects use compact labeled summaries rather than recursive primary cells. Full row evidence remains available. Primary filters are compact, advanced inputs remain mounted and retain their values, applied filters are visible, and Clear report filters restarts the projection. Cursor history provides bounded previous/next navigation without invented totals. CSV feedback covers preparation, success and failure; downloads preserve the authenticated response bytes and matching scope/filters while excluding cursor/page limits.

User creation and the permission registry are separate disclosures. Account lifecycle/security has a named section. Permission assignment uses finer resource groups with selected/shown counts, wrap-safe labels, search and selected-only views. Role, permission and warehouse changes show exact additions/removals before the unchanged command. Hidden selections remain in the complete set, and warehouse removal marks the editor dirty. Protected ADMIN/self/delegation restrictions remain enforced. Other accounts' assigned roles are never described as their effective permissions.

Audit rows show business timestamps, readable action/lifecycle labels with original action codes, authorized warehouse references and exact entity identifiers. Newer/older navigation uses cursor history. The existing metadata whitelist is unchanged; raw audit payloads are never rendered. Loading, empty, denied, unavailable and error presentations retain explicit text and safe read retries. Zero, not-recorded null, omitted fields, unavailable financial evidence and discrepancies remain distinct.

Modified existing sources (seven):

- `frontend/src/features/reporting/DashboardPage.tsx`, `CountChart.tsx`, `ReportFilters.tsx`, `ReportsPage.tsx`.
- `frontend/src/features/administration/AdministrationPage.tsx`.
- `frontend/src/features/stocktaking/AuditPage.tsx`.
- `frontend/src/shared/ui/foundations.css`.

New sources (four): `frontend/src/features/reporting/ReportCell.tsx`, `presentation.test.ts`; `frontend/src/features/administration/presentation.ts`, `presentation.test.ts`. This report and `docs/reports/frontend/FRONTEND_UI_UX_IMPROVEMENT_PLAN.md` are updated. Backend sources, APIs, database schema, business rules, decoders, authentication/recovery logic and dependency manifests are unchanged. The industrial gray/kraft direction remains; no gradient, new dependency, image or decorative chart was introduced.

### Verification and screenshots

Frontend checks (private evidence: `backend/logs/ui4/checks.json`) pass: **25 targeted tests in six files**, TypeScript, lint and production build. The focused tests cover exact decimals/large identifiers, financial and blind projections, missing/null/zero/discrepancy presentation, complete assignment differences and bounded chart keyboard stops. The existing **two backend CSV security tests** also pass in a separate source/build directory: result (private evidence: `backend/logs/ui4/csv-security-test.json`), log (private evidence: `backend/logs/ui4/csv-security-test.log`). They verify formula-prefix protection, Unicode/quoting/leading-zero preservation, exact typed decimals and export limits. Accepted backend targets were not rebuilt.

Authenticated Microsoft Edge verification used only `stockflow-prod-ui4-c2a71d87a2`: a separate loopback Compose stack with fresh database/signing/TLS secrets, accepted runtime images and a clone of synthetic demo data. Candidate static assets were mounted read-only from `.temp/ui4-work/frontend/dist`. Self-signed TLS validation was relaxed only in disposable Playwright contexts. No CA was installed and no Windows security confirmation was automated. All fixture writes and authentication/audit effects were confined to this clone.

Real-backend security checks (private evidence: `backend/logs/ui4/security-browser.json`) pass all **12 checks**: all eight reports and CSV endpoints; dashboard/quantity/distribution stocked-SKU agreement; purchasing/sales open/completed/cancelled summary agreement; exact-string dashboard/valuation agreement; financial denial and omission; blind-report omission and variance denial; a real unassigned second warehouse's read/export isolation; admin/audit restrictions and protected-admin conflicts; restricted browser routes; permission revocation on an existing token and mounted browser report; warehouse revocation on an existing token. Dashboard financial denial correctly means omission where the API supports partial admission; valuation/export denial is HTTP 403. Protected ADMIN conflicts return 409, and revoked warehouse metadata is concealed with 404. These existing semantics were retained.

Interaction evidence (private evidence: `backend/logs/ui4/interactions-browser.json`) passes search-hidden selection retention and exact confirmation differences, protected ADMIN/self controls, real cursor next/previous restoration, and byte-identical browser CSV downloads with matching filters and no cursor/limit leakage. Read interaction contexts blocked business writes and asserted none were attempted. Explicitly **modeled read fixtures**, separate from real-backend evidence, verify loading, empty, HTTP 403/503 feedback and HTTP 413 export failure without any partial download. They do not claim real backend timeouts or oversized datasets.

There are **56 comparable before/after pairs**: dashboard, all eight projections, audit, user list/detail and role list/detail, each at **1440, 1024, 390 and 320 px**. Every final document width equals its viewport; no page errors occurred. Frozen UI.3 assets and the final candidate use the same operator, warehouse, route, reporting window and synthetic business state. The isolated database was restored from the unchanged demo between security fixtures and final comparison captures: capture reset (private evidence: `backend/logs/ui4/capture-reset.json`). Measurements (private evidence: `backend/logs/ui4/acceptance-browser.json`) and the complete screenshot index (private evidence: `backend/logs/ui4/SCREENSHOT_INDEX.md`) are retained.

| Comparable view | Before | After |
|---|---:|---:|
| 390 px role detail page height | 11,072 px | 2,775 px |
| 320 px role detail page height | 11,142 px | 2,996 px |
| 390 px purchasing report page height | 2,216 px | 1,669 px |
| 390 px dashboard page height | 4,046 px | 3,935 px |
| 320 px dashboard page height | 4,404 px | 4,097 px |
| 1440 px dashboard page height | 2,638 px | 2,642 px |

Dashboard acceptance is based on hierarchy, evidence clarity and contained charts, not an arbitrary page-height reduction.

| Screenshot | Before | After |
|---|---|---|
| 1440 px dashboard | before (private evidence: `backend/logs/ui4/before-1440-dashboard.png`) | after (private evidence: `backend/logs/ui4/after-1440-dashboard.png`) |
| 1024 px quantities | before (private evidence: `backend/logs/ui4/before-1024-reports-inventory-quantities.png`) | after (private evidence: `backend/logs/ui4/after-1024-reports-inventory-quantities.png`) |
| 390 px role detail | before (private evidence: `backend/logs/ui4/before-390-roles-detail.png`) | after (private evidence: `backend/logs/ui4/after-390-roles-detail.png`) |
| 320 px dashboard | before (private evidence: `backend/logs/ui4/before-320-dashboard.png`) | after (private evidence: `backend/logs/ui4/after-320-dashboard.png`) |

Intermediate harness expectations were corrected for login readiness, exact accessible labels, API account envelopes, whitespace and real denial semantics. A mutable-build baseline was rejected and repeated against frozen accepted UI.3 assets. Final results above are from the corrected runs; no failed assertion was treated as acceptance.

### Preservation, UI.3 cleanup and limits

Preservation (private evidence: `backend/logs/ui4/preservation.json`) passes all **47 owner fingerprints, 47 demo business fingerprints and 19 accepted image references**, protected secrets, prior evidence and original production/development container start times. The **1,718-entry pre-edit baseline** reconciles only the seven authorized existing source files and two documents. Source reconciliation (private evidence: `backend/logs/ui4/source-reconciliation.json`) records those hashes and the four new sources. The original 111-entry release manifest is unchanged: **86** live entries still match the release hashes, **19** are accepted UI.0-UI.3 source differences and **six** are UI.4 source changes. All release binaries/archives and accepted images remain unchanged. The active production demo was neither rebuilt nor restarted.

Cleanup (private evidence: `backend/logs/ui4/cleanup.json`) verifies removal of the isolated UI.4 containers, network and volume. Candidate builds and sanitized evidence remain locally. Read-only UI.3 cleanup recheck confirms `${LOCALAPPDATA}\StockFlowUI3-<instance>` still exists and needs owner cleanup. The new `${LOCALAPPDATA}\StockFlowUI4-<instance>` disposable secret directory is also retained. No filesystem deletion, alternative removal mechanism or certificate-approval bypass was attempted. The historical UI.2 CA thumbprint remains absent. Prior policy-blocked cleanup records are preserved unchanged.

Limits: the dataset is small; cursor behavior is tested with a bounded one-row page rather than a fabricated high-volume dataset. Wide ledgers and charts deliberately scroll in named regions. No full screen-reader/WCAG certification, exhaustive financial-contradiction dataset or 10,000-row browser export was claimed. CSV boundaries are covered by existing targeted security tests and the modeled browser failure. These limits remain for UI.5 or separately authorized work.

All Task 13 blockers remain: **21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance**. **0 VND. Stop after UI.4 acceptance. No UI.5 or Task 14; no commit, tag, push or public deployment.**


## UI.5 - accessibility and final UI acceptance

Completed 2026-12-10 (Asia/Saigon). **Conditional local acceptance. No full accessibility-conformance claim. Task 14: NOT READY / not started. Cost: 0 VND.** The [final acceptance report](FRONTEND_UI_UX_FINAL_ACCEPTANCE_REPORT.md) consolidates UI.0-UI.5, all 23 routes, all 55 current WCAG 2.2 A/AA criteria, visual/performance comparisons, regressions, preservation and limitations. Original phase evidence is retained and reused.

Small fixes add contextual module/auth browser titles, headings in no-scope/no-projection states, a permission-filtered alternative module index, focused/described password errors and clean cancellation of search-only draft changes. Selecting references/editing business fields retains the existing dirty guards. Gray/kraft CSS and dependencies are unchanged. No backend API/schema/business rule, decimal decoder, permission identifier, posting/recovery implementation or CSV encoder changed.

Existing source changes: `frontend/src/app/Workspace.tsx`; `features/auth/AuthScreens.tsx`; `features/catalog/CatalogForm.tsx`; `features/inventory/WarehousePage.tsx`; `features/operations/OperationEditor.tsx` and `OperationsPage.tsx`; `features/purchasing/DocumentEditor.tsx` and `PurchasingPage.tsx`; `features/reporting/ReportsPage.tsx`; `features/sales/IssueEditor.tsx` and `SalesPage.tsx`; `features/stocktaking/StocktakingPage.tsx`; `shared/ui/controls.tsx` (all feature/shared paths under `frontend/src`). Existing `frontend/e2e/administration.spec.ts` and `session.spec.ts` now use scoped disclosure selectors. New `frontend/e2e/accessibility.spec.ts` has three browser cases. Both UI documents are updated; the final acceptance report is new. Exact changed-file hashes (private evidence: `backend/logs/ui5/source-reconciliation.json`).

Verification passes **65 unit tests in 16 files**, TypeScript, lint and production build. Complete browser invocation: **20 passed, 10 original-environment-gated skips, zero failures**; skips are not passes. Checks (private evidence: `backend/logs/ui5/checks.json`), final lint (private evidence: `backend/logs/ui5/final-lint.json`), browser results (private evidence: `backend/logs/ui5/regression-browser.json`).

All **23 routes at 1440/1024/390/320 px** pass: **92 final samples**, zero document overflow/page errors, one main/h1 and named visible controls. Four password-validation pairs bring the total to **96 comparable before/after pairs**. Route matrix (private evidence: `backend/logs/ui5/route-matrix.json`), screenshots (private evidence: `backend/logs/ui5/SCREENSHOT_INDEX.md`).

Real isolated backend checks pass **138 six-role route gates**, **13 workflows**, **12 report/security checks** and **seven volume checks**. They cover exact decimals/IDs, all eight reports/CSV, warehouse isolation, financial denial, mounted-report/token revocation, admin restrictions, blind explicit-zero counting, maker-checker restrictions and exact committed-response-loss posting recovery. The volume dataset contains **10,050** synthetic products/balances, IDs beginning `9007199254740993` and `15.000001` quantities. It is constrained read-fixture data, not economic posting evidence. Tables/selectors stay bounded; actual CSV overflow returns 413 with no partial file, while a narrowed export preserves exact bytes. Roles (private evidence: `backend/logs/ui5/six-roles-browser.json`), workflows (private evidence: `backend/logs/ui5/workflows.json`), security (private evidence: `backend/logs/ui5/security-browser.json`), volume (private evidence: `backend/logs/ui5/volume-browser.json`).

Keyboard, skip link, mobile/dialog focus, described validation, reduced motion, CSS 200% text resizing and six spacing overrides pass representative checks. Contrast scans cover **2,066 main-region text samples** per phase without reported failures. The 55-criterion matrix records **21 verified in stated scope, 17 partial, two unverified and 15 not applicable**; this is not universal compliance. Live screen-reader speech remains **UNVERIFIED** because the native helper failed after retry/reset. Browser trees/alert roles are not speech evidence. Security timing, multilingual content, native zoom, physical touch, OS high contrast and exhaustive conditional-state coverage remain incomplete. CSP was preserved: a blocked inline spacing fixture was replaced with a same-origin test stylesheet. Accessibility matrix (private evidence: `backend/logs/ui5/accessibility-matrix.json`), keyboard (private evidence: `backend/logs/ui5/after-keyboard.json`), spacing (private evidence: `backend/logs/ui5/spacing-and-index.json`).

Against UI.4, JavaScript changed **555,730 -> 557,369 bytes**, CSS stayed **25,234 bytes**, and estimated gzip changed **189,134 -> 189,412 bytes**. Small local route-ready medians are slightly higher; they include a 500 ms quiet interval and do not establish a p95/Web Vitals/slow-device budget. Controlled retained JS heap measured **3.37 -> 3.39 MiB**. Remote/concurrent/long-duration and peak backend resource acceptance remain open. Detailed observations are in the final report.

Preservation (private evidence: `backend/logs/ui5/preservation.json`) passes **47 owner fingerprints, 47 demo fingerprints, 19 image references**, protected secrets, prior evidence and original container start times. The **1,902-entry** baseline reconciles only authorized changes. The original 111-entry manifest is unchanged: **85** live entries match release hashes, **13** are accepted UI.0-UI.4 source differences and **13** are UI.5 source changes. Release binaries/archives remain identical; production demo was neither rebuilt nor restarted.

Cleanup (private evidence: `backend/logs/ui5/cleanup.json`) confirms isolated containers/network/volume removed. UI.3 `StockFlowUI3-<instance>` and UI.4 `StockFlowUI4-<instance>` folders still exist under LocalAppData at read-only recheck; `StockFlowUI5-<instance>` is also retained for owner cleanup. Local candidates/evidence remain. No deletion/alternate removal mechanism targeted these folders; no trusted CA was installed or certificate/security confirmation automated. Prior approval restrictions were not bypassed.

All Task 13 blockers remain: **21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance**. **0 VND. Stop after UI.5 final acceptance. No Task 14, commit, tag, push or public deployment.**
