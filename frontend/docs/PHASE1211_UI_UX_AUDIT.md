# Phase 12.11 UI/UX audit

Scope: the existing 23 module routes, login, account security/password change, shared shell, document forms, reporting and administration. No business workflow or backend API was redesigned. The Industrial Warehouse palette and existing original carton/rack SVGs are retained; rendered CSS/SVG uses no gradients, neon or glass effects.

## Findings and fixes

| Finding | Improvement |
| --- | --- |
| Generic input sizing enlarged checkboxes to 44 px | Checkbox/radio controls now have deliberate 18 px geometry and readable inline labels; ordinary controls keep usable target heights. |
| Excess card whitespace and uneven dashboard desks | Compact consistent headings, 14 px operational text, 12–16 px panels, tabular numbers, smaller KPI cards and top-aligned desks. Undefined backend fields are omitted rather than represented as invented measures. |
| Narrow screens and long identifiers | Single-column form/matrix layouts, bounded dialogs, wrapping actions, deliberate table overflow and exact reference labels. |
| Table overflow was difficult to reach with a keyboard | Scrollable tables are explicitly focusable and labeled. Native selects retain keyboard interaction, validation and exact identifier values. |
| SPA navigation lacked a clear focus destination | Actual route transitions focus the main region; initial loading does not draw an unnecessary full-page focus frame. Skip link and mobile Escape/return-focus behavior remain. |
| Administrative drafts could disappear during SPA navigation | Unsaved administrative field/assignment changes now use the existing navigation blocker and unload warning, with explicit discard/keep-editing choices. Submitted credentials are cleared from their source form. |
| Read-only protected role matrices could not be searched | Search remains usable while mutation checkboxes and protected save actions remain disabled. |
| An existing reservation release confirmation was bypassed | The release button now opens its existing whole-reservation confirmation dialog. |
| Shared reference requests fired for every keystroke/control | Search settles for 250 ms, obsolete reads cancel, results stay paginated at 20, and concurrent identical lookups share only their in-flight request. No settled business-data cache is introduced. |
| Public route chunks could fail without a useful boundary | Feature loading has a status fallback and safe explicit reload boundary; no automatic page reload or mutation retry occurs. |
| Login branding left a gray gap on mobile | The security surface fills the remaining viewport; desktop retains a solid warehouse operations placard over the original rack illustration. |

## Reference-input audit

| Area | Authorized selection now available |
| --- | --- |
| Catalog | Parent category, category, base/from/to unit filters; existing product, SKU, partner and conversion selectors now share debouncing and bounded results. |
| Purchasing | Supplier and source-order filters; confirmed purchase-order discovery for receiving; owned source lines, warehouse-owned locations, product/warehouse batch lookup, entered/order units, receipt-history discovery and batch-registration product. |
| Sales/issues | Customer/source-order filters; confirmed sales-order discovery and entered units for issue claims. Recipient-bound credentials remain password inputs and are never searchable or stored. |
| Reservations | Owned sales-order lines from the already-loaded bounded detail, matching product/warehouse balance lookup with coordinate/availability labels, source-line filter and authorized user recipient lookup. Reservation discovery/release remains within its source order. |
| Transfers/adjustments | Source/destination locations from their actual selected warehouse, product-scoped batch choices and existing product/unit selectors. Warehouse changes clear obsolete line locations. |
| Stocktaking | Warehouse-owned locations, product and batch selectors for targeted/extended scope. Authorized reporting supplies session discovery links alongside audit/known-ID lookup. |
| Inventory/reports | Product, location, batch and category selectors where the corresponding grants/scope exist; quantities and identifiers remain exact. |
| Audit | Authorized actor lookup and type-specific document lookup for the existing order/receipt/issue/transfer/adjustment collections. |
| Administration | Existing fixed role/permission matrices and warehouse assignment picker reuse current grants, exact values, search and bounded warehouse discovery. |

Native selector options show names/codes and retain exact IDs as their values, including values above JavaScript's safe-integer range. Saved references absent from an active result page remain explicit current-reference options; they are not silently replaced. New inactive warehouse assignment remains prohibited, while retained inactive assignments preserve evidence.

Fallbacks remain when the user lacks the required lookup grant or selected warehouse context. There is no stocktaking collection/general-edit API, no global reservation or source-line discovery API, and no general administration-audit API. A known stocktaking session, forensic ledger source/line/posting key, or unavailable recipient reference can therefore still require an exact ID or existing authorized detail/report/audit link. No endpoint or authority was invented. A minimal future stocktaking discovery contract would require separate owner approval; it was not implemented.

## Verification and evidence

The production-build audit renders all 23 module routes at 1440×900, 1280×800, 768×1024 and 375×812: **92 module/viewport checks**, plus login and two account screens at each size. It checks a main heading, absence of error alerts, bounded requests and no root horizontal overflow. These use deterministic synthetic data to isolate layout. The production selector test verifies debouncing, pagination, exact int64 selection, keyboard Tab/Escape, unsaved-change confirmation, four dialog widths and permission-revocation cleanup. Real populated business workflows were verified separately against disposable V42.

Representative screenshots were visually inspected: before/after dashboard, mobile login and mobile document editor, with desktop captures for all modules. Evidence lives in ignored `backend/logs/phase1211/` and `backend/logs/task12-phase1211-edge.json`. Charts retain exact expandable data, labels and count-only scaling. A production-CSP browser case verifies the chart legend and module loading without inline-style exceptions.

No root-page overflow was observed in the audited sizes. This is a browser/keyboard and visual audit, not a certification or live screen-reader study. Warehouse operations remain desktop-first. Broad expert forensic references and cross-request report snapshot differences remain documented limits.

## Phase 12.12 superseding acceptance

This Phase 12.11 record remains historical. See [final acceptance](TASK12_FINAL_ACCEPTANCE_REPORT.md) for the current production candidate, newly executed frontend/live checks, final measurements, preservation and remaining launch gates. Phase 12.12 evidence uses a separate phase1212 namespace and does not replace these accepted artifacts.

