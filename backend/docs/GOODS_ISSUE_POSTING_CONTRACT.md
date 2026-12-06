# Phase 8.5 Goods Issue posting contract

POST /api/v1/goods-issues/{id}/post accepts exactly one nonzero canonical UUID in Idempotency-Key and a JSON object with one nonnegative signed 64-bit integer version. Invalid inputs return 400. Current GOODS_ISSUE_COMPLETE, SALES_ORDER_READ and INVENTORY_RESERVE plus active warehouse scope are required for posting and replay. First write additionally checks UNIT_READ and PRODUCT_READ. Authenticated results omit sales prices, Inventory cost and valuation, canonical digests and V27 identities.

The operational HTTP 200 result contains operationId, goodsIssueId/status/version, salesOrderId/status/version, movements and per-source-line fulfillment. Movement entries contain issueLineId, salesOrderLineId, movementId and signedBaseQuantity. Fulfillment entries contain salesOrderLineId, orderedBaseQuantity, issuedBaseQuantity and outstandingBaseQuantity. Quantities use historical canonical base units.

## Replay and evidence

V35 adds goods_issue_posting_operations with unique issue ID and unique operation UUID, immutable original JSON result, actor, server timestamp, admitted and posted versions, and fingerprint version and digest. Compute SHA-256 over four UTF-8 fields joined by LF without a trailing LF. The fields are stockflow.goods-issue.post.v1, warehouse ID, Goods Issue ID and expected version. Numeric fields use canonical decimal text. Derive V27 identities using UUIDv5 with the standard DNS namespace and name stockflow-wms.goods-issue-post.v1/{operation UUID}/{issue line ID}. UUID text is lowercase canonical form.

Resolve exact authorized replay before version and first-write checks. Return the committed original response even after later changes to the Sales Order, valuation or master data. A different intent using the same key or a second posting key for an already posted issue returns a generic 409. V27 collision also rolls back the posting. A transaction that rolls back leaves no successful V35 claim on its UUID.

V34 keeps all submitted economic inputs frozen. V35 allows only the live flag to be cleared on confirmed lines and only the expected confirmed-to-completed transition on supported headers. Deferred guards require the final completed trusted document, its V35 row, every consumed reservation, and matching immutable V26 movement and conversion evidence. Trusted movements independently require their line's consumption and the complete document posting. Existing cancellation, legacy issue and handoff evidence behavior is retained.

## Economic posting transaction

Take actor, shared I67-01 unit key, products, customer, batches, warehouse, locations, valuation pools by product, Sales Order and source lines, Goods Issue and lines, balances in canonical coordinate order and reservations by ID. All multi-line locks are acquired before changes. The Inventory engine reuses those locks. A positive legacy stock pool without authoritative valuation fails closed. Warehouse and source locks serialize related writers. The document UUID is checked before and after admission. Its uniqueness is arbitrated by the final V35 insert. Deterministic V27 keys are checked prior to economic effects and arbitrated by the existing operation registry during consumption. Unique-key conflicts roll back the caller transaction.

Verify confirmed state, exact expected version, stable source-line ownership, all live whole claims, each frozen conversion against current rules, and verified remaining demand. A non-null frozen issuedAt strictly later than the server Instant at first-write admission returns 422. The user date is metadata. Existing Inventory timestamps are server generated. Exact replay bypasses this date validation.

Consume each whole claim through StockPostingService.issueReserved. Physical and reserved quantities both decrease by the whole reservation. Inventory applies posting-time moving weighted average from the warehouse/product pool. Partial depletion rounds the authoritative proportional value to 12 decimals HALF_UP. Final depletion removes the exact remaining value. Movement unit cost is a 6-decimal snapshot and V26 retains the authoritative signed delta. Existing currency and numeric safeguards apply.

One writable READ COMMITTED transaction terminates claims, leaves their historical linkage, writes balance, valuation, movement, V26 and V27 evidence, completes the Goods Issue, completes the Sales Order only when all lines are exactly fulfilled, and writes audit plus V35 replay. Unresolved completed legacy history and unverified reserve or posting evidence fail closed. No transaction commits independently. The tested lock schedules cannot establish universal deadlock freedom.

The Phase 8.8 schedule matrix traces V27 and V35 admission through the nested Inventory transaction. It records cancellation-first posting and the distinct receipt-first and issue-first valuation outcomes. [Sales concurrency audit](SALES_CONCURRENCY_TRANSACTION_AUDIT.md)

## Phase 8.6 design for approval

Propose GET /api/v1/sales-orders/{id}/fulfillment with SALES_ORDER_READ and an active warehouse scope. Use one read-only REPEATABLE READ transaction and reconcile the entire document before paging trace data. Per source line expose ordered, verified active reserved, committed issued, outstanding and remaining allocation capacity in historical base units. Exclude failed, cancelled, unposted and replayed effects. Classify missing or unsupported legacy evidence explicitly. Avoid any automated repair.

Propose bounded independently paginated reservation and issue traces with a default of 20, maximum of 100 and stable ID order. Require independent Inventory and Goods Issue read authority for their respective traces. Reconcile issue rows to authoritative movements, V26, V27 and V35 evidence. Keep operational status independent from protected financial discrepancies. Consider historical authorized sales amounts under SALES_PRICE_READ and issue values under INVENTORY_COST_READ with applicable document and Inventory read grants. Gross profit remains outside the proposal pending explicit approval.
