# Goods Receipt API

Base path `/api/v1/goods-receipts`. All routes use the standard ApiResponse envelope and active warehouse scope.

| Method and path | Permission | Body and result |
| --- | --- | --- |
| GET / | GOODS_RECEIPT_READ | Page of scoped receipt headers |
| GET /{id} | GOODS_RECEIPT_READ | Receipt, lines and packaging review disclosure |
| POST / | GOODS_RECEIPT_CREATE | purchaseOrderId, optional receivedAt, note and lines. HTTP 201 with Location and detail |
| PATCH /{id} | GOODS_RECEIPT_UPDATE | version, optional receivedAt, note, clearReceivedAt, clearNote, lines and removeLineIds. HTTP 200 with detail |
| POST /{id}/submit | GOODS_RECEIPT_UPDATE | version and reviewedPackagingLineIds when required. DRAFT to PENDING_APPROVAL |
| POST /{id}/approve | GOODS_RECEIPT_APPROVE | version. PENDING_APPROVAL to CONFIRMED |
| POST /{id}/cancel | GOODS_RECEIPT_UPDATE for DRAFT, GOODS_RECEIPT_APPROVE for pending or confirmed | version and nonblank reason up to 500 characters. Eligible unposted state to CANCELLED |

Creating or replacing lines and submitting uses the catalog resolver's existing UNIT_READ and PRODUCT_READ grants. Supply purchaseOrderLineId, locationId, enteredUnitId, enteredQuantity and batchId where tracked. A PATCH line without id adds a line. Supply the existing id and the same source line to replace its inputs. removeLineIds deletes draft lines from that receipt. Product, supplier, warehouse, currency, cost and conversion facts are server-derived. Blank drafts can be saved. Dated batches can be recorded in drafts with postingBlockedByExpiry, but submission and approval reject an expiry-date posting blocker. Nontracked products use null batch.

Draft detail includes packagingReviewRequired entries with receiptLineId, orderUnitId, orderFactor and orderDirection when the entered unit or effective factor differs. Compare with the line's receipt conversion snapshot. Submit explicitly with the exact disclosed line IDs at the current version. Conversion drift forces a reviewed draft replacement of the affected inputs. Approval checks current operational eligibility and preserves the submitted snapshot. CONFIRMED is an unposted state.

List filters are warehouseId, supplierId, purchaseOrderId, status, exact code, createdFrom inclusive and createdBefore exclusive. Sort by createdAt, code or status in either direction, with ID as a stable tie-breaker. Page starts at zero, defaults to 20 and caps at 100. Active scope and supported receipt ownership apply in SQL before count and pagination. GOODS_RECEIPT_READ plus PURCHASE_COST_READ grants currency and baseUnitCost fields. No financial selectors or overrides are supported.

Malformed fields or selectors return 400, unauthenticated requests 401, denied authority or explicit warehouse scope 403, missing or hidden document or source line 404, stale version, state, drift or outstanding conflicts 409, and invalid business data 422. Each successful edit and transition increments version once. Audit includes source and lifecycle facts without acquisition prices. The separate posting command is described below.

Phase 7.3 passed authenticated persistent verification. The Phase 7.4 posting command uses the approved canonical contract. [Canonical posting contract for approval](GOODS_RECEIPT_POSTING_CONTRACT.md)

## Posting

POST `/api/v1/goods-receipts/{id}/post` requires GOODS_RECEIPT_READ, GOODS_RECEIPT_COMPLETE and active scope. New posting also uses existing UNIT_READ and PRODUCT_READ. Supply exactly one Idempotency-Key UUID header and JSON body with expected integer version. Client-supplied inventory quantities, source IDs, cost and currency are rejected. First posting and identical authorized replay return HTTP 200 with the original posted receipt status, version, operation ID, timestamp and line movement references. PO fulfillment is projected with PURCHASE_ORDER_READ. Currency, unit cost and applied value delta require PURCHASE_COST_READ. Malformed requests return 400, missing/invisible receipt 404, and version, replay identity, conversion drift or outstanding conflicts 409. Unsupported expiry and other ineligible operational data fail closed. [Canonical posting contract](GOODS_RECEIPT_POSTING_CONTRACT.md)

The Idempotency-Key header is permitted for the existing configured CORS origins. Origin validation and credential handling are unchanged.
