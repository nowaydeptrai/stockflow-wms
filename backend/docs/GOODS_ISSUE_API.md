# Goods Issue management API

Phase 8.4 manages linked outbound documents and whole-reservation claims. Every route requires authentication and current active warehouse scope. The source must be a supported confirmed Sales Order. Customer, warehouse, source line, product, location, batch and whole quantity come from the server. No standalone issue or posting route is available in Phase 8.4.

| Method and path | Grants | Request and success |
| --- | --- | --- |
| GET /api/v1/goods-issues | GOODS_ISSUE_READ | Optional warehouseId, salesOrderId, customerId, status, exact code, createdFrom (inclusive), createdBefore (exclusive), page, size and sort. HTTP 200. |
| GET /api/v1/goods-issues/{id} | GOODS_ISSUE_READ | HTTP 200 detail. |
| POST /api/v1/goods-issues | GOODS_ISSUE_CREATE | salesOrderId, optional issuedAt, note and lines. Each line has credential, enteredUnitId and enteredQuantity. HTTP 201 with Location and detail. |
| PATCH /api/v1/goods-issues/{id} | GOODS_ISSUE_UPDATE | version, optional issuedAt, note, clearIssuedAt, clearNote, lines and removeLineIds. An existing line edit uses id, enteredUnitId and enteredQuantity. A new or replacement allocation requires credential. HTTP 200 detail. |
| POST /api/v1/goods-issues/{id}/submit | GOODS_ISSUE_UPDATE, UNIT_READ, PRODUCT_READ | version and reviewedPackagingLineIds matching the disclosed set. HTTP 200 detail. |
| POST /api/v1/goods-issues/{id}/approve | GOODS_ISSUE_APPROVE | version. HTTP 200 detail. |
| POST /api/v1/goods-issues/{id}/cancel | GOODS_ISSUE_UPDATE for DRAFT, GOODS_ISSUE_APPROVE for PENDING_APPROVAL or CONFIRMED | version and nonblank reason up to 500 characters. HTTP 200 detail. |
| POST /api/v1/sales-orders/{orderId}/reservations/{reservationId}/preselection | SALES_ORDER_READ, INVENTORY_RESERVE | recipientUserId. HTTP 200 with credential, expiresAt, salesOrderLineId, productId, locationId, nullable batchId and baseQuantity. |

List returns content, page, size and totalElements. Scope applies before filtering and counting. Defaults are page 0, size 20 and createdAt,desc. Maximum size is 100. Supported sorts are createdAt, code and status, each ascending or descending, with ID as the stable tie-breaker. Explicit out-of-scope warehouse filters return 403. Hidden and missing documents both return 404. Empty active scope returns an empty page.

Detail returns issue, lines and packagingReviewRequired (issue line IDs). Header fields are id, code, status, warehouseId, salesOrderId, customerId, issuedAt, note, version, createdAt, updatedAt and trustedClaims. Line fields are id, salesOrderLineId, productId, locationId, batchId, baseQuantity, reservationId, liveClaim and conversion. A conversion has enteredUnitId, baseUnitId, enteredQuantity, baseQuantity, conversionId, conversionVersion, factor and direction. Legacy rows may have null source, claim and snapshot fields and are read-only. Responses omit sales prices and costs. The legacy cost column uses a zero compatibility placeholder on new issue lines until a future authorized posting workflow provides its own immutable valuation evidence. Draft and lifecycle responses use the same operational projection.

400 covers invalid parameters, bodies and versions. Version accepts an exact nonnegative signed 64-bit integer. 401 covers invalid authentication. 403 covers missing authority and explicitly denied scope. 404 covers hidden or missing resources and invalid handoff credentials. 409 covers stale versions, lifecycle, conversion drift, claim collisions and consumed handoffs. 422 covers operational eligibility and document structure. Drafts allow up to 200 lines and submission requires at least one. Entered quantities have six fractional places with the standard HALF_UP conversion rules and must normalize to the entire reserved quantity.

## Allocator handoff

The allocator selects one known eligible reservation and one active recipient who currently has GI create or update authority and warehouse access. Redemption requires the recipient's authenticated user ID, the actual create or update grant and current scope. The issuer's session, security version, allocator grants and scope are checked again. A GI preparer can redeem without INVENTORY_RESERVE. Neither handoff nor issue preparation can change an Inventory reservation.

Send the credential only in the JSON line field over HTTPS. Keep it in transient frontend memory and out of URLs, storage, telemetry and request/response logs. The response has Cache-Control no-store. The signed RS256 credential uses the existing key pair, with a separate purpose, type and audience from access JWTs. It binds recipient, issuer session, order, warehouse, reservation, source line, balance, product, location, batch and quantity. Its strict 15-minute expiry governs redemption. Established claims have their own document lifecycle.

One successful redemption consumes the credential, including after later draft removal or issue cancellation. A failed transaction leaves it unused. The existing append-only audit table stores the random redemption ID under a unique partial index. It holds no signed credential. A fresh handoff is required to claim a relinquished reservation again.

The Phase 8.7 audit verifies token-purpose separation, live claim exclusivity, durable redemption and current warehouse and permission checks. Exact integer binding applies to recipient, source, unit and line IDs, including IDs in request arrays. Decimal numeric tokens return 400 before lookup. [Credential and route evidence](SALES_SECURITY_AUTHORIZATION_AUDIT.md)

Stock backed by date-bearing batches remains ineligible for new claims under the existing Inventory operational expiry restriction. Historical records remain readable within scope.

Phase 8.5 introduces authorized whole-reservation Goods Issue posting with transactional V35 document replay. The posting contract specifies existing permissions, Inventory lock coordination and evidence boundaries. [Goods Issue posting contract](GOODS_ISSUE_POSTING_CONTRACT.md)
