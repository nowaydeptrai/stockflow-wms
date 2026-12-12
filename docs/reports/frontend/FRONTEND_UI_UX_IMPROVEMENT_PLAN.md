# StockFlow WMS frontend UI/UX improvement plan

UI.5.R closure: [final review](UI5R_FINAL_REPORT.md). Ten isolated passes reused; supplementary accessibility check passed. Manual assistive-technology checks and timing-exception substantiation remain open. Conditional local engineering acceptance only. Task 14 NOT READY; all Task 13 blockers and 0 VND preserved.

Date: 2026-12-10, Asia/Saigon. **Original audit proposal; UI.0-UI.5 were subsequently authorized by the owner.** Read the [rendered audit](FRONTEND_UI_UX_AUDIT.md) for observations,
screenshots, priorities and limitations. No Task14 work has begun. Budget: **0 VND**.

## Product direction and priorities

Present StockFlow as a practical warehouse workbench: clear scope, stock identity,
operational state and the next permitted action. Keep security/evidence available
without making every screen read like a response-object inspector. Preserve the
existing gray/kraft identity; the audit does not justify a new logo, decorative
illustrations, gradients, paid fonts or an unrelated frontend rewrite.

Recommended order:

1. **P1 readability/reflow:** fix recursively nested facts, split numeric cells,
   537 px movement rows, mobile filter/dialog overflow and unreachable mobile close.
2. **P1 selection/access clarity:** compact authorized references, visible code/name/
   unit context, wrap-safe permission editing with reviewable changes.
3. **P2 daily efficiency:** navigation icons, dashboard hierarchy, typed document
   lists, exact formatting, pagination and persistent validation/state feedback.
4. **Cross-cutting verification:** keyboard/touch/reflow, precision, permission-
   restricted views and the preserved transaction/recovery flows.

UI priority is separate from security severity. Completing every visual item would
not resolve the Task13 release blockers or authorize public deployment.

## Design system specification

These are proposed tokens/acceptance targets, not source changes already made.

| Area | Direction |
|---|---|
| Surfaces | Reuse charcoal `#25282b`, steel `#4b5055`, light gray `#f1f2f3`, concrete `#d5d7da`, white work surfaces; use a lighter main canvas where it improves separation |
| Accent | Kraft/cardboard `#b88a56` and `#d9be98` for selected states, small rules and restrained highlights; dark readable text on light kraft, not assumed white text |
| Semantics | Reserved green/amber/red for confirmed state meaning, always with text/icon; never communicate quantity direction, error or permission only by color |
| Typography | Existing Inter/Segoe/system stack; approximately14 px body,13-14 px dense tables,28 px page title; tabular numerals; no thin low-contrast text |
| Spacing | Consistent4/8/12/16/24/32 px scale; compact48-64 px normal table rows, with longer content in an explicit expansion |
| Icons | One consistent16-20 px functional SVG set; reuse repo-native assets or author simple code-native icons; unique product/receipt/issue/transfer/count symbols, not ambiguous letter pairs |
| Action hierarchy | One clear primary action per page/workflow; secondary neutral actions, links for opening records, destructive style only for real destructive intent |
| Navigation | About224-248 px expanded/64 px collapsed; independent viewport-height scrolling, current group/context, accessible names and keyboard-visible collapsed hints |
| Responsive | Desktop comparison tables remain tables; mobile prioritizes code/name/status/quantity with controlled row expansion. Wide ledgers scroll inside named regions, never the entire page |
| Visual language | Flat solid fills, modest borders/radius, no gradients, no decorative motion, no glossy KPI cards; status imagery must have an operational purpose |

Verify text/icon/focus contrast for actual foreground/background combinations;
token selection alone does not establish accessibility compliance.

## Reusable component strategy

Extend the existing React components/contracts incrementally. Do not introduce a
large UI library or change dependencies just to restyle these screens.

| Proposed component/contract | Existing source seam | Required behavior |
|---|---|---|
| `AppShell`, `ModuleNav`, `MobileNav` | `app/Workspace.tsx`, `app/navigation.ts`, `workspace.css` | Sticky/bounded shell, distinct functional icons, visible mobile close, correct focus return; retain permission filtering and warehouse invalidation |
| `ModuleHeader`, `ScopeContext` | `PageHeader`, `ScopeSelect`, `WarehouseProvider` | Name/code plus exact scope; indicate company-wide vs warehouse scope. Preserve a title and useful selection guidance when no scope is chosen |
| `FilterBar`, `AdvancedFilters` | `.catalog-filters`, `ReportFilters`, feature filter forms | Two to four primary filters, aligned controls, applied-filter summary and clear/reset; rare technical filters disclosed without deleting their capability |
| `AuthorizedReferenceField` | `features/catalog/Lookup.tsx`, `ReferencePicker` | One compact code/name search/selection surface; bounded authorized results, keyboard selection and explicit loading/no-match/denied/error states; keep exact ID fallback where supported |
| `DataTable` with domain columns | Shared `Table`, feature tables | Explicit column widths/alignment; sticky header/identity where useful; no recursive object inside a narrow cell; accessible caption/scroll-region label; stable row actions |
| `OffsetPagination` / `CursorPagination` | Shared `Pagination`, report/audit controls | Shared visuals, distinct semantics. Show totals only if the current API returns them; never fake arbitrary cursor page jumps or fetch all data |
| `EntityReference` | Generic IDs, row-name/heading helpers | Authorized code/name and secondary exact identifier. If lookup is not admitted, show the supported ID/unavailable state without leaking another scope |
| `ExactQuantity`, `MoneyValue`, `ExactIdentifier` | Existing feature `contracts.ts`, `FactView` | String-preserving display, unit/currency next to value, no digit wrapping, no unsafe Number conversion. Keep exact original values available to keyboard/screen readers/copy |
| `BusinessDateTime`, `StatusBadge` | Raw timestamp/enums, `Status` | Consistent business timezone/display and exact source ISO access; human labels mapped from unchanged enums; explicit zero/undefined/unavailable semantics |
| `DocumentHeader`, `DocumentLines`, `WorkflowActions` | Purchasing/sales/operations detail pages, `FactView.tsx` | Summary first, full-width line table, next permitted action and state/history; conversion/reconciliation/audit in named disclosures or tabs |
| `FormField`, `ValidationSummary`, `DialogForm` | Shared `Dialog`, `CatalogForm`, `DocumentEditor`, `OperationEditor`, `IssueEditor` | Native modal/focus foundation retained; described errors/required fields; scrollable body and persistent actions; cancel/unsaved guards and no duplicate command |
| `KpiCard`, `WorkQueue`, `ChartFrame` | `DashboardPage`, `CountChart` | A small primary KPI row, permission-aware financial data, named queues, readable responsive axes/legends, safe keyboard navigation and exact-data alternative |
| `PermissionAssignmentPanel`, `ChangeReview` | `AdministrationPage`, `CheckSet` | Search/finer resource groups, selected-only view/counts, wrap-safe labels, visible unsaved changes and exact add/remove review; preserve disabled/delegation/self/last-admin restrictions |
| `LoadState`, `EmptyState`, `ReadError`, `AccessDenied` | Existing shared state components | Stable layout, distinct first-use/filter-empty/unavailable/denied semantics; safe retry/back/clear actions; never classify uncertain writes as retryable reads |

Do not remove `FactView` everywhere at once. Retain it as an advanced evidence
renderer where appropriate; replace its use in primary rows and document line
layouts with explicit typed presentations first. Financial amount/evidence objects
should become one labeled value/status cell, not nested definition lists.

Reference labels must use already authorized endpoints and correctly scoped caches.
Clear/invalidate them when identity or warehouse changes. No preloading another
warehouse, unbounded enumeration or new backend lookup endpoint is part of this plan.

## Route delivery backlog

All routes below are `/workspace/<route>`. Phases U1-U5 are proposed UI work, not
Task14 implementation that has already started.

| Route | Priority / phase | Concrete deliverable and acceptance |
|---|---|---|
| `dashboard` | P2 / U4 | Scope/freshness header, primary KPIs and actionable queues; preset dates without silently changing snapshot/window semantics; charts legible at390 px |
| `products` | P1 / U2 | Compact SKU/search/status toolbar with advanced product filters; name/code/unit columns; named Create product action; persistent validation summary |
| `categories` | P2 / U2 | Tree/list presentation, compact parent selection, clear initial-empty vs filtered-empty actions; no invented hierarchy data |
| `units` | P2 / U2 | Clear Units/Conversions navigation, named from/to units and exact factor detail; no numeric precision loss |
| `barcodes` | P2 / U2 | Coherent product context, clear scan/exact lookup and registration affordance, distinct no-selection/no-barcode states; no unsupported scanning feature promised |
| `suppliers` | P2 / U2 | Shared partner table and authorized business summary; consistent detail/create/edit placement |
| `customers` | P2 / U2 | Same partner table/field/state contracts; keep separate supplier/customer API semantics |
| `warehouses` | P2 / U2 | Code/name/status rows, human sort labels, consistent detail links and scope explanation |
| `locations` | P2 / U2 | Named warehouse context, compact location list and filters; distinguish company-wide catalog from warehouse data |
| `inventory-balances` | P1 / U1-U2 | No document overflow at320/390 px; named product/location/unit, physical/reserved/available comparison; exact valuation tab |
| `inventory-movements` | P1 / U1-U2 | Normal compact rows, no expanded conversion object by default; source/direction/time/quantity visible; exact evidence expansion and controlled horizontal scrolling |
| `batches` | P2 / U2 | Product/batch/expiry readability and honest empty state; preserve unavailable/undated distinctions |
| `purchase-orders` | P1 / U3 | Partner/date/status document table, summary/lines/fulfillment layout, compact line editor and immutable economic identity |
| `goods-receipts` | P1 / U3 | Order-to-receipt context and location/unit/quantity clarity; preserve entered/base quantities and posting/recovery semantics |
| `sales-orders` | P1 / U3 | Separate order, reservations and fulfillment; no single-character line headers or decimal breaks; visible allocation/issue next steps |
| `goods-issues` | P1 / U3 | Readable line/claim evidence and order/allocation context; no raw live preselection credential display or new issuance bypass |
| `stock-transfers` | P1 / U3 | Source/destination names, readable line editor at390 px, persistent actions; preserve legitimate same-warehouse transfers and independent approval |
| `stock-adjustments` | P1 / U3 | Clear increase/decrease magnitude, reason/evidence and authorized cost input; no visual simplification that changes posted sign/value |
| `stocktaking` | P1 / U3 | Promote existing report/audit session discovery, readable coordinate/state columns and observation workflow; no new session-list API assumption; blind counts stay blind |
| `reports` | P1 / U2-U4 | All eight projections use compact filters, typed quantities/money/summary columns and safe cursor controls; no nested progress object as a giant row |
| `audit` | P2 / U4 | Readable timestamps/action labels/entities with exact codes available; bounded older/newer navigation; never expose raw audit payloads |
| `users` | P2 / U4 | Browse/detail/create separation, grouped account/access/security panels, precise review copy; preserve protected own-account and last-admin behavior |
| `roles` | P1 / U4 | Finer resource groups and safe label wrapping, selected/change counts and permission diff; registry separate from assignment workflow; no changed permission IDs/grants |

## Proposed implementation phases and review gates

| Phase | Scope / relative effort | Deliverables and exit gate |
|---|---|---|
| U0 - approve baseline | Small | Approve this backlog/design tokens and precise scope; retain all audit screenshots/preservation hashes. No code until explicit instruction |
| U1 - shared layout and critical readability | Medium | App shell/mobile close, width containment, table/number contracts, typed replacement for worst nested cells. No page overflow at320/390/768/1024/1440; original IDs/decimals intact |
| U2 - catalog and inventory | Medium | Compact lookup/filter/pagination/state patterns across master data and inventory, then report table foundations. Movement rows approximately48-64 px unless explicitly expanded; eight rows no longer require a five-thousand-pixel page |
| U3 - document workspaces | Large | Purchasing, receiving, sales, issues, transfers, adjustments and counting summaries/line editors/state actions. Preserve independent approval, uncertainty recovery, idempotency, scope and blind projections |
| U4 - management and operational overview | Medium-Large | Dashboard/chart hierarchy, all report projections, audit/user/role workflows. No colliding permission labels; selected/changed assignments reviewable before the unchanged command |
| U5 - accessibility and acceptance | Medium | Keyboard/screen-reader/reflow/touch/contrast checks, consistent loading/empty/error/denied states, targeted browser/unit verification and new sanitized screenshots; no Task13 gate waiver |

Dependencies: U1 precedes feature migrations; U2 reference/value contracts precede
U3; U4 reuses the same tables/formatters. Each phase should remain independently
reviewable. Effort labels are relative scope, not time/cost promises. No paid tool,
service, external account or new infrastructure is needed.

## Presentation acceptance criteria

- All23 module routes remain reachable according to existing permission rules.
  Management must remain accessible without scrolling the entire desktop page;
  mobile navigation must expose Close within the first viewport.
- At320/390 px, shell/forms/filters stay within the viewport. A deliberately wide
  table may scroll only inside a named region; row identity/actions remain usable.
- At1440 px, movement rows and primary line items do not contain fully expanded
  conversion/history objects. Header words and decimal strings never break into
  single-character columns. Optional long content is explicitly disclosed.
- Primary product/inventory/document records should appear in or near the first
  desktop viewport with advanced filters closed. Avoid fixed height rules that
  hide valid content merely to satisfy a screenshot target.
- No conflicting action styling: open-record links, primary commands, secondary
  filters and destructive commands have distinct, consistent roles.
- Exact value examples remain distinguishable: zero vs missing/unavailable;
  quantity `15.000000`, value `150.000000000000`, factor `1.000000000000`, signed
  movement `-1.000000`, large string IDs and microsecond ISO boundaries. Friendly
  display may suppress insignificant zeros but must preserve original exact data;
  no silent rounding or scientific notation. Never total money with binary floats.
- Keep source currency and financial evidence separate from commercial revenue.
  Showing a ratio as a percent requires a correct label and retained exact basis;
  undefined coverage is never presented as0%.
- Native modal initial focus/Escape/focus restoration and unsaved guards survive.
  Inline validation is persistent/described; user can discover all invalid fields
  without attempting server mutations. Test constrained dialogs at mobile size.
- Charts have readable labels and a named exact-data alternative; do not create
  90 sequential Tab stops for two small plots. Missing/gaps/zero and count-range
  protections must remain explicit. Different series cannot rely on reused color
  alone; use label/pattern/line-style distinctions without gradients.
- Permission search/groups, protected ADMIN/self rules, selected hidden grants and
  scope restrictions are preserved. A change review shows exact additions/removals;
  it must not claim another account's effective permissions when the API supplies
  only assigned roles. Do not add unsafe bulk-grant shortcuts.

## Verification strategy for a later authorized implementation

Use the existing synthetic fixture/environment boundaries and distinct candidate
artifacts. Do not overwrite accepted image tags or111 release artifacts. Capture
before/after screenshots at the same viewport, route, role and state; mask identity/
passwords and keep raw evidence ignored. Preserve the current demo/owner state.

Run relevant existing frontend unit tests and selected real-backend browser cases
after affected components change; target precision, reference scoping, permission
denial, dialog keyboard/reflow and state transitions. Retain existing CSRF/cookie/
session-recovery coverage and economic idempotency journeys. No repeated full
backend447-test suite is justified by CSS alone; changes touching security or
business contracts require their appropriate regression scope and new authorization.

For high-row-count/long-name/large-ID stress, use a separately approved disposable
synthetic fixture or clearly labeled browser read fixture; do not populate or reset
the owner's DB/current demo merely to make screenshots look realistic. Do not
fabricate successful backend workflow evidence from mocked responses.

Perform manual screen-reader, keyboard/touch, zoom/reflow and actual contrast
checks before claiming accessibility acceptance. Automated naming/overflow
measurements are useful evidence but do not certify WCAG conformance.

## Boundaries that must not change

This plan does not authorize backend APIs, schema/migrations, transaction logic,
RBAC/warehouse scope, financial/last-admin/blind-count restrictions, CSRF/cookies,
JWT/session behavior or automatic write retry changes. Keep the47 owner business
fingerprints, existing secrets/demo records, accepted artifacts/images and all prior
evidence intact. Authentication-only audit effects during testing must be disclosed.

Task13 blockers remain **21 High build-tool CVEs, five Medium findings, historical-
secret provenance, independent-host recovery, physical offline media, disk
encryption, operational scheduling and remote CI acceptance**. Public release stays
BLOCKED regardless of visual progress. No commit/tag/push/publication/deployment
or Task14 implementation is part of this audit. **Stop after delivering the plan.**

## UI.1 acceptance update

Shared layout and table foundations passed targeted local verification. See
[the implementation report](FRONTEND_UI_UX_IMPLEMENTATION_REPORT.md) for
measurements, screenshot pairs, preservation evidence and remaining issues.
UI.2 is locally accepted as recorded below. Task 13 public release remains BLOCKED.


## UI.2 acceptance update - 2026-12-10

UI.2 catalog, warehouse/location and inventory presentation is complete within the authorized scope. Reused UI.0-UI.1 evidence and shared gray/kraft foundations; no full audit, new dependency, business/API/security change or accepted-runtime rebuild. Primary/advanced filters, searchable authorized references, catalog/partner context, lifecycle badges, inventory quantity priorities, exact formatting, compact details, empty states and described validation feedback are implemented.

Exit evidence: 13 targeted tests, type check, lint and production build pass. Real Edge verified 56 route/view/viewport combinations at 1440/1024/390/320 px with comparable screenshots, zero document overflow and zero page errors. Movement rows remain about 56 px desktop / 61 px mobile. Exact availability, financial denial, bounded references, retained closed-filter values, reset and keyboard/dialog validation checks pass. See the [implementation report](FRONTEND_UI_UX_IMPLEMENTATION_REPORT.md) and consolidated browser evidence (private evidence: `backend/logs/ui2/acceptance-browser.json`).

All 47 owner and 47 demo business fingerprints, accepted images, protected secrets, release archives, prior evidence and running demo start times are preserved. Source changes reconcile to pre-edit hashes. Isolated verification containers/volume/network were removed. Temporary CA deletion stalled and was cancelled; the certificate remains for owner cleanup (exact thumbprint in the report). Disposable UI.1 and UI.2 filesystem directories remain for owner cleanup because automatic approval review blocked the narrowly scoped UI.1 removal; no bypass was attempted. Exact paths and cleanup status are in the report.

Remaining limitations: intentional table-region scrolling, small synthetic dataset, and full assistive-technology/accessibility acceptance. Full report projections remain assigned to the later phase. Cost remains **0 VND**; all Task 13 public-release blockers remain unchanged. **Stop after UI.2. UI.3 and Task 14 have not started. No commit, tag, push or public deployment.**


## UI.3 acceptance update - 2026-12-10

UI.3 document and business workflow interfaces are locally accepted. Purchase orders, receipts, sales orders, issues, transfers, adjustments and stocktaking now use business references, lifecycle headers, compact line layouts, typed quantity tables, searchable authorized selectors, structured fulfillment/reconciliation evidence and responsive forms. Posting/recovery presentation changed; its exact identity, version, locking and command contracts did not. Backend/API, decimal decoders, lifecycle rules, maker-checker rules, scope, financial and blind-count restrictions remain unchanged.

Exit evidence: **37 targeted tests**, type checking, lint and production build pass. Real authenticated Edge verification passed representative purchase **6 + 4** receipts, sales **2 + 2** issues, a same-warehouse transfer, an adjustment, maker/independent-checker restrictions, unauthorized access, nonfinancial redaction, blind explicit-zero observation, independent count review and exact receipt posting recovery after committed-response loss/reload. Four supplemental modeled browser recovery cases passed. **84 comparable before/after pairs** cover list/detail/editor states at 1440/1024/390/320 px; final measurements show no document or dialog horizontal overflow. See the [implementation report](FRONTEND_UI_UX_IMPLEMENTATION_REPORT.md) and browser acceptance evidence (private evidence: `backend/logs/ui3/acceptance-browser.json`).

All 47 owner and 47 accepted demo business fingerprints, 19 image references, accepted archives/secrets, prior evidence and original running demo start times are preserved. Authorized changes reconcile to pre-edit hashes and the unchanged 111-entry release manifest. UI.3 used an isolated synthetic clone; its containers/volume/network were removed. No CA trust was installed and no certificate confirmation was automated. The new disposable UI.3 secret directory remains for owner cleanup. Previously reported UI.1/UI.2 directories and the UI.2 trusted CA were absent at read-only recheck; this phase did not remove them or bypass prior restrictions.

Intentional table scrolling, long mobile form scrolling, high-volume/edge-case coverage and full assistive-technology acceptance remain open. Task 13 release blockers are unchanged and public release remains **BLOCKED**. Cost: **0 VND**. **Stop after UI.3. UI.4 and Task 14 have not started. No commit, tag, push or public deployment.**


## UI.4 acceptance update - 2026-12-10

**UI.4 is locally accepted. Public release remains BLOCKED.** Reused accepted UI.0-UI.3 components and evidence without repeating completed audits. Dashboard scope/freshness, KPI hierarchy, operational queues and exact-data charts; all eight compact report projections, advanced/applied filters, cursor history and CSV feedback; user/security panels, grouped permissions, selected-only/search and exact assignment review; audit business-time/action/reference presentation and bounded navigation are complete within the existing APIs.

No dependency, backend API, schema, business-rule or security-boundary change was made. Exact decimals, identifiers, financial omission/denial, aggregation boundaries, warehouse scope, blind reporting, permission revocation, protected administration, audit confidentiality and authenticated CSV bytes remain intact. Sparse admitted movement-count maps retain known-zero semantics; missing sections/explicit missing values remain distinct. No unsupported KPI or commercial revenue/profit calculation was introduced.

Verification: **25 targeted frontend tests**, **two existing backend CSV security tests**, TypeScript, lint and production build pass. Real-backend authenticated Edge verification passes 12 security/consistency checks and six read interaction checks. Separate modeled fixtures cover loading, empty, 403/503 and CSV 413/no-partial-download feedback. There are **56 comparable before/after screenshot pairs** across **1440, 1024, 390 and 320 px**, with zero final document overflow or page errors. See the [UI.4 implementation report](FRONTEND_UI_UX_IMPLEMENTATION_REPORT.md), measurements (private evidence: `backend/logs/ui4/acceptance-browser.json`), screenshots (private evidence: `backend/logs/ui4/SCREENSHOT_INDEX.md`), security evidence (private evidence: `backend/logs/ui4/security-browser.json`) and preservation (private evidence: `backend/logs/ui4/preservation.json`).

All **47 owner fingerprints, 47 demo fingerprints, 19 accepted image references**, protected secrets, release artifacts and prior evidence pass preservation. The active production demo is unchanged. Isolated Docker resources were removed. UI.3's disposable secret directory still exists; UI.4's disposable directory and candidate artifacts remain locally. No filesystem/certificate approval restriction was bypassed; no trusted CA was installed. Cleanup status and limits are recorded in the implementation report.

**UI.5 and Task 14 are not started. Stop after UI.4 acceptance. No commit, tag, push or public deployment. Budget: 0 VND.** Task 13 release blockers remain **21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance**. UI acceptance waives none of them.


## UI.5 final acceptance update - 2026-12-10

**UI.5 verification is complete with conditional local acceptance. Full WCAG 2.2 AA conformance is NOT established. Task 14 is NOT READY / not started; public release remains BLOCKED.** Reused accepted UI.0-UI.4 components/evidence without repeating completed business audits. The [final report](FRONTEND_UI_UX_FINAL_ACCEPTANCE_REPORT.md) contains complete route/criterion matrices, visual/performance comparisons, regressions and preservation evidence.

All **23 routes at 1440/1024/390/320 px** pass: **92 samples**, zero document overflow/page errors and **96 comparable pairs** including password validation. Small fixes add contextual titles, headings for empty scope/projection states, a permission-filtered module index, described/focused password errors and clean search-only cancellation while preserving real-edit guards. Industrial gray/kraft CSS and dependencies are unchanged.

**65 unit tests**, TypeScript, lint and production build pass. Complete browser invocation: **20 pass, 10 environment-gated skips, zero failures**. Isolated real-backend checks pass **138 six-role route gates, 13 workflows, 12 report/security checks and seven volume checks** over **10,050 synthetic rows**. Exact precision, warehouse/financial denial, permission revocation, blind counts, maker-checker, posting recovery, bounded paging and actual CSV limits/bytes remain intact. Read-seeded volume data is explicitly separate from economic posting evidence.

The 55-criterion accessibility matrix (private evidence: `backend/logs/ui5/accessibility-matrix.json`) records **21 verified in stated scope, 17 partial, two unverified and 15 not applicable**. Live screen-reader speech could not be verified because the native helper was unavailable. Browser keyboard/semantics, sampled contrast, reduced motion, CSS resizing and spacing have evidence; native zoom/touch/high contrast, timing/multilingual assessment and exhaustive states remain incomplete. No conformance certificate is claimed.

JavaScript changed **555,730 -> 557,369 bytes**; CSS stayed **25,234 bytes**; estimated gzip changed **189,134 -> 189,412 bytes**. Controlled retained JS heap measured **3.37 -> 3.39 MiB**. Small local timing samples are observations, not p95/Web Vitals/remote-device acceptance guarantees.

All **47 owner fingerprints, 47 demo fingerprints, 19 image references**, secrets, release artifacts, prior evidence and original container start times pass preservation. Production demo unchanged. Isolated Docker resources removed; UI.3/UI.4/UI.5 secret folders and local candidate/evidence artifacts remain for owner cleanup. No filesystem approval restriction was bypassed, trusted CA installed or certificate/security confirmation automated.

**Task 14 is NOT READY and was not started. Stop after UI.5 final acceptance. No commit, tag, push or public deployment. Budget: 0 VND.** All Task 13 blockers remain **21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance**. Conditional UI acceptance waives none of them.
