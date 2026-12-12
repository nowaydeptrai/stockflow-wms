# Frontend UI/UX final acceptance report

## UI.5.R closure — 2026-12-10

**CONDITIONAL local engineering acceptance; accessibility acceptance incomplete. Task 14 NOT READY. Public release BLOCKED.** See [UI.5.R final report](UI5R_FINAL_REPORT.md) for the resumed decision, ten reused passing isolated cases, supplementary accessibility check, unresolved stocktaking timing exception, manual screen-reader guide and final preservation/cleanup records. The UI.5 text below is historical: its ten-case evidence gap and old disposable-directory inventory are superseded by UI.5.R. Its broader accessibility limits and all Task 13 blockers remain in force. Cost remains 0 VND; no commit, tag, push, deployment or Task 14 start.

Date: 2026-12-10 (Asia/Saigon). Budget: **0 VND**.

## Verdict and Task 14 readiness

**UI.5 engineering verification is complete with conditional local UI acceptance. Full WCAG 2.2 AA conformance is NOT established. Task 14 is NOT READY and has not started. Public release remains BLOCKED.**

All requested route sizes, targeted accessibility checks, representative real transactions, six-role gates, high-volume reads/CSV and preservation checks pass within the documented scope. Live screen-reader speech remains unverified because the Windows computer-use native pipe failed after three attempts including a session reset. Ten legacy browser cases remain gated to their original dedicated test environment; they were not reported as passing. New real-backend journeys supplement, rather than impersonate, those cases. Security timing, multilingual content, physical touch, actual browser zoom and broader assistive-technology coverage remain limitations. No local acceptance result waives a Task 13 gate or authorizes Task 14.

## Consolidated UI.0-UI.5 result

| Phase | Result and reused evidence |
|---|---|
| UI.0 | Accepted 23-route baseline, preservation anchors and industrial gray/kraft direction. [Audit](FRONTEND_UI_UX_AUDIT.md) and original private evidence retained. |
| UI.1 | Shared shell, mobile focus/close, exact values and contained tables locally accepted. Four targeted tests and representative browser evidence retained. [Report](FRONTEND_UI_UX_IMPLEMENTATION_REPORT.md). |
| UI.2 | Catalog/inventory references, compact filters and exact formatting locally accepted: 13 targeted tests and 56 comparable pairs. Evidence (private evidence: `backend/logs/ui2/acceptance-browser.json`). |
| UI.3 | Document/editor/recovery presentation locally accepted: 37 targeted tests, 84 pairs and 13 real workflow checks. Evidence (private evidence: `backend/logs/ui3/acceptance-browser.json`). |
| UI.4 | Overview/report/admin presentation locally accepted: 25 targeted tests, two backend CSV tests, 56 pairs and real denial/revocation checks. Evidence (private evidence: `backend/logs/ui4/acceptance.json`). |
| UI.5 | 65 complete frontend unit tests; 20 runnable browser regressions; 10 explicitly gated skips; 92 final route samples, four additional password-validation pairs, 138 role/route gates, 13 real workflow checks, 12 report/security checks and seven real volume checks. Conditional acceptance with the limitations below. |

Completed audits were not repeated. UI.5 consolidated the current routes and accessibility gaps, reused unchanged value/permission/recovery contracts and earlier detailed visual evidence, and made small presentation fixes. No design replacement, dependency, gradient, fake KPI or paid service was introduced.

## Fixes and changed files

- Searches inside catalog, purchasing, issue and operation editors no longer mark a draft dirty. Selecting a reference or editing business fields still invokes the existing discard guard.
- Password-change errors now receive focus and describe the affected credential fields; mismatch validation and password commands are unchanged. All four viewport pairs demonstrate the change without a business request.
- Permitted no-warehouse/no-projection states retain page headings. This fixed a real six-role finding for an account that could read locations but could not enumerate warehouses; no new scope fallback was added.
- Module/auth browser titles describe their purpose, including empty and denied states.
- A permission-filtered workspace module index offers a second way to reach modules alongside the sidebar.
- Existing administration/session browser tests now target the intended disclosures instead of assuming a single summary element. Three new accessibility browser cases cover the fixes and retained business-edit guards.

Modified source/test files:

- `frontend/e2e/administration.spec.ts`
- `frontend/e2e/session.spec.ts`
- `frontend/src/app/Workspace.tsx`
- `frontend/src/features/auth/AuthScreens.tsx`
- `frontend/src/features/catalog/CatalogForm.tsx`
- `frontend/src/features/inventory/WarehousePage.tsx`
- `frontend/src/features/operations/OperationEditor.tsx`
- `frontend/src/features/operations/OperationsPage.tsx`
- `frontend/src/features/purchasing/DocumentEditor.tsx`
- `frontend/src/features/purchasing/PurchasingPage.tsx`
- `frontend/src/features/reporting/ReportsPage.tsx`
- `frontend/src/features/sales/IssueEditor.tsx`
- `frontend/src/features/sales/SalesPage.tsx`
- `frontend/src/features/stocktaking/StocktakingPage.tsx`
- `frontend/src/shared/ui/controls.tsx`
- New `frontend/e2e/accessibility.spec.ts`.

The implementation report and improvement plan are updated; this final report is new. No backend source/API, database schema, business rule, decimal decoder, permission identifier, CSV encoder, posting identity/recovery implementation or dependency manifest changed. See source reconciliation (private evidence: `backend/logs/ui5/source-reconciliation.json`).

## Complete route verification matrix

V means the stated check passed, not universal accessibility conformance. U means unverified. Each width links to a sanitized final capture. Names/structure covers one main/h1 and no unnamed visible form controls; text contrast covers main-region samples at 1440 and 320; role gates cover all six roles. Screen-reader speech is U for every route. Reports here use inventory quantities; the other seven projection visuals reuse unchanged UI.4 evidence and all eight were rechecked against the real API/CSV endpoints.

| Route | 1440 | 1024 | 390 | 320 | Names/structure | Text contrast | Six roles | Speech |
|---|---|---|---|---|---|---|---|---|
| dashboard | V (private evidence: `backend/logs/ui5/after-1440-dashboard.png`) | V (private evidence: `backend/logs/ui5/after-1024-dashboard.png`) | V (private evidence: `backend/logs/ui5/after-390-dashboard.png`) | V (private evidence: `backend/logs/ui5/after-320-dashboard.png`) | V | V | V | U |
| products | V (private evidence: `backend/logs/ui5/after-1440-products.png`) | V (private evidence: `backend/logs/ui5/after-1024-products.png`) | V (private evidence: `backend/logs/ui5/after-390-products.png`) | V (private evidence: `backend/logs/ui5/after-320-products.png`) | V | V | V | U |
| categories | V (private evidence: `backend/logs/ui5/after-1440-categories.png`) | V (private evidence: `backend/logs/ui5/after-1024-categories.png`) | V (private evidence: `backend/logs/ui5/after-390-categories.png`) | V (private evidence: `backend/logs/ui5/after-320-categories.png`) | V | V | V | U |
| units | V (private evidence: `backend/logs/ui5/after-1440-units.png`) | V (private evidence: `backend/logs/ui5/after-1024-units.png`) | V (private evidence: `backend/logs/ui5/after-390-units.png`) | V (private evidence: `backend/logs/ui5/after-320-units.png`) | V | V | V | U |
| barcodes | V (private evidence: `backend/logs/ui5/after-1440-barcodes.png`) | V (private evidence: `backend/logs/ui5/after-1024-barcodes.png`) | V (private evidence: `backend/logs/ui5/after-390-barcodes.png`) | V (private evidence: `backend/logs/ui5/after-320-barcodes.png`) | V | V | V | U |
| suppliers | V (private evidence: `backend/logs/ui5/after-1440-suppliers.png`) | V (private evidence: `backend/logs/ui5/after-1024-suppliers.png`) | V (private evidence: `backend/logs/ui5/after-390-suppliers.png`) | V (private evidence: `backend/logs/ui5/after-320-suppliers.png`) | V | V | V | U |
| customers | V (private evidence: `backend/logs/ui5/after-1440-customers.png`) | V (private evidence: `backend/logs/ui5/after-1024-customers.png`) | V (private evidence: `backend/logs/ui5/after-390-customers.png`) | V (private evidence: `backend/logs/ui5/after-320-customers.png`) | V | V | V | U |
| warehouses | V (private evidence: `backend/logs/ui5/after-1440-warehouses.png`) | V (private evidence: `backend/logs/ui5/after-1024-warehouses.png`) | V (private evidence: `backend/logs/ui5/after-390-warehouses.png`) | V (private evidence: `backend/logs/ui5/after-320-warehouses.png`) | V | V | V | U |
| locations | V (private evidence: `backend/logs/ui5/after-1440-locations.png`) | V (private evidence: `backend/logs/ui5/after-1024-locations.png`) | V (private evidence: `backend/logs/ui5/after-390-locations.png`) | V (private evidence: `backend/logs/ui5/after-320-locations.png`) | V | V | V | U |
| inventory-balances | V (private evidence: `backend/logs/ui5/after-1440-inventory-balances.png`) | V (private evidence: `backend/logs/ui5/after-1024-inventory-balances.png`) | V (private evidence: `backend/logs/ui5/after-390-inventory-balances.png`) | V (private evidence: `backend/logs/ui5/after-320-inventory-balances.png`) | V | V | V | U |
| inventory-movements | V (private evidence: `backend/logs/ui5/after-1440-inventory-movements.png`) | V (private evidence: `backend/logs/ui5/after-1024-inventory-movements.png`) | V (private evidence: `backend/logs/ui5/after-390-inventory-movements.png`) | V (private evidence: `backend/logs/ui5/after-320-inventory-movements.png`) | V | V | V | U |
| batches | V (private evidence: `backend/logs/ui5/after-1440-batches.png`) | V (private evidence: `backend/logs/ui5/after-1024-batches.png`) | V (private evidence: `backend/logs/ui5/after-390-batches.png`) | V (private evidence: `backend/logs/ui5/after-320-batches.png`) | V | V | V | U |
| purchase-orders | V (private evidence: `backend/logs/ui5/after-1440-purchase-orders.png`) | V (private evidence: `backend/logs/ui5/after-1024-purchase-orders.png`) | V (private evidence: `backend/logs/ui5/after-390-purchase-orders.png`) | V (private evidence: `backend/logs/ui5/after-320-purchase-orders.png`) | V | V | V | U |
| goods-receipts | V (private evidence: `backend/logs/ui5/after-1440-goods-receipts.png`) | V (private evidence: `backend/logs/ui5/after-1024-goods-receipts.png`) | V (private evidence: `backend/logs/ui5/after-390-goods-receipts.png`) | V (private evidence: `backend/logs/ui5/after-320-goods-receipts.png`) | V | V | V | U |
| sales-orders | V (private evidence: `backend/logs/ui5/after-1440-sales-orders.png`) | V (private evidence: `backend/logs/ui5/after-1024-sales-orders.png`) | V (private evidence: `backend/logs/ui5/after-390-sales-orders.png`) | V (private evidence: `backend/logs/ui5/after-320-sales-orders.png`) | V | V | V | U |
| goods-issues | V (private evidence: `backend/logs/ui5/after-1440-goods-issues.png`) | V (private evidence: `backend/logs/ui5/after-1024-goods-issues.png`) | V (private evidence: `backend/logs/ui5/after-390-goods-issues.png`) | V (private evidence: `backend/logs/ui5/after-320-goods-issues.png`) | V | V | V | U |
| stock-transfers | V (private evidence: `backend/logs/ui5/after-1440-stock-transfers.png`) | V (private evidence: `backend/logs/ui5/after-1024-stock-transfers.png`) | V (private evidence: `backend/logs/ui5/after-390-stock-transfers.png`) | V (private evidence: `backend/logs/ui5/after-320-stock-transfers.png`) | V | V | V | U |
| stock-adjustments | V (private evidence: `backend/logs/ui5/after-1440-stock-adjustments.png`) | V (private evidence: `backend/logs/ui5/after-1024-stock-adjustments.png`) | V (private evidence: `backend/logs/ui5/after-390-stock-adjustments.png`) | V (private evidence: `backend/logs/ui5/after-320-stock-adjustments.png`) | V | V | V | U |
| stocktaking | V (private evidence: `backend/logs/ui5/after-1440-stocktaking.png`) | V (private evidence: `backend/logs/ui5/after-1024-stocktaking.png`) | V (private evidence: `backend/logs/ui5/after-390-stocktaking.png`) | V (private evidence: `backend/logs/ui5/after-320-stocktaking.png`) | V | V | V | U |
| reports | V (private evidence: `backend/logs/ui5/after-1440-reports-inventory-quantities.png`) | V (private evidence: `backend/logs/ui5/after-1024-reports-inventory-quantities.png`) | V (private evidence: `backend/logs/ui5/after-390-reports-inventory-quantities.png`) | V (private evidence: `backend/logs/ui5/after-320-reports-inventory-quantities.png`) | V | V | V | U |
| audit | V (private evidence: `backend/logs/ui5/after-1440-audit.png`) | V (private evidence: `backend/logs/ui5/after-1024-audit.png`) | V (private evidence: `backend/logs/ui5/after-390-audit.png`) | V (private evidence: `backend/logs/ui5/after-320-audit.png`) | V | V | V | U |
| users | V (private evidence: `backend/logs/ui5/after-1440-users.png`) | V (private evidence: `backend/logs/ui5/after-1024-users.png`) | V (private evidence: `backend/logs/ui5/after-390-users.png`) | V (private evidence: `backend/logs/ui5/after-320-users.png`) | V | V | V | U |
| roles | V (private evidence: `backend/logs/ui5/after-1440-roles.png`) | V (private evidence: `backend/logs/ui5/after-1024-roles.png`) | V (private evidence: `backend/logs/ui5/after-390-roles.png`) | V (private evidence: `backend/logs/ui5/after-320-roles.png`) | V | V | V | U |

All **92/92** final samples fit the document width and have exactly one main and h1, with no unnamed visible form controls or page errors. Wide ledgers/charts deliberately retain named keyboard-scrollable regions. There are **96 comparable before/after pairs**, including four password-validation pairs. Complete screenshot index (private evidence: `backend/logs/ui5/SCREENSHOT_INDEX.md`), route measurements (private evidence: `backend/logs/ui5/after-browser.json`), accessibility scan (private evidence: `backend/logs/ui5/a11y-after-browser.json`), 23 accessibility-tree snapshots (private evidence: `backend/logs/ui5/ax`).

## Accessibility verification against WCAG 2.2 A/AA

The matrix covers all 55 current A/AA criteria listed by the [W3C WCAG 2.2 Recommendation](https://www.w3.org/TR/WCAG22/). Statuses are limited to their evidence column. A criterion marked verified in the stated scope is not a claim that every possible state, browser or assistive technology conforms. N/A is an observed absence in this application, not a permanent exemption. The [target-size](https://www.w3.org/WAI/WCAG22/Understanding/target-size-minimum.html) and [focus-not-obscured](https://www.w3.org/WAI/WCAG22/Understanding/focus-not-obscured-minimum.html) checks account for their defined exceptions and minimum scope.

Status totals: Not applicable in inspected scope: **15**, Partially verified: **17**, Unverified: **2**, Verified in stated scope: **21**.

| Criterion | Level | Status | Evidence and limitation |
|---|---|---|---|
| 1.1.1 | A | Verified in stated scope | Decorative images/icons have empty alt or hidden semantics; functional controls have names; charts retain exact tables (UI.4 evidence reused). |
| 1.2.1 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 1.2.2 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 1.2.3 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 1.2.4 | AA | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 1.2.5 | AA | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 1.3.1 | A | Partially verified | Main/h1, form labels, tables and 23 browser accessibility trees inspected; full live assistive-technology interpretation unverified. |
| 1.3.2 | A | Verified in stated scope | DOM and keyboard sequences inspected in representative navigation, table and dialog states. |
| 1.3.3 | A | Verified in stated scope | Labels and explicit lifecycle/direction/quantity text carry instructions; meaning is not conveyed solely through color or position. |
| 1.3.4 | AA | Verified in stated scope | Desktop landscape and mobile portrait CSS viewports fit; no orientation-lock mechanism. |
| 1.3.5 | AA | Partially verified | Credential autocomplete purposes inspected; exhaustive personal-input purpose review not performed. |
| 1.4.1 | A | Verified in stated scope | Lifecycle/evidence labels and exact chart alternatives retained; series use line styles/patterns. |
| 1.4.2 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 1.4.3 | AA | Verified in stated scope | 2,066 visible main-region text samples at 1440/320; computed contrast scan has zero failures. Closed, disabled and untested transient states excluded. |
| 1.4.4 | AA | Partially verified | CSS text resizing to 200% at 320 verified; actual browser zoom and live low-vision use not verified. |
| 1.4.5 | AA | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 1.4.10 | AA | Verified in stated scope | All 23 routes at 320/390/1024/1440 fit document width; essential tables/charts scroll in named regions. |
| 1.4.11 | AA | Partially verified | Focus/control palette and representative outlines inspected; exhaustive non-text, OS high-contrast and every state coverage incomplete. |
| 1.4.12 | AA | Verified in stated scope | Six same-origin test-stylesheet overrides at 390/320 pass spacing/reflow; production CSP unchanged. |
| 1.4.13 | AA | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 2.1.1 | A | Partially verified | Navigation, dialogs, validation, selector paging, table scrolling and CSV sampled; not every command in every state. |
| 2.1.2 | A | Verified in stated scope | Mobile navigation wraps/Escape returns focus; native dialogs cancel and business-edit guards allow discard. Browser chrome boundary remains available. |
| 2.1.4 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 2.2.1 | A | Unverified | Security/session timing exceptions, extension opportunities and interrupted-draft implications require independent assessment. Policies unchanged. |
| 2.2.2 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 2.3.1 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 2.4.1 | A | Verified in stated scope | Skip link reaches main; single main landmark and h1 on all 92 final route samples. |
| 2.4.2 | A | Verified in stated scope | Purposeful dynamic titles now follow PageHeader and auth screens; empty/denied states retain context. |
| 2.4.3 | A | Partially verified | Dialog initial focus/restoration, route main focus and validation focus sampled; exhaustive assistive-technology order not verified. |
| 2.4.4 | A | Verified in stated scope | Navigation and record actions use meaningful labels/context and exact business references. |
| 2.4.5 | AA | Verified in stated scope | Permission-filtered workspace module index provides a second navigation path alongside the sidebar; tested without unauthorized entries. |
| 2.4.6 | AA | Verified in stated scope | Named controls and headings pass all 92 route samples; no-scope/projection headings tested separately. |
| 2.4.7 | AA | Verified in stated scope | Keyboard controls show outlines in sampled sequences; existing gray/kraft focus foundations retained. |
| 2.4.11 | AA | Partially verified | Focused dialog controls have unobscured centers in sampled 320 px sequence; exhaustive zoom/overlay combinations not verified. |
| 2.5.1 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 2.5.2 | A | Partially verified | Commands use click/native controls and confirmation/cancel flows; exhaustive hardware pointer cancellation not verified. |
| 2.5.3 | A | Verified in stated scope | Visible labels and accessible names checked on route controls and representative dialogs. |
| 2.5.4 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 2.5.7 | AA | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 2.5.8 | AA | Partially verified | Control/label target dimensions inspected; inline/spacing exceptions and physical touch use not exhaustively assessed. |
| 3.1.1 | A | Verified in stated scope | Document language is en; application instructions are English. |
| 3.1.2 | AA | Unverified | User-entered multilingual content and language-of-parts treatment not comprehensively verified; proper names are not assumed failures. |
| 3.2.1 | A | Verified in stated scope | Focus does not submit commands; navigation warming loads public code only. |
| 3.2.2 | A | Partially verified | Explicit filter/scope controls and command buttons sampled; every conditional form context not exhaustively inspected. |
| 3.2.3 | AA | Verified in stated scope | Consistent grouped sidebar and scope shell retained; six-role navigation matrix passes. |
| 3.2.4 | AA | Verified in stated scope | Shared controls/actions, references, lifecycle labels and error contracts reused across phases. |
| 3.2.6 | A | Not applicable in inspected scope | No matching authored media, motion, drag, hover-only help or character-shortcut mechanism in the inspected application; re-evaluate if added. |
| 3.3.1 | A | Partially verified | SKU and password mismatch errors identified and linked; exhaustive server-error announcement behavior not verified. |
| 3.3.2 | A | Verified in stated scope | Visible labels, required native fields and constraints inspected in representative forms; all route control names pass. |
| 3.3.3 | AA | Partially verified | Actionable SKU/password/report/export guidance tested; exhaustive error suggestions not assessed. |
| 3.3.4 | AA | Partially verified | Confirmations, independent approval, stale-version denial and exact recovery tested; not all destructive/financial scenarios. |
| 3.3.7 | A | Partially verified | Document references and saved terms reused; full multi-step redundant-entry assessment not completed. |
| 3.3.8 | AA | Partially verified | Native credential controls permit paste/autocomplete; actual password-manager and assistive authentication use not verified. |
| 4.1.2 | A | Partially verified | 23 browser accessibility-tree snapshots plus modal semantics inspected; native screen-reader speech unavailable. |
| 4.1.3 | AA | Partially verified | Alert/status semantics, described errors and focused validation verified; actual spoken announcements unverified. |

Keyboard evidence (private evidence: `backend/logs/ui5/after-keyboard.json`) verifies skip link, mobile wrap/Escape/focus return, native dialog containment/cancellation/focus restoration, described/focused SKU validation, reduced-motion output, CSS text resizing and no invalid-form write. Native browser chrome can receive focus at the modal's outer boundary; underlying page controls do not become an alternate modal command path. Dialog focus-center samples remain unobscured. Password evidence (private evidence: `backend/logs/ui5/after-password-validation.json`) verifies described/focused errors and zero commands at all four widths. Spacing/index checks (private evidence: `backend/logs/ui5/spacing-and-index.json`) cover six representative spacing overrides and alternative navigation. Initial inline-style injection was correctly rejected by production CSP; a same-origin test stylesheet was used instead, without changing CSP or bypassing a confirmation.

There are **2,066 main-region text samples** in each 46-case contrast pass, with zero reported failures, unnamed controls, duplicate IDs or missing description targets. This scanner does not certify hidden states, complex alpha/overlay combinations or all non-text contrast. Browser trees and alert roles do not prove actual spoken output. The native assistive-technology record (private evidence: `backend/logs/ui5/assistive-technology.json`) explicitly records unavailable speech verification; no screen-reader conformance claim is made.

## Before/after visual comparison

| Same-phase comparison | Before | Accepted after | Evidence |
|---|---:|---:|---|
| UI.1 desktop movement row | 537 px | about 56 px | [UI.1](FRONTEND_UI_UX_IMPLEMENTATION_REPORT.md) |
| UI.2 390 px movement page | 2,372 px | 1,578 px | UI.2 measurements (private evidence: `backend/logs/ui2/acceptance-browser.json`) |
| UI.3 390 px purchase-order detail | 2,596 px | 1,682 px | UI.3 measurements (private evidence: `backend/logs/ui3/acceptance-browser.json`) |
| UI.4 390 px role detail | 11,072 px | 2,775 px | UI.4 measurements (private evidence: `backend/logs/ui4/acceptance-browser.json`) |
| UI.5 password-error focus/descriptions | neither present | both present at all four widths | before (private evidence: `backend/logs/ui5/before-password-validation.json`), after (private evidence: `backend/logs/ui5/after-password-validation.json`) |
| UI.5 generic browser title | StockFlow WMS | contextual module/auth title | final route measurements (private evidence: `backend/logs/ui5/after-browser.json`) |

Earlier phase comparisons retain their original synthetic states; they are not combined into a misleading single percentage. Current default route layouts remain visually consistent with UI.4. Final captures use the same baseline business state, operator, scope and viewport; only freshness timestamps naturally differ. Isolated reset record (private evidence: `backend/logs/ui5/capture-reset.json`). No active demo was reset.

## Production bundle, loading and resource measurements

Comparison is against the last accepted UI.4 static build on the same isolated runtime/data. There was no historical UI.0 timing baseline to reconstruct. No network/CPU throttling or field telemetry was used. Each route/width has three cold-cache samples. Route-ready time includes the explicit networkidle quiet interval of about 500 ms; it is not an LCP, INP, p95 service-level or slow-device measurement. These small samples do not prove absence of a performance regression.

| Artifact measure | UI.4 | UI.5 |
|---|---:|---:|
| Total emitted JavaScript | 555,730 bytes | 557,369 bytes |
| Total emitted CSS | 25,234 bytes | 25,234 bytes |
| Per-asset gzip estimate, JS + CSS | 189,134 bytes | 189,412 bytes |

| Route / width | UI.4 median route-ready | UI.5 median route-ready | Observed difference |
|---|---:|---:|---:|
| dashboard / 1440 | 688 ms | 712 ms | +24 ms |
| products / 1440 | 664 ms | 694 ms | +30 ms |
| reports?report=inventory-quantities / 1440 | 700 ms | 775 ms | +75 ms |
| dashboard / 390 | 669 ms | 746 ms | +77 ms |
| products / 390 | 644 ms | 705 ms | +61 ms |
| reports?report=inventory-quantities / 390 | 688 ms | 718 ms | +30 ms |

JavaScript grew **1,639 bytes**; CSS is unchanged. Gzip estimate grew **278 bytes**. Observed route-ready medians are higher in this small final sample; no pre-existing hard performance budget was available, and no optimization claim is made. Raw records: UI.4 (private evidence: `backend/logs/ui5/performance-before.json`), UI.5 (private evidence: `backend/logs/ui5/performance-after.json`). The controlled pair ran sequentially after other browser suites completed; initial noisier measurements remain in `backend/logs/ui5/initial-performance`.

Raw unforced heap varied with browser history caching/garbage collection and is not interpreted as an application leak. A separate cache-disabled/BFCache-disabled, explicit-GC sample measured median retained JS heap **3.37 MiB -> 3.39 MiB**, over 18 samples per build. This is retained JS heap, not peak browser/host/backend memory. Before (private evidence: `backend/logs/ui5/retained-resource-before.json`), after (private evidence: `backend/logs/ui5/retained-resource-after.json`). The 100-row volume report rendered **2,905 DOM nodes**; the 10,050 dataset rows were not loaded into the DOM. Long-duration, concurrent-user, physical-device, remote-host, peak backend resource and field Web Vitals acceptance remain unverified.

## Regression, real workflows and high volume

- Complete frontend unit invocation: **65 tests in 16 files pass**; TypeScript, lint and production build pass. Final lint also includes the last test-selector fix. Checks (private evidence: `backend/logs/ui5/checks.json`), unit log (private evidence: `backend/logs/ui5/unit.log`), final lint (private evidence: `backend/logs/ui5/final-lint.json`).
- Complete browser suite invocation: **20 pass, 10 environment-gated skipped, zero failures**. The gated cases require their original dedicated ports/fixtures; their source gates were preserved. Real loopback production-image journeys below are separate evidence. Full result (private evidence: `backend/logs/ui5/regression-browser.json`), log (private evidence: `backend/logs/ui5/regression-browser.log`).
- Six original roles: **ACCOUNTANT, ADMIN, STOREKEEPER, VIEWER, WAREHOUSE_MANAGER, WAREHOUSE_STAFF**. All **138 route/role** admission/denial and navigation gates pass; valuation, audit and user-management API gates match actual grants. Standard STAFF grants were restored from a read-only source snapshot before this matrix. Subsequent permission-edit fixtures were separate. Matrix (private evidence: `backend/logs/ui5/six-roles-browser.json`).
- **13 real workflow checks pass**: purchase receipts 6 + 4; sales issues 2 + 2; legitimate same-warehouse transfer; decrease adjustment; stale version conflict; maker denied and independent checker accepted; staff blind explicit-zero observation with expected-data denial; independent count review; committed receipt response loss, reload and recovery using the original path/UUID/version with exactly one movement. Results (private evidence: `backend/logs/ui5/workflows.json`). These writes occurred only on the clone.
- **12 real report/security checks pass**: all eight projections and CSV endpoints; stock/order/exact valuation consistency; financial denial/omission; blind projection; unassigned warehouse read/export denial; admin/audit restrictions; restricted browser routes; revocation on an existing token and mounted report; warehouse revocation. Results (private evidence: `backend/logs/ui5/security-browser.json`). Self-administration returned 403 with another admin present; earlier UI.4 last-admin 409 evidence remains valid. No rule was relaxed to align harness expectations.
- **Seven real volume checks pass** using **10,050 synthetic products and balances** with IDs starting at `9007199254740993` and quantity `15.000001`. Catalog/selector pages stay at 20; reports stay at 100. Selection survives search/no-match and paging without rounding. Real next/previous cursors restore the page. All four volume viewports fit. The actual 10,050-row export returns HTTP 413 with no partial file; narrowing to the exact product downloads unchanged bytes containing the exact ID and quantity. Read-fixture provenance (private evidence: `backend/logs/ui5/volume-fixture.json`), results (private evidence: `backend/logs/ui5/volume-browser.json`), exact CSV (private evidence: `backend/logs/ui5/volume-exact-export.csv`).

The high-volume rows were explicit constrained SQL read fixtures in the isolated database, with no schema/trigger/constraint changes and no fabricated movement/reservation/valuation posting. They are not economic workflow evidence. Earlier real transactions were separate. Existing unchanged backend CSV formula/Unicode/decimal/byte-budget tests from UI.4 are reused, rather than claiming a repeated backend suite. Modeled UI.5 read fixtures separately cover loading/empty/403/503/CSV-413 feedback and do not claim real timeouts. Interaction evidence (private evidence: `backend/logs/ui5/interactions-browser.json`).

Harness corrections retained the original assertions: disclosure selectors were scoped; native modal browser-chrome focus was distinguished from underlying controls; protected-admin status expectations reflected the actual fixture; selector paging was scoped to its reference picker. Rapid full-document role traversal caused session expiry in intermediate runs; the final matrix uses normal authenticated SPA navigation and direct client-route guards, with API denial checks separately verified. No rate limit, auth setting or safety barrier was disabled.

## Preservation and cleanup

Preservation checks (private evidence: `backend/logs/ui5/preservation.json`) pass **47 owner fingerprints, 47 demo business fingerprints, 19 accepted image references**, protected secrets, prior evidence and original running demo/development container start times. The pre-edit baseline contains **1,902 entries**. Only authorized source/tests/documents differ. The original 111-entry release manifest is unchanged: **85** live entries match release hashes, **13** are accepted UI.0-UI.4 source differences and **13** are authorized UI.5 source changes. Release binaries/archives, including the accepted review ZIP, remain hash-identical. The active production demo was neither rebuilt nor restarted. Source reconciliation (private evidence: `backend/logs/ui5/source-reconciliation.json`).

Verification used `stockflow-prod-ui5-9c8b0daa08`, accepted images, read-only candidate assets and fresh isolated database/signing/TLS secrets. The demo database was read only to clone synthetic data and compare fingerprints. Authentication/audit and business effects were confined to the clone. TLS relaxation was limited to disposable self-signed-loopback Playwright contexts; no trusted CA was installed and no certificate/security confirmation was automated.

Cleanup (private evidence: `backend/logs/ui5/cleanup.json`) confirms removal of UI.5 containers, network and volume. Disposable secret folders remain for owner cleanup:

- UI.3: `${LOCALAPPDATA}\StockFlowUI3-<instance>` (still present at read-only recheck).
- UI.4: `${LOCALAPPDATA}\StockFlowUI4-<instance>` (still present at read-only recheck).
- UI.5: `${LOCALAPPDATA}\StockFlowUI5-<instance>`.

Candidate builds and sanitized evidence remain locally. No filesystem deletion or alternate mechanism was used against these folders. The historical UI.2 CA remains absent. Prior approval-blocked cleanup records are unchanged; no restriction was bypassed.

## Remaining limits and unchanged release blockers

Live screen-reader speech, security timing assessment, full multilingual/OS high-contrast/physical-touch/native-browser-zoom coverage, all 10 gated legacy cases in their original environment, broad command/edge-case accessibility, concurrent/remote performance and peak backend resource behavior remain open. These are explicit limits, not inferred passes. The dataset and representative workflows do not certify every transaction, correction, batch, expiry, 200-line editor or cost scenario. Full accessibility compliance is not claimed.

All Task 13 release blockers remain: **21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance**. Cost remains **0 VND**. **Task 14 is NOT READY / not authorized and was not started. No commit, tag, push, public deployment or release was performed. Stop after this UI.5 final acceptance record.**
