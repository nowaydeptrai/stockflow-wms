# StockFlow WMS frontend UI/UX audit

Date: 2026-12-10, Asia/Saigon. **Audit only; no application implementation.**
Task 13 local engineering remains CONDITIONAL PASS and public release remains
BLOCKED. Budget: **0 VND**. No source, API, schema, permission, business-rule,
authentication, image or deployment change was made. Task 14 was not started.

## Verdict

The application has broad functional coverage and a usable security foundation,
but the rendered interface still resembles a technical inspection console in
several daily workflows. The main work is information architecture and component
composition, not decorative reskinning. Keep the solid gray/kraft direction and
the existing operational safeguards; fix dense filters, recursive detail rendering,
mobile overflow and permission-editor readability first.

No P0 data-loss/security UI defect was established by this read-only audit. P1
findings below materially obstruct daily operation or interpretation. P2 items
improve efficiency, clarity and enterprise presentation. These are UI priorities,
not changes to Task 13 vulnerability severity or acceptance gates.

## What was actually inspected

- Real hardened application at `https://localhost:18443`, with normally validating
  headless Microsoft Edge/Playwright. No certificate bypass, trace, video, new
  dependency, build or container restart.
- **All 23 workspace module routes at 1440 x 1000 and 390 x 844.** Six critical
  routes additionally at 1024 x 768 and 320 x 800. Workspace landing, collapsed
  sidebar and expanded mobile navigation were also inspected.
- Existing synthetic operator and restricted viewer sessions only. Seven existing
  document/count detail views; product/user/role details; unsaved forms and line
  editors; all eight report projections; inventory availability/valuation and unit
  conversion tabs; barcode product context; real audit cursor pagination.
- Real existing empty states and viewer denial. Product loading/error states were
  exercised through a **browser-local delayed GET/503 simulation**; the backend
  was not stopped or modified. Those screenshots are not evidence of a real outage.
- Required-field validation, dialog focus/Escape, sidebar collapse and mobile
  Escape/focus return. No business save/post/approve/admin change was performed.
  Audit browser contexts blocked non-authentication mutation requests; no such
  requests were attempted in the main/supplemental passes.
- Screenshots mask account identity, password/username inputs, and identifying
  account-table cells. Gray masks are sanitization, **not application defects**.
  Only synthetic business records are visible. Raw audit metadata stays ignored.

Evidence: ignored `backend/logs/ui-ux-audit/`. Main browser pass captured 60 views;
workflow/mobile supplement 42; line-editor/chart/focus checks seven; secondary
report/tab pass added12. **121 sanitized canonical screenshots** are indexed in
SCREENSHOT_INDEX.md (private evidence: `backend/logs/ui-ux-audit/SCREENSHOT_INDEX.md`), with PNG dimensions
and a separate checksum inventory. Nine initial unselected-scope captures and harness diagnostics are
retained separately; they are not counted as the final 23-route pass.

The initial harness assumed every scope-gated page immediately had an `h1` and
used an overly exact label locator for warehouse selection. It was adapted to
the actual scope control, then all 23 routes were completed. This was a harness
correction, not an application repair. No page JavaScript errors were observed
in the completed main pass.

## What already works and should be retained

- Solid charcoal sidebar, neutral surfaces, kraft accents, Inter/system typography
  and no gradients already broadly match the requested industrial direction.
- Navigation is permission-filtered; a restricted viewer sees a real Access denied
  state on administration deep links. Protected values are not made visible by
  this audit. Current effective access is distinguished from another account's
  assigned roles. Keep those boundaries.
- Native dialog focus enters the first field; Escape closes and returns to the
  trigger. Follow-up Tab tracing found no interactive background control receiving
  focus. A transient BODY/browser-chrome step is not reported as a broken trap.
- Visible labels, focus outlines, skip link, semantic headings, captions/status
  text and named buttons exist. The main visible-control naming heuristic found
  no unnamed controls; this is not comprehensive screen-reader certification.
- Charts have exact-data disclosures and safe count-range handling. Keep exact
  evidence available rather than replacing it with chart-only summaries.
- Authorization-aware lookup, uncertainty/recovery language, no automatic write
  retry, immutable posting identity and native validation are valuable foundations.

## Prioritized findings

| ID | Priority | Observed problem and impact | Direction / affected components |
|---|---|---|---|
| UX01 | P1 | Recursive `FactView` content is placed inside narrow grid/table cells. Sales/issue/transfer line headers and decimal values wrap to individual characters. Movement rows measure **537 px each**, making eight movements a **5,032 px** desktop page. | Explicit domain summaries/line-item columns; conversion/evidence disclosure outside primary rows. `FactView`, inventory and document detail renderers. |
| UX02 | P1 | Reference pickers contain search + select + option pagination + technical helper copy. Several are always expanded in filters, pushing results far below the heading and misaligning adjacent inputs. | Compact primary filters; advanced disclosure; one authorized searchable reference control. `ReferencePicker`, `Lookup`, filter forms. |
| UX03 | P1 | At 390 px, balances, movements and reports make the **whole document 410 px wide**; at 320 px the sampled balances/reports remain 410 px wide. Line-editor controls are also visibly clipped inside the mobile transfer dialog. | Fix intrinsic/minimum widths and containment; scroll only tables; mobile field groups and accessible dialog scrolling. |
| UX04 | P1 | Mobile navigation is inserted above the page. Expanded sidebar is about **1,337 px** high and its toggle moves to **y=1,356** in an 844 px viewport. Touch users lose the close control. | Viewport-bounded navigation with a persistent close affordance; an accessible drawer or a clearly bounded disclosure. `Workspace`/sidebar. |
| UX05 | P1 | The role editor already has search/groups, but long permission codes collide across columns, coarse groups mix domains, and a complete 76-row registry is repeated below the editor. Inspected role detail is **6,571 px** high on desktop. | Wrap-safe permission rows, finer resource groups, selected/change review, sticky save/cancel and a separate registry disclosure/tab. Preserve all delegation/protection rules. |
| UX06 | P1 | Operational tables and details foreground bare product/unit/location/warehouse IDs. Users must mentally resolve several identical `1` values; document lists expose codes/status but little partner/date/value context. | Show authorized code/name plus exact secondary ID and explicit units/currency. Do not fetch unauthorized labels or invent missing values. |
| UX07 | P2 | The dashboard is 1,775 px high before date-enabled charts; report filters and repeated evidence links outweigh primary KPIs. All KPI values have similar emphasis; coverage renders as `1.0000 · VERIFIED`. | Compact scope/freshness header, a small primary KPI band, actionable queues and secondary evidence. Present ratios with their exact basis. |
| UX08 | P2 | Two-letter navigation marks collide: `ST` three times; `IN`, `GO`, `BA` twice each. A 23-link static sidebar pushes management links below the first desktop viewport. | Functional, distinct icons, independent sidebar scrolling and a stronger active label; retain accessible names and collapsed focus hints. |
| UX09 | P2 | Raw microsecond UTC timestamps, six-decimal quantities, 12-decimal factors, uppercase enums and internal sort strings appear together. Some numbers break across lines and remain left-aligned. | Exact string-based quantity/money/ID rendering; right-aligned numeric columns; readable local dates with exact ISO access; human sort/status labels. |
| UX10 | P2 | Paged lists expose Previous/Page 1/Next with little result context; document lists are sparse cards instead of scan-friendly rows. Cursor reports/audit use different navigation language. | One pagination presentation with separate offset/cursor contracts; visible page/result context only when supplied by the API. No invented page totals. |
| UX11 | P2 | Empty states mostly say no records match, even when filters are active; loading is brief text; the simulated error offers Retry but little retained-filter context. Access denied gives no clear return action. | Distinct initial-empty, filtered-empty, loading, read-error and unauthorized components; safe clear/retry/back actions. Never auto-retry uncertain writes. |
| UX12 | P2 | Native required-field bubbles work but are transient and show one field at a time; required fields are not consistently signposted and long dialogs lose their actions below the scroll area. | Persistent inline errors + error summary, described-by/invalid state, required markers and sticky dialog actions. Preserve server validation. |
| UX13 | P2 | Mobile charts shrink a 760-unit SVG to **314 x 118 px**; labels become tiny and identical series overlap in the small dataset. Two charts expose **40 + 50 focusable points** before other content. | Responsive plot/label strategy, concise series summaries and deliberate keyboard navigation; keep exact-data tables and zero/missing semantics. |
| UX14 | P2 | Scroll-region accessibility and table presentation vary by component; some generic wrappers lack an explicit named/focusable scroll contract. Permission labels and raw detail headings create heavy reading order. | Consistent table semantics/captions, named regions and tested keyboard scrolling; semantic field groups, descriptive actions and stable heading hierarchy. |

### High-value screenshot evidence

| Evidence | What it demonstrates |
|---|---|
| Sales detail, first viewport (private evidence: `backend/logs/ui-ux-audit/workflow-detail-sales-orders-firstfold.png`) | Split headers/quantities and compressed nested fulfillment tables, UX01 |
| Movement conversion column (private evidence: `backend/logs/ui-ux-audit/ledger-conversion-overflow.png`) | Expanded conversion detail and oversized rows, UX01 |
| Product filters (private evidence: `backend/logs/ui-ux-audit/02-products-desktop.png`) | Disproportionate reference/filter layout, UX02 |
| Mobile balances (private evidence: `backend/logs/ui-ux-audit/responsive-mobile-inventory-balances.png`) | A select escapes the content width; document-level overflow, UX03 |
| Mobile line editor (private evidence: `backend/logs/ui-ux-audit/line-editor-mobile-stock-transfers.png`) | Long, clipped transfer controls inside the dialog, UX03/UX12 |
| Open mobile menu, first viewport (private evidence: `backend/logs/ui-ux-audit/mobile-menu-firstfold.png`) | Close toggle is below the visible navigation, UX04 |
| Role permission editor (private evidence: `backend/logs/ui-ux-audit/detail-roles.png`) | Permission code collisions and duplicated long registry, UX05 |
| Dashboard with real charts (private evidence: `backend/logs/ui-ux-audit/dashboard-filtered-charts.png`) | KPI/queue/filter hierarchy and long page, UX07/UX13 |
| Mobile charts (private evidence: `backend/logs/ui-ux-audit/mobile-dashboard-charts.png`) | Tiny scaled plot labels, UX13 |
| Required product fields (private evidence: `backend/logs/ui-ux-audit/validation-products.png`) | Working native bubble but no persistent multi-field summary, UX12 |
| Simulated read error (private evidence: `backend/logs/ui-ux-audit/state-error-products.png`) | Read-error recovery presentation; browser-only 503 simulation, UX11 |
| Viewer denial (private evidence: `backend/logs/ui-ux-audit/state-unauthorized-viewer.png`) | Authorization works; recovery/navigation copy can improve, UX11 |

## Route-by-route audit

Every path below starts with `/workspace/`. Screenshots are actual rendered
synthetic data. Empty categories/batches/barcodes/conversions reflect the existing
demo dataset, not failed business functionality. Shared shell findings UX04/UX08
also apply across routes.

| Route | Inspected state / highest priority | Specific improvement | Evidence |
|---|---|---|---|
| `dashboard` | Snapshot, filtered charts, desktop/mobile; P2 UX07/13 | Put current stock/value/queues first; compact date window; readable mobile series and freshness | View (private evidence: `backend/logs/ui-ux-audit/01-dashboard-desktop.png`) |
| `products` | One real product, detail, unsaved form/native validation, empty/error; P1 UX02 | Consolidate SKU/search, hide advanced reference filters; compact product columns and named create action | View (private evidence: `backend/logs/ui-ux-audit/02-products-desktop.png`) |
| `categories` | Actual empty list/tree entry; P2 UX02/11 | Tree/list context, compact parent picker, useful initial vs filtered empty actions | View (private evidence: `backend/logs/ui-ux-audit/03-categories-desktop.png`) |
| `units` | Unit list and empty conversion tab; P2 UX06/09 | Clear active tab; readable from/to unit/factor labels with exact factor drill-down | View (private evidence: `backend/logs/ui-ux-audit/04-units-desktop.png`) |
| `barcodes` | Lookup/owner selection and existing product context; P2 UX02/11 | Single clear product context, barcode scan/lookup emphasis; distinguish unselected owner from no attached barcodes | View (private evidence: `backend/logs/ui-ux-audit/05-barcodes-desktop.png`) |
| `suppliers` | Existing supplier list; P2 UX06/10 | Useful authorized partner summary and consistent contextual row actions; avoid full-width three-column emptiness | View (private evidence: `backend/logs/ui-ux-audit/06-suppliers-desktop.png`) |
| `customers` | Existing customer list; P2 UX06/10 | Same partner table contract and named create action as suppliers | View (private evidence: `backend/logs/ui-ux-audit/07-customers-desktop.png`) |
| `warehouses` | Existing warehouse; P2 UX06/09 | Human sort labels, code/name/status layout and consistent detail affordance | View (private evidence: `backend/logs/ui-ux-audit/08-warehouses-desktop.png`) |
| `locations` | Two real locations under selected warehouse; P2 UX06 | Persistent named warehouse context, readable code/location rows; avoid technical `id,asc` | View (private evidence: `backend/logs/ui-ux-audit/09-locations-desktop.png`) |
| `inventory-balances` | Two balances, availability/valuation tabs; P1 UX02/03/06 | Product/location/unit names, compact filters, aligned exact quantities; contain mobile overflow | View (private evidence: `backend/logs/ui-ux-audit/10-inventory-balances-desktop.png`) |
| `inventory-movements` | Eight movements and conversion evidence; P1 UX01 | Dense chronological ledger; collapse conversion details; keep source/quantity/time visible while scrolling | View (private evidence: `backend/logs/ui-ux-audit/11-inventory-movements-desktop.png`) |
| `batches` | Actual empty batch information; P2 UX02/11 | Product context and expiry/status affordances; useful no-batch explanation without fabricated expiry data | View (private evidence: `backend/logs/ui-ux-audit/12-batches-desktop.png`) |
| `purchase-orders` | Completed order, fulfillment, unsaved line editor; P1 UX01/02/06 | Scan-friendly document rows; partner/date/status summary; full-width line items and fulfillment section | View (private evidence: `backend/logs/ui-ux-audit/13-purchase-orders-desktop.png`) |
| `goods-receipts` | Completed receipt/detail and unsaved form; P1 UX01/02 | Related order/warehouse/location context; readable entered/base quantities and conversion disclosure | View (private evidence: `backend/logs/ui-ux-audit/14-goods-receipts-desktop.png`) |
| `sales-orders` | Confirmed partially-issued order, reservations/fulfillment; P1 UX01 | Separate order summary, line items and reservation trace; retain exact quantities and independently guarded actions | View (private evidence: `backend/logs/ui-ux-audit/15-sales-orders-desktop.png`) |
| `goods-issues` | Completed issue/detail; P1 UX01/06 | Stop narrow recursive claim/line rendering; explain allocation/preselection next steps without exposing credentials | View (private evidence: `backend/logs/ui-ux-audit/16-goods-issues-desktop.png`) |
| `stock-transfers` | Two completed transfers, detail and unsaved line editor; P1 UX01/03 | Source/destination code/name comparison, compact quantity/unit lines and persistent dialog actions | View (private evidence: `backend/logs/ui-ux-audit/17-stock-transfers-desktop.png`) |
| `stock-adjustments` | Two completed adjustments, detail/unsaved editor; P1 UX01 | Clear signed direction/magnitude, reason/evidence hierarchy and explicit cost authority; no netting away audit evidence | View (private evidence: `backend/logs/ui-ux-audit/18-stock-adjustments-desktop.png`) |
| `stocktaking` | Session lookup and completed count sheet; P1 UX06, P2 UX11 | Make existing report/audit discovery prominent; readable coordinates and workflow state. Preserve blind projections and explicit zero | View (private evidence: `backend/logs/ui-ux-audit/19-stocktaking-desktop.png`) |
| `reports` | All eight projections, real data/empty states; P1 UX02/03 | Compact report selection/filter panel; typed columns, named units/currency and consistent cursor controls | View (private evidence: `backend/logs/ui-ux-audit/20-reports-desktop.png`) |
| `audit` | Real events plus older cursor page; P2 UX06/09/10 | Human event labels with exact code available, readable local timestamp, authorized entity references and sticky table header | View (private evidence: `backend/logs/ui-ux-audit/21-audit-desktop.png`) |
| `users` | Four synthetic accounts, account detail/create fields, viewer denial; P2 UX02/12 | Separate browsing from account creation; group account status/access/security; preserve self/last-admin restrictions | View (private evidence: `backend/logs/ui-ux-audit/22-users-desktop.png`) |
| `roles` | Six roles, selected viewer role, 76 permissions; P1 UX05 | Domain/action permission presentation, wrap-safe labels, selected/change counts; separate registry from assignment editor | View (private evidence: `backend/logs/ui-ux-audit/23-roles-desktop.png`) |

## Accessibility, formatting and state qualifications

Confirmed reflow problems are document/filter/dialog overflow, not the legitimate
need for a wide accounting table. Tables may scroll horizontally inside a named
region; the application shell and filters should not. At 320 px the sampled
balances/reports are 90 px too wide. A mobile product dialog fits horizontally
(356 px client/scroll width) but its 1,237 px content scrolls inside an 808 px area;
line editors have additional clipping. This is not a claim that every dialog fails.

Desktop dialog Tab tracing did not reach an interactive background control;
Escape restored the create trigger. Mobile menu Escape returned focus to its
toggle. Native validation correctly identified SKU/name/base-unit omissions.
These working behaviors must survive redesign. Full NVDA/VoiceOver, touch, 200/400%
zoom, browser matrix and quantitative contrast testing remain follow-up work;
no WCAG conformance claim is made.

Keep the distinction between zero, unrecorded, unauthorized, unavailable and
unsupported. Format decimal **strings** without coercing exact quantities/money
or large identifiers through JavaScript Number. Display a friendly date/time in
the chosen business timezone while preserving exact source ISO/microseconds and
exclusive-boundary semantics. A percentage label must not turn an undefined
ratio into 0%. Financial columns must remain permission-gated, not merely hidden
with CSS. No small demo measurement proves large-list or maximum-ID behavior.

## Preservation and limits

Read-only browser inspection changes normal audit authentication/session state;
all audit sessions were logged out. No business records were created, edited,
posted, reset or deleted. Business/non-authentication audit snapshots before/after
match, including 15 physical/3 reserved/150 VND. Owner preservation uses the accepted
47-fingerprint definition and AUTH_% exclusion; it is not byte identity of a
whole database cluster. Final preservation evidence also checks 111 existing
artifact entries, accepted image tags/IDs, 395 prior Task13 evidence files and
482 source/protected inputs. The demo remains operational.

No source code was changed to produce a screenshot. Browser-only masks and the
explicit GET failure simulation do not alter application files or backend APIs.
Post/approve/delete/permission-save behavior was deliberately not exercised, so
this audit is not a replacement security or business regression suite.

Carry forward **21 High build-tool CVEs, five Medium findings, historical-secret
provenance, independent-host recovery, physical offline media, disk encryption,
operational scheduling and remote CI acceptance**. All Task13 release gates remain
unchanged. The [improvement plan](FRONTEND_UI_UX_IMPROVEMENT_PLAN.md) is a proposal
only. Stop after this audit; no commit, tag, push, public deployment or Task14.
