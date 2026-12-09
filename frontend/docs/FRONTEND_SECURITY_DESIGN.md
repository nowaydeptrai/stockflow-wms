# Browser security design

## Deployed contract

The browser uses the same HTTPS origin for the SPA and API. The dedicated /api/v1/auth/browser adapter shares the existing login, rate limit, rotation, replay detection, session revocation and password-change services. Original bearer API and Postman contracts remain available. Access tokens stay in tab memory and authorization is verified on every protected backend request. The /me projection uses current roles, permissions and warehouse access. [Authentication API](../../backend/docs/API_AUTHENTICATION.md) · [Authorization matrix](../../backend/docs/AUTHORIZATION_MATRIX.md).

The browser obtains CSRF proof from GET /csrf with same-origin Fetch Metadata. The server returns an opaque nonce and a matching 10-minute HttpOnly cookie. Every browser auth POST checks the exact configured HTTPS Origin, Sec-Fetch-Site, and equality of the cookie and custom header. Ambiguous or repeated credential/proof headers are rejected. The refresh cookie is host-only, Secure, HttpOnly and SameSite=Strict, with path /api/v1/auth/browser and remaining absolute family lifetime for Max-Age. The CSRF cookie uses the same scope and attributes. Browser auth responses use no-store. Business routes receive bearer headers without browser cookies. Session and CSRF credentials are excluded from storage, URLs, diagnostics and analytics.

Current-session logout can revoke an unexpired family by cookie even when the access bearer expired. It also handles a rotated predecessor left by an ambiguous response. Logout-all and password change require bearer and current refresh cookie to identify the same session family. They revoke the account's sessions. Browser sign-in replaces and revokes the preceding browser family if applicable. Existing refresh replay checks and revocation remain authoritative.

## Browser support and shared-session behavior

Support secure contexts in browsers with Web Locks, Fetch Metadata, AbortSignal.any/timeout, and same-origin storage access. The implementation uses the installed Edge channel for browser verification. Browsers lacking Web Locks or required origin storage fail closed. Independent per-tab refresh and storage-based locking have race windows and are excluded. BroadcastChannel was evaluated for notification, but is unnecessary here. Storage events wake peers while a synchronized read of the current marker guards network work.

Per tab, only one refresh promise runs. The same named origin Web Lock serializes login, refresh, current/all-session logout and password changes across tabs. Each waiting tab sends the current browser cookie after acquiring the lock. Rotation does not broadcast or share access, refresh, or CSRF credentials. Session coordination stores an opaque random boundary marker and a transient pending flag when a cookie-changing request runs. Those markers carry no credential, identity or permission. Phase 12.11 separately stores only minimal account/document/version/UUID/warehouse recovery metadata; see the Phase 12.11 security audit. On login, logout and ambiguous outcomes, a marker change invalidates peer access and aborts requests. Even if a tab closes while holding the lock, a subsequent tab observes the pending flag and blocks automatic refresh. Recovery requires explicit sign-out or sign-in, including after an uncertain refresh response.

The client performs at most one authenticated GET retry after a successful renewal and never automatically repeats writes. It aborts obsolete protected requests and invalidates registered sensitive caches on account or permission changes, logout and revocation. Account identity refreshes on focus and after a 403. Existing business caches will register their cleanup with the session store when introduced. A failed logout hides sensitive data immediately, leaves restoration blocked and gives the operator a retry action.

## Deployment and operational limits

Allow only the configured exact HTTPS browser origin and no credentialed cross-origin browser auth. Preserve browser Origin and Fetch Metadata headers through the ingress. Use one browser auth origin per host because browser cookies are shared across ports, while Web Locks are scoped to the origin. Serve production behind trusted TLS and HSTS with the private API behind the same reverse proxy. nginx supplies CSP, frame restriction, nosniff and a same-origin referrer policy. The authentication rate limiter uses the address seen by the backend. Multiple users can share a proxy rate bucket until the deployment configures trusted client-address forwarding. Avoid untrusted content or subdomains sharing the application's cookie domain. XSS can still act as the current authorized user while it executes. Clearing origin storage outside the app removes recovery markers and can require fresh authentication if replay detection triggers. Server grant checks are authoritative while tabs are suspended or offline.

After a session change, protected JSON and downloaded CSV need no-store behavior, no service worker caching and safe filenames. The authenticated report download workflow and its tests are scheduled for Phase 12.9. See [development setup](../../backend/docs/DEVELOPMENT_SETUP.md#phase-121-local-browser-development) for the HTTPS proxy and local verification.


## Phase 12.2 authorization foundation

The session store still owns identity, renewal, sign-out and grant refresh. Menu visibility and direct route checks consume current effective grants. The warehouse selector intersects active API results with the current assignments. Global access still depends on the server's active result set. Authorization changes discard selection and abort obsolete discovery and scope work. No warehouse IDs are persisted, and no financial projection is requested by the shell. Future features must enforce their documented scope and field permissions at each endpoint.

## Phase 12.3 catalog data handling

The catalog route uses effective company-wide grants independently of the warehouse selector. Product reference cost requires INVENTORY_COST_READ for display and PRODUCT_COST_UPDATE for input. Catalog sales price requires PRODUCT_PRICE_READ for display and PRODUCT_PRICE_UPDATE for input. The decoder drops fields outside current visibility. Blank write-only prices are omitted and do not overwrite stored amounts. Barcode lookup displays identification only. Partner contacts stay in their authorized views and forms.

Read cancellation and route remounts discard results on grant or account change. No catalog payload is stored in browser storage. Stale-version and ambiguous write failures require review before retry. Field validation and status-specific error messages avoid including contact values, prices, credentials or server internals.

### Catalog integration verification

Run ./frontend/scripts/verify-catalog-isolated.ps1 from PowerShell with Node 24, Docker, the development JWT keys and installed frontend dependencies. The runner binds a disposable PostgreSQL database to a dynamically allocated loopback port and starts a separate backend on 18083 and Edge test server on 5175. It checks the isolated connection, revokes its verification session and removes the test database and fixtures. The default backend on 8080 retains the persistent database.

Development Vite and the nginx gateway terminate the browser leg before proxying to HTTP. For bearer APIs they normalize an Origin that exactly matches the HTTPS request host, including the HTTP/2 authority in Vite. Foreign Origin values remain subject to backend CORS. The dedicated browser auth subtree retains the original Origin and Fetch Metadata for CSRF enforcement.

## Phase 12.4 inventory visibility

The valuation route checks both financial and quantity grants before requesting data. Quantity and movement decoders drop monetary fields. Warehouse selection and identity changes remount inventory results, removing old projections. Read-only history has no edit/posting action. Lifecycle mutations carry the original version and require explicit operator confirmation.

## Phase 12.5 purchasing command safety

Financial response decoding recursively removes purchasing currency, prices, unit costs, posting values and financial objects without PURCHASE_COST_READ. Purchase price writes remain independently gated. Document writes carry exact optimistic versions. The posting transport never performs an automatic mutation retry. Explicit recovery reuses the original version and UUID even after the document becomes completed. An unresolved operation blocks in-app navigation and warns before unload. A forced tab close still loses this in-memory intent and requires authoritative review before another command.

Lifecycle errors and uncertain outcomes never update inventory optimistically. A confirmed response is required before displaying a posting result. Warehouse changes and permission revocation discard the old workspace and its protected projections.

## Phase 12.6 outbound authorization

Commercial sales fields require SALES_PRICE_READ. Historical issueCost requires GOODS_ISSUE_READ, INVENTORY_READ and INVENTORY_COST_READ. The decoder applies these gates independently and strips handoff credentials from printable facts. Issue detail and posting results remain operational. Sales price never supplies inventory cost.

Preselection credentials exist only in transient component or form memory. The panel clears issued credentials after expiry or session/scope unmount. Recipient inputs use password controls and no token is stored in URL or browser storage. Redemption and live issuer/recipient checks stay authoritative on the backend. Whole reservation release and posting use explicit operation UUIDs and safe recovery.

Forced tab closure can discard an unresolved operation identity. The operator must review authoritative document, fulfillment and inventory evidence before another posting intent. Cross-module durable operation recovery is tracked for Phase 12.11. No automatic retry chooses a new key after an uncertain result.

## Phase 12.7 approval and posting controls

Creator and submitter identities disable same-actor approval, including administrators. Backend checks remain authoritative. Positive adjustment input, replacement/removal and lifecycle authority use STOCK_ADJUSTMENT_COST_WRITE as documented. Decrease requests omit positiveUnitCost entirely.

Posting intents are bound to their family path, document ID, UUID and original version. The shared recovery component prevents concurrent clicks, retains unknown outcomes and waits for committed operation evidence. Permission or warehouse changes remove old projections. Inventory pages refetch on navigation and confirmed commands refresh document and reconciliation revisions. Forced tab closure still requires authoritative review, with durable recovery tracked for Phase 12.11.

## Phase 12.8 blind counting and audit

Blind count decoding recursively drops expectedQuantity, reviewedVariance and variance before application state, even if an unexpected response includes them. The explicit expected toggle is available only with STOCKTAKING_REVIEW; both detail and investigation requests otherwise send showExpected=false. Counts never request financial projections. Review is disabled for the creator and known counting actors; the server checks every prior opening/observing actor, even administrators. A stale marker, expired observation window or conflict requires reload/recount rather than rebasing.

Correction intents retain UUID, route, original version and authorized cost for exact replay. Unknown outcomes block navigation and warn on unload. Forced tab closure remains the Phase 12.11 recovery limitation. Linked count correction lines are immutable; stale evidence is rechecked by the server before economic writes. Audit uses a metadata allowlist (event, timestamp, actor, action, entity identity and trusted warehouse identities) and never renders raw payloads, contact information or financial values. Backend owner/scope filtering precedes audit pagination. Reads are aborted and projections discarded on identity, grant or scope changes.

## Phase 12.10 administration safeguards

Administrative DTO decoders allowlist account/role/permission/assignment fields and drop all unexpected credential material. No password/hash/refresh token is rendered. Initial/reset credentials are transient, UTF-8 bounded, cleared from source forms before confirmation and excluded from summaries and persistent storage. Confirmation is required for creation, renaming, status, reset, unlock and complete assignment replacements. Writes use the existing no-retry client and a synchronous duplicate guard; the API has no administrative optimistic version fields.

Current effective grants and role/warehouse state key each administration workspace. Confirmed changes refetch authoritative details and /auth/me. Obsolete reads abort and sensitive projections are removed on authoritative identity/permission/scope changes. Cross-tab credential/session coordination remains the accepted session foundation. Same-token permission and warehouse changes and password-reset access/refresh invalidation were independently verified against disposable V42. Other-account effective access is not calculated from role unions.

ADMIN permissions, roles held by the actor, self role/warehouse changes and self administrative reset/unlock are guarded in the UI; all server last-admin, current delegation, scope and session checks remain authoritative. Newly selected warehouses must be active. Existing inactive assignments may be retained or removed with their original evidence, independently of the current workspace selector. Administrative audit evidence is verified read-only inside the disposable database; no general administration-audit API is available for a frontend browser. Persistent administrative records are excluded from mutation-based verification.

## Phase 12.11 durable recovery and audit

Four posting families now persist only minimal account-bound operation identity before sending, require explicit review/replay, recheck current authority and document evidence, and coordinate across tabs with Web Locks. No credentials, quantities, financial payloads or preselection proofs are stored. Unresolved records are retained across logout/restart rather than silently expired. Reservation/correction bodies remain in memory; after closure a durable guard blocks new intents until authoritative reconciliation. This supersedes earlier tab-only limitations for receipt, issue, transfer and adjustment posting; it does not promise payload reconstruction for other idempotent commands.

See [frontend security and recovery audit](PHASE1211_SECURITY_AUDIT.md) for the threat model, severity findings, safeguards, evidence and remaining operational limits. The existing CSP is preserved; chart legends now use fixed CSS classes. Current-route/intent-based code warming loads public JavaScript only; protected API requests still wait for the existing authentication and permission gates. No reporting data cache, backend endpoint or Task 13 infrastructure was added.

## Final Phase 12.12 acceptance

The final production-build acceptance adds real six-role/partial-grant, cookie/CSRF, refresh/cross-tab, account isolation and persistent-profile restart tests. Real lost responses commit before being dropped; exact posting replay preserves one economic effect. Reloaded reservation/correction UUID guards block new intent and require operator reconciliation without persisting quantity/cost. See [final acceptance](TASK12_FINAL_ACCEPTANCE_REPORT.md) for current results, medium operational restrictions and Task 13 gates. Earlier phase counts are historical snapshots.

