# Frontend architecture

Target v0.12.0 is a desktop-first SPA served on the same origin as Spring Boot's /api/v1 via the existing Vite or nginx proxy. Use client-side routing, lazy feature routes and native fetch. nginx keeps SPA fallback for frontend URLs and returns upstream API errors directly.

## Stack decision

The implemented stack uses React/React DOM 19, TypeScript 6, Vite 8, React Router 7 and lossless-json 4.3.4. The lockfile records exact resolved versions. Node 24 is required by package engines and the frontend Dockerfile. Vitest and installed Microsoft Edge through Playwright provide verification.

Native fetch, controlled forms, native tables and controls, local CSS tokens and accessible SVG charts implement the frontend. TanStack Query/Table, Tailwind, shadcn/ui, React Hook Form, Zod and Recharts were planning options and were not adopted. Lazy feature modules and public-code prewarming reduce the entry bundle; active editors retain their component identity. Only pending identical reads are shared: settled business data is not cached across identities. Session-generation cancellation and unmounting clear sensitive state. Exact numeric codecs preserve int64 identifiers and decimal tokens. The release candidate is private version 0.12.0-rc.1; see the final acceptance report for executed evidence and operational limits.

## Ownership and boundaries

```text
src/
  app/                entry, providers, route tree, shell, scope and route policies
  features/
    auth/             session lifecycle and account actions
    catalog/          products, categories, units, conversions, barcodes, partners
    warehouses/       warehouses and locations
    inventory/        balances, batch metadata, movements, valuation
    purchasing/       purchase orders, fulfillment and receiving
    sales/            orders, allocation, fulfillment and issuing
    operations/       transfers, adjustments and reconciliation
    stocktaking/      blind counts, review, corrections and investigation
    audit/            scoped audit panels
    reporting/        dashboard, report views and downloads
    administration/   users, roles and assignments
  shared/
    api/              transport, envelope and errors, decimal/int64 codecs
    ui/               reusable primitives and operational components
    lib/              formatting and routing utilities
    styles/           tokens, typography and base styles
  test/               shared fixtures and request mocks
e2e/                  Playwright journeys and isolated configuration
```

Dependency flow is app → feature public exports → shared. Feature folders use api, model and ui as needed. Feature-to-feature interactions compose via app routes, public typed IDs and links. Shared code has no feature imports. Use kebab-case filenames, PascalCase components and DTO types, camelCase functions, stable route and query key factories. Collocate tests with behavior. Shared transport owns headers, cancellation, envelopes, download and auth recovery hooks. Domain adapters own wire DTOs, schema and page parsing. Wrap controllers and acceptance fixtures into small contract tests; confirm shape and omission semantics using Postman examples.

- Router owns URL filters, page/sort and user-selected warehouse. App resolves selection against current session scope and active warehouse options. Revalidate deep links and clear incompatible query filters on scope change. Support authorized implicit lists and verify both scopes for transfers.
- Session state owns memory-only access token, identity, expiry and authorization generation. Query owns cached server facts, scoped to session/principal generation, normalized warehouse and all projection/filter inputs. Drop sensitive caches when scope or grants change, cancel obsolete requests and ignore responses from superseded generations.
- Component state owns open panels and focus. React Hook Form owns unsaved drafts. Confirm navigation away from dirty forms. Keep warehouse, version and document identity bound to the draft. Show field errors from allowlisted server codes and preserve valid input after conflicts.
- Use TanStack Table manual pagination, sorting and filtering. Standard collections use zero-based page/size and server total. Reports use cursor/limit, reset cursor on filter changes and enable next only when returned. Keep blind/reviewer and financial/nonfinancial views independently keyed.
- Route policy drives navigation and action affordances from effective grants, scope and document state. Protected URLs distinguish loading, denied and missing according to API results. Offer the first eligible landing route. Financial controls and links require independent authority. Backend enforces every decision and may return redacted fields.
- Normalize API errors by HTTP status plus safe code. Handle 400 field issues, 401 session recovery, 403 grant refresh, scoped 404, 409 stale state or idempotency conflict, 422 business rejection, 429 backoff, 413 export bounds and 503 retry affordance. Use route error boundaries, labeled inline messages and focus recovery. Retry bounded transient reads only.
- Keep exact quantities as decimal text or exact decimal values, int64 IDs and versions as lossless strings internally and emit exact numeric tokens when required. Avoid Number arithmetic for quantities and VND. Show contract-specific scale and retain original conversion snapshots, including historical units. Display omitted, zero and unsupported evidence distinctly.
- Mutation responses drive state after success. Invalidate only affected query families including related order, inventory and report views. Preserve versions and use the same idempotency key and payload for approved exact replays. On uncertain posting outcomes, recover through the specific replay or detail contract. Display maker/checker roles, reasons and immutable posted data.

Use the [API matrix](FRONTEND_API_COVERAGE.md) for route-to-screen policy, the [security design](FRONTEND_SECURITY_DESIGN.md) for session transport and the [UI/UX design](FRONTEND_UI_UX_DESIGN.md) for components. Test codecs and validation with Vitest, permission and query behavior against mocked contracts, and accessible browser journeys with Playwright on an isolated test environment. Reuse accepted backend regression evidence and exercise integration changes selectively.

## Phase 12.1 implementation

The Phase 12.1 frontend uses React Router 7 for the sign-in and account security routes. AuthProvider exposes the session store through useSyncExternalStore. RequireAccess accepts an optional effective permission and warehouse ID. Full navigation, business routes and TanStack Query remain Phase 12.2 or later.

The shared client uses native fetch, same-origin relative routes, per-request cancellation, a deadline and a session generation. Routing changes and scope/permission changes invalidate registered sensitive caches and cancel obsolete work. Read recovery is limited to one authenticated GET after renewal. Writes return errors to the caller and never retry automatically. Idempotency keys and optimistic versions can be passed explicitly. Lossless JSON preserves numeric tokens, including large IDs and trailing decimal places. Domain decoders validate wire shapes and can convert fields into display or form types without Number coercion.

Node 24.23.0 was used for compatibility verification. Use npm ci with the lockfile. Commands are npm run dev, npm run typecheck, npm run lint, npm test, npm run test:e2e and npm run build. Vite serves HTTPS on localhost:5173 and proxies /api to the loopback backend. Development uses a local self-signed certificate and production requires a trusted TLS ingress. Node 24 is also the Docker build target.


## Phase 12.2 workspace

Authenticated routes render Workspace beneath RequireAccess. Sign-in redirects to /workspace. The account screen and password change are nested in the workspace shell. A single navigation registry governs all module links and direct route guards. The shell composes a collapsible rail, mobile disclosure, account actions, breadcrumbs, and a content outlet.

WarehouseProvider requests active pages only for an eligible WAREHOUSE_READ principal. It preserves exact IDs, checks assignments, and retains selection in memory. Access changes remount the provider, and explicit scope changes cancel previously scoped work. Future feature queries use the provider's generation, selected scope, revision, and resource key with its AbortSignal. Phase 12.2 has no business query cache to purge.

## Phase 12.3 catalog

The existing navigation policy mounts a company-wide catalog feature for Categories, Units, Products, Barcodes, Suppliers and Customers. Units also hosts conversion list, detail, editing and preview. The shell stays mounted. Reference pickers search authorized server pages. Conversion and barcode contexts link from product detail.

The data router supports blocking navigation while a catalog modal has unsaved changes. Each read is keyed by the exact request path, revision and retry generation within the active principal's workspace. Reads cancel on path, session or grant change. Mutations invalidate the active catalog views and preserve the server's original optimistic version. No response cache is shared across principals or persisted. The route's read permission and each write or visibility permission are applied independently.

## Phase 12.4 warehouse and inventory

Warehouse management reuses versioned form controls. Location paths bind the immutable warehouse owner. Inventory decoders allowlist quantity, batch, ledger and valuation projections. Their reads use the selected warehouse and scope revision, abort on identity changes and discard results after a scope switch. Administrative inactive-warehouse navigation stays separate from operational active selection.

## Phase 12.5 purchasing and receiving

PurchasingWorkspace uses the active warehouse provider and existing typed transport. Purchase orders and receipts keep line IDs on PATCH, with explicit removals and frozen snapshot disclosure. Successful save clears the unsaved guard before navigating to server-created identity. Fulfillment reads use server evidence rather than client quantity totals. Each view drops results on warehouse or account remount. Catalog, inventory and valuation views refetch on navigation, so confirmed posting is followed by current server reads rather than optimistic balance edits.

Posting retains the original receipt ID, version and UUID in component memory and supports explicit exact replay after an uncertain response. Navigation and unload guards keep the unresolved operation available in the tab.

## Phase 12.6 outbound workspace

SalesPage mounts sales orders or goods issues under the existing active-warehouse shell. Sales orders reuse the exact document editor, customer reference selector and catalog conversion preview. Stable PATCH line IDs preserve the historical commercial basis. Goods issues use a claim editor with transient recipient-bound credentials and whole-reservation entered quantities.

The allocation panel uses the order-owned reservation collection and an explicit inventory balance ID. Create/release intents retain their UUID for explicit recovery and prevent duplicate clicks. Preselection is allocator-only. Staff prepare claims with the credential supplied by an authorized allocator and gain no reservation discovery capability. Sales fulfillment uses independently authorized reservation and issue trace cursors.

The common Posting component handles both inbound and outbound contracts, retains the original UUID/version, blocks navigation while unresolved and renders only a confirmed operation result. Confirmed mutations invalidate document/fulfillment revisions. Inventory and valuation views refetch from the backend on navigation.

## Phase 12.7 transfer and adjustment workspaces

OperationsPage composes the existing active warehouse shell, exact document transport, reusable editor controls and shared posting recovery component. Both families retain stable line IDs, original optimistic versions and immutable warehouse headers. Transfer lists expose source and destination filters. Details require both active warehouse identities in the authorized selector set. Adjustments keep direction separate from positive quantity magnitude.

The editor uses catalog reference search and authoritative conversion preview. Priced increases require STOCK_ADJUSTMENT_COST_WRITE. Unchanged line snapshots are retained and replacement lines send the complete supported input. Reconciliation uses bounded movement cursors while preserving document-wide evidence.

## Phase 12.8 stocktaking and operational audit

StocktakingPage uses the existing active warehouse shell, exact API transport and document controls. The backend provides no stocktaking collection GET, PATCH or arbitrary lifecycle submission route. Known session IDs and authorized operational-audit events provide discovery; scope extension is the supported edit. FULL derives persisted coordinates, while TARGETED takes exact location/product/nullable batch coordinates. Neither mode fabricates balances.

Count sheets use the backend coordinate cursor and snapshotted base unit. Explicit zero and missing observations are separate. Opening starts the server-owned five-minute same-counter window; observation, independent review, recount, correction generation and closure always carry the current session version. Reviewer opt-in is explicit and false by default. Protected expected and variance fields are removed recursively by the decoder before blind response state. Investigation has separate attempt and correction cursors and preserves authoritative evidence outcomes.

Correction generation and replacement retain route, original version, UUID and optional authorized cost in memory for exact recovery. No automatic adjustment posting occurs. Linked drafts open Phase 12.7 adjustment workflows; count-derived lines are disabled in the editor, and backend provenance/freshness guards remain authoritative. Commands refresh count and investigation revisions. Other document, audit and inventory modules fetch fresh data on navigation and session/scope changes cancel prior requests and remount protected projections.

AuditPage sends server-side actor/action/entity/warehouse/date filters and descending cursors. Its decoder allowlists only trusted event metadata. It renders no raw audit payload and offers related supported document routes. No audit mutation is provided.

## Phase 12.11 implementation refinement

Feature pages use route-level dynamic imports with Suspense and a safe explicit reload boundary. Requested-route and authorized navigation intent can warm public component code while identity restoration proceeds, without fetching business data. A mounted route freezes its selected component constructors so later code warming cannot replace an active editor. Shared native selectors use 250 ms debouncing, 20-row server pages, cancellation and concurrent-only per-Session GET sharing; settled DTOs are not cached.

Posting recovery is a separate minimal metadata service under shared/recovery. Four posting families retain only exact account/document/warehouse/version/UUID identifiers. Other idempotent operations whose payloads cannot be safely persisted use a durable reconciliation guard. Existing feature decoders and backend authorization remain authoritative. [UI audit](PHASE1211_UI_UX_AUDIT.md) · [security/recovery audit](PHASE1211_SECURITY_AUDIT.md) · [performance audit](PHASE1211_PERFORMANCE_AUDIT.md).
