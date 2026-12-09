# Phase 12.11 frontend security and recovery audit

No unresolved critical security or posting-integrity defect was found in the reviewed frontend. Backend business rules, JWT/cookie/CSRF/session architecture, migrations and current authorization remain unchanged. Tests distinguish synthetic browser behavior, authenticated disposable V42 evidence and the inherited 441 accepted backend regressions.

## Findings by severity

| Severity | Finding | Disposition |
| --- | --- | --- |
| High integrity/availability risk | Tab-only posting identities could disappear after an unknown outcome | Four posting families now persist and verify minimal identities before sending, with current-authority checks, explicit review and per-account/document Web Locks. |
| Medium | Reservation release bypassed an existing confirmation | Routed through the existing whole-reservation confirmation dialog. |
| Medium availability limit | Reservation/correction replay bodies can contain quantity or financial cost and cannot safely be reconstructed after closure | No payload is persisted. An account/document-bound durable UUID guard blocks a replacement operation after closure; authoritative operational reconciliation is required. In-memory exact recovery remains available before closure. |
| Low | Chart legend inline style conflicts with the existing production CSP | Replaced with fixed solid-color CSS classes; verified under the existing restrictive policy without weakening it. |
| Low | Prototype-named report URL selection could reach an invalid projection | Changed the report allowlist check to own-property membership. |
| Low | Repeated reference searches and administrative draft loss | Debounce/cancellation/in-flight sharing and explicit unsaved-change protection added. |
| Informational | Known dependency advisories | `npm audit --json` reports zero known vulnerabilities. Production dependency inventory was captured; no dependency upgrade, install, override or warning-threshold change was needed. |

## Posting recovery threat model

The origin's browser storage is untrusted metadata, never a source of authentication or authorization. Four supported families are goods receipts, goods issues, stock transfers and stock adjustments. Each record contains only schema, account ID, family, document ID, original version, original UUID and one/two owning warehouse IDs. Keys are origin- and account/family/document-bound. No names, notes, quantities, costs, financial results, passwords, bearer/refresh tokens, CSRF proofs or preselection credentials are stored. Parsing rejects invalid/out-of-range IDs, invalid UUID/version, extra fields and substituted record contexts.

Before the first POST, the record is written and read back while holding a Web Lock for that account/family/document. Other tabs cannot dispatch a second concurrent operation. A fresh /auth/me projection and fresh document read recheck identity, effective permissions, active warehouse ownership and current document state. A changed authorization context refreshes/clears the session projection and requires review. A newly started posting must still match the displayed optimistic version and CONFIRMED status. Replay uses the original version even if the document has since completed. The server remains authoritative for idempotency, maker-checker, linked count freshness, reservations and economic effects.

Reload, forced closure and browser restart restore metadata only. They send no POST automatically. The operator must reopen an authorized document and confirm recovery after reviewing its current evidence. The response must identify the same operation UUID and COMPLETED result before the matching record is removed. A timeout, lost response, denial, stale conflict or unverifiable result retains the identity; no replacement UUID is generated automatically. Storage/locking failure or corrupt metadata blocks new posting. Cross-tab storage notifications update the local view. Account switching and revocation unmount sensitive results but deliberately retain unresolved metadata for the original account; otherwise logout would destroy recovery.

There is no automatic expiry or pruning of unresolved records. Clearing site data, private-browser teardown, changing origins, profile loss or manual tampering can still destroy/corrupt metadata. Backend reconciliation and explicit operator review are required before another attempt in those cases. No browser mechanism can protect against same-origin arbitrary script execution or physical profile access; the application keeps its restrictive CSP, text rendering and server authority. A deployment/database replacement under the same origin requires an explicit operational reconciliation of pending identities; metadata does not identify a restored database instance. Task 13 infrastructure/operational policy is not implemented here.

## Other idempotent commands

Reservation allocation/release and stocktaking correction/replacement retain exact replay bodies only in memory. Their durable guard stores only a UUID in an account/group/document-namespaced key. A matching in-memory replay can finish and clear it. A definitive first-attempt validation/authorization rejection can clear a newly created guard; a previously uncertain operation stays guarded. After reload/closure, the client cannot invent the missing quantity, cost, coordinate intent or proof. New affected operations stay blocked and the UI directs the operator to authoritative reservations/fulfillment or count investigation/linked adjustment evidence and operational support. The current APIs expose no general by-operation status/recovery endpoint, so no unsupported clear/replay endpoint or unsafe self-service reset is added. This is a documented medium availability limitation, not permission to retry with a new key.

## Preserved controls and verification

- Access tokens remain in memory; refresh cookies remain Secure, HttpOnly, host-only and SameSite=Strict. Browser adapter CSRF and cross-tab session rotation are unchanged.
- API transport still excludes browser cookies on business calls, binds session generation, rejects unsafe paths, uses no-store and never automatically retries writes.
- Roles, warehouse scope, financial and blind-count decoders remain current and permission-aware. Obsolete reads abort; route/session remounts discard protected state. Lookup sharing is per Session, concurrent-only and removed on settlement, with no reporting cache or stored DTOs.
- No HTML injection, eval, credential logging or business credential storage was introduced. Text/identifiers use React escaping. CSV bytes, fixed filenames, size checks and session-generation rejection are preserved.
- Seventeen targeted/accepted Edge cases cover exact posting replay for all four families, actual forced closure/browser restart, concurrent tabs, account isolation, permission/cache revocation, unknown reservation guard after reload, session rotation/logout, financial/blind redaction, accessible selectors, all module viewports and restrictive-CSP lazy loading.
- Disposable V42 workflows cover real purchasing replay after reload/closure, issuing/reservations, transfers/adjustments, stocktaking/corrections/audit, all reporting/CSV variants and all 14 administration routes. Password reset invalidates access and refresh sessions; same-token permission/warehouse revocation, protected ADMIN and last-active-administrator rules retain backend authority. Administrative audit payloads are checked without exposing credentials.

Evidence: `task12-phase1211-edge.json`, `task12-phase1211-reservation-guard.json`, `task12-phase1211-reports.json`, `task12-phase1211-administration.json`, dependency audit/inventory and preservation files under ignored `backend/logs/`. Real verification families are revoked and disposable resources removed; persistent data is never used for mutation scenarios.

A separately approved minimal backend follow-up could expose current-authority, account/document/UUID-bound read-only operation status and existing effect linkage, plus scoped stocktaking discovery. An absent operation alone must not authorize a replacement while an earlier request can still commit. Such contracts need separate concurrency/security design and owner approval; none was added in Phase 12.11.

## Phase 12.12 superseding acceptance

This Phase 12.11 record remains historical. See [final acceptance](TASK12_FINAL_ACCEPTANCE_REPORT.md) for the current production candidate, newly executed frontend/live checks, final measurements, preservation and remaining launch gates. Phase 12.12 evidence uses a separate phase1212 namespace and does not replace these accepted artifacts.

