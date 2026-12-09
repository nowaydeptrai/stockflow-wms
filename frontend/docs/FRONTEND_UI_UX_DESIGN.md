# StockFlow industrial warehouse design system

## Visual identity

Use a loading-dock and inventory-label visual language. Charcoal steel frames the workspace. Concrete gray covers broad work surfaces. Cardboard brown marks active navigation and primary emphasis. Kraft beige supports warehouse context and label surfaces. Approximate the neutral, brand and semantic balance at 80%, 15% and 5%.

Gradients are prohibited throughout the app, including CSS images, cards, buttons, authentication, charts, tooltips, SVG artwork, skeletons and empty states. Use solid fills, strokes, restrained small shadows and purposeful contrast. Exclude glassmorphism, neon, glows and decorative animation.

The proposed StockFlow mark is a kraft carton seen from a slight angle, with a stepped dark packing-tape seam shaped like an S and a short three-bar inventory label. Add a Charcoal Steel wordmark in a compact semibold face. A monochrome carton silhouette serves the collapsed rail and favicon. Keep clear space of one tape width and simplify details below 24 px. Use barcode motifs decoratively with accessible real SKU text adjacent when applicable. Use original flat SVGs with solid fills or natural warehouse photography of steel racks, cartons, pallets and realistic location placards. Avoid synthetic metrics, identifying customer labels and distracting imagery behind operational controls.

## Tokens

| Token | Value | Use |
| --- | --- | --- |
| Charcoal Steel | #25282B | Sidebar, primary text, dark controls |
| Industrial Steel | #4B5055 | Secondary text, icons, equipment |
| Concrete Gray | #D5D7DA | Workspace canvas and decorative borders |
| Warehouse Gray | #F1F2F3 | Subpanels, table headers and alternate rows |
| Clean White | #FFFFFF | Tables, forms and dialogs |
| Cardboard Brown | #B88A56 | Active rail marker, outlines and selected accents |
| Kraft Paper | #D9BE98 | Warehouse badge, brand label and selected surfaces |
| Success / Completed | #357A50 | Completion marker |
| Warning / Pending | #B78632 | Pending marker |
| Error / Rejected | #B74444 | Rejection marker |
| Information / Processing | #476C92 | Processing marker |
| Neutral / Draft | #777D83 | Draft marker |

Use charcoal text on kraft and cardboard. Use dark text on neutral status labels with the named semantic color on an adjacent icon/indicator. Use white on charcoal for primary shell labels. Light borders divide content, while interactive boundaries and focus rings use stronger contrast. Test each actual foreground/background/state pair for 4.5:1 normal text, 3:1 large text and 3:1 visible control boundaries and meaningful graphics. Use text plus status icon, stroke or pattern, including solid charts with legends and data tables.

## Type and dimensions

Use locally served Inter with system sans fallback, 14 px/20 body, 13 px/18 table, 12 px/16 supporting labels, 18 px/24 section titles and 24 px/30 page titles. Use tabular numerals and right-align quantities and VND. Use a compact monospace face for SKU and location codes only. Keep Vietnamese diacritics and zoom legibility. Use 4, 8, 12, 16, 24 and 32 px spacing, 4 px dense-control and 6 px panel radius, 36–40 px table rows and 32–40 px controls. Use a 44 px target in touch-first workflows. Use a consistent 16–20 px icon grid and recognizable industrial pictograms with accessible names when actionable.

## Layout and components

- Desktop uses a 232 px charcoal sidebar, cardboard active marker and text, 56 px header, breadcrumbs and clearly labeled warehouse scope. Main workspace uses 24 px gutters, a compact action bar and white tables/forms. Admin nav is permission-aware. At medium widths collapse to a labeled 64 px rail. Below 768 px use a modal nav drawer, stack actions and selectors, and retain a labeled horizontal scroll area for dense tables.
- Use sticky table headings where useful, stable sort/filter labels, visible selected states, server pagination and responsive priority columns with details available on smaller screens. Include empty results, invalid filters, loading, stale values, permission denial and retryable failures. Loading uses static gray placeholders or subdued solid motion with reduced-motion support.
- Forms use real labels, help and field errors with focus on an error summary. Use grouped document header and lines, explicit units, version conflicts with reload, read-only views on posted state and timelines with actor, state and time where supplied. Dialogs trap and restore focus. Confirm irreversible approval/posting/cancellation actions with document number, exact action, scope and expected effect. Disable duplicate submission while pending and report success or safe recovery.
- Meet WCAG 2.2 AA. Support keyboard navigation, focus-visible rings on every background, native table semantics, screen reader names and live regions, zoom to 200%, reflow at 320 CSS px with contained data-grid scrolling, non-color status cues and reduced motion. The DOM and accessibility tree follow permission and blind count rules.

## Screen direction

| Area | Design |
| --- | --- |
| Login | Steel-rack and boxed-stock imagery in a separate panel, compact carton wordmark and clear white form |
| Dashboard | Compact scoped KPI tiles and solid gray/brown charts, visible timeframe and evidence labels |
| Products | SKU labels, literal barcode text and unit/packaging details |
| Warehouses | Rack and facility iconography, location identifiers and operational status |
| Inventory | Dense quantity grid with physical, reserved and available columns and explicit base units |
| Purchasing | Purchase-document headers, supplier details and guarded VND fields |
| Goods receipt | Inbound label and pallet icon, source lines and verifier-friendly posting summary |
| Goods issue | Outbound label, reservation context and scoped shipping detail |
| Transfers | Source and destination blocks with a directional pallet cue |
| Adjustments | Signed quantity, reason and labeled checker/posting steps |
| Stocktaking | Count checklist, distinct observation and reviewer views, blind default |
| Reports | Solid neutral series, cardboard highlights and explicit CSV availability and scope |
| Administration | Compact form layout, clear effective grant and security-change states |
| Empty and loading | Quiet solid icons of an empty carton or rack and concise next actions |


## Phase 12.1 implementation

Sign-in and Account Security use a concrete-gray panel, white controls, Charcoal Steel actions, a Kraft Paper secondary action and Cardboard Brown markers. StockFlow uses the original carton mark and a solid-color rack-and-carton illustration. The illustration is decorative and moves above the form on narrow viewports. Form controls have visible labels, browser autocomplete hints and focus styles. Status changes have accessible feedback. The current UI covers session expiry, denied access, password change, and current or all-session logout. The application shell and business views remain later-phase work.


## Phase 12.2 workspace and shared controls

The shell uses a 232 px charcoal sidebar with a 64 px collapsed rail, cardboard active markers, a concrete canvas and white surfaces. At 768 px and below the sidebar becomes a disclosure. Top navigation includes a labeled warehouse select and native account disclosure. Breadcrumbs and a skip link identify and reach the main content.

Shared UI includes buttons, input/select/search, cards, page headings, status labels, table wrappers, pagination, native dialogs and confirmations, disclosure menus, notifications, and loading, empty, error and denied states. Native controls retain keyboard semantics, clear focus, and text status. The login illustration uses converging steel racks, asymmetrical cartons, pallets, barcode labels, aisle markings and solid overhead light panels.

## Phase 12.3 catalog patterns

Catalog tables use compact SKU and code labels, status text, separate filter controls and server pagination. Category trees use nested semantic lists. Products link to their barcode and conversion workflows. Editors use labeled fields, searchable reference choices, validation messages and keyboard-operable confirmation. Product prices have distinct names from purchasing cost and inventory valuation. The shell and the solid-color industrial palette carry through unchanged.

## Phase 12.4 operational views

Warehouse codes and flat location labels use the existing compact industrial controls. Inventory quantities have explicit physical, reserved and available headings. Batch dates retain ISO semantics and a missing expiry is labeled as unrecorded. Movement direction and immutable conversion evidence are separate columns. Valuation labels identify VND and persisted pools, with empty results distinct from zero.

## Phase 12.5 document workspace

The existing industrial shell now hosts compact purchase and receiving documents, separate header and line sections, stable source-line labels, conversion snapshot disclosure and server fulfillment evidence. Draft forms use dynamic line controls and unsaved-change protection. Receiving has a dedicated posting summary confirmation and explicit recovery state. Batch registration presents immutable identity and dates. Solid neutral, kraft and cardboard tokens continue throughout.

## Phase 12.6 sales and shipping

Outbound documents reuse the industrial header, stable line labels, compact facts and conversion disclosure. Reservation coordinates and quantities remain separate from issued and outstanding quantities. Preselection shows operational context with a masked, transient credential. Whole release and final posting use explicit confirmation. Customer and product pickers support authorized search. Financial labels distinguish sales unit price from historical issue cost and inventory valuation.

## Phase 12.7 operational documents

Transfers show separate source and destination warehouse/location inputs. Adjustment lines display Increase (+) or Decrease (−), a positive magnitude, evidence reference and independently authorized acquisition cost. The compact industrial document layout displays lifecycle actor/timestamp facts and frozen conversion snapshots. Confirmation and reconciliation reuse solid neutral, cardboard and kraft styling.

## Phase 12.8 counting sheets and audit

Stocktaking uses compact operational count tables with location/product/batch/base-unit identity, explicit textual states, quantities and small action groups. UNCOUNTED, explicit zero, OPEN, OBSERVED, EXPIRED, STALE, REVIEWED and CORRECTED remain distinct without relying on color. Scope and observation forms reuse native dialogs and searchable product selectors. Physical-custody and five-minute observation instructions sit with the counting sheet. Reviewer expected/variance disclosure is explicit. Investigation preserves timestamped attempt lineage and correction history, while audit presents a read-only metadata table with server filters and cursor controls. All fills reuse industrial gray, charcoal, white, cardboard and kraft tokens; no gradients are used.

## Phase 12.11 design audit

The accepted warehouse palette, original carton/rack assets and solid fills are preserved. Operational text, compact headings/panels, table numerals, native checkbox sizing, status marks, responsive dialogs, searchable references and keyboard-focusable overflow regions have been standardized. Login fills the mobile viewport and retains warehouse branding. Existing flows and backend facts are unchanged. See [UI/UX audit](PHASE1211_UI_UX_AUDIT.md) for all 23 routes, four viewport sizes, reference coverage, screenshots and remaining accessibility limits.

## Final Phase 12.12 acceptance

All 23 module routes, account screens and login were rechecked in the production build at four viewport sizes, including keyboard/dialog/unsaved-change and exact-reference behavior. Audit warehouse/location discovery now respects nested routes and source grants. Stocktaking visibly blocks commands under unresolved correction review. Industrial solid fills remain unchanged. Sanitized evidence and accessibility sampling limits are in [final acceptance](TASK12_FINAL_ACCEPTANCE_REPORT.md).

