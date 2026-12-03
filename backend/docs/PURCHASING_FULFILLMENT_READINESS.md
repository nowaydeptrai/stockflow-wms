# Phase 7.5 fulfillment and reconciliation readiness

Phase 7.4 passed. This is a design for the existing Phase 7.5 scope in task7.md. Implementation awaits separate authorization.

## Current API coverage and remaining gap

| Existing API | Available evidence | Remaining gap |
| --- | --- | --- |
| PO list and detail | Current PO lifecycle, stable order lines, frozen ordered base quantities | Current committed received and outstanding totals per line, derived fulfillment and completeness |
| Goods Receipt list and detail | PO filter, current receipt lifecycle, source line IDs, canonical quantities and snapshots | Independently verified posting trace and discrepancy explanation |
| POST receipt posting and replay | Original result, movement references and posting-time PO fulfillment under applicable grants | Current fulfillment as later receipts commit. Replay remains historical |
| Inventory reads | Scoped movement and valuation views | Complete per-PO document-to-evidence reconciliation with missing and mismatched facts shown |

Recommend one new GET /api/v1/purchase-orders/{id}/fulfillment, as anticipated by the foundation design. It provides per-line totals, lifecycle and derived fulfillment, evidence completeness, and a bounded trace of verified receipt movements and inconsistencies where authorized. An optional exact receiptId narrows trace details for this PO only and never narrows the PO totals. Reuse existing PO and receipt detail routes for document metadata. Add no competing fulfillment or reporting tables and no additional endpoint unless implementation demonstrates a distinct requirement.

## Authoritative calculation and snapshot

Use one read-only PostgreSQL REPEATABLE READ transaction per response. Resolve effective permissions and apply active warehouse scope in SQL before aggregate, pagination or trace lookup. Use the same snapshot for order lines, linked receipts, immutable operation rows, moves and evidence. Each later trace page has its own committed snapshot. Keep ordering stable by source line ID, then receipt and movement ID.

Extract and reuse the Phase 7.4 posted-evidence admission and aggregate rules currently used by GoodsReceiptStore.posted(order, true) and the posting fulfillment calculation. Preserve the posting guard. Return diagnostics for incomplete history in the read model. Sum only each independently verified completed source line once. Compare frozen ordered base quantity with verified received base quantity and compute outstanding by subtraction. For a complete consistent result, derive UNRECEIVED, PARTIAL or FULL and show PO lifecycle alongside it. Check that COMPLETED agrees with exact fulfillment of every line. Flag negative, excessive or incomplete totals and omit authoritative outstanding/classification when the evidence cannot support them. A verified subtotal may be exposed with its completeness flag. Exclude drafts, unposted cancelled receipts, failed operations and duplicate replay. A stray movement on any unposted receipt is a discrepancy and contributes zero. Never repair or fabricate records.

Check V31 operation/version, complete movement-reference membership and canonical source tuple against V4. Check owner, product, warehouse, location, batch, signed base quantity and immutable key. Match V26 original quantity/unit, base unit, definition/version, direction, factor, currency and signed value with the frozen receipt and movement. Identify missing, extra and mismatched references independently of the original replay result. That original result describes fulfillment at posting time. Later fulfillment can differ legitimately. Unsupported legacy history remains unresolved pending independent adoption under P10.

For an authorized financial projection, aggregate the immutable V26 value deltas exactly at ledger precision by approved currency. Compare each applied value with the immutable movement cost and frozen approved receipt quantity/cost. Report missing or mismatched financial evidence rather than estimate it. Current warehouse/product pools include unrelated operations and do not determine the historical contribution of a receipt. Existing Inventory reconciliation remains the separate authority for pool and opening balance verification.

## Access and verification

Require PURCHASE_ORDER_READ and active scoped warehouse for the PO totals. Require GOODS_RECEIPT_READ for linked receipt trace, including receipt IDs and counts. Require INVENTORY_READ plus existing source visibility for movement details. Require PURCHASE_COST_READ for purchasing value and cost details. Preserve INVENTORY_COST_READ when exposing any separately authorized Inventory valuation data. No new grants or financial filters. Return generic incomplete evidence status when the caller lacks trace visibility. Confirm the response shape, trace bounds and financial/error projections before implementing. No new unresolved accounting policy is needed for the approved scope.

Test multiple receipts and splits, partial and exact fulfillment, failed and unposted exclusion, replay deduplication, unmatched and inconsistent history, stable snapshot during a concurrent commit, scope and financial redaction with populated isolated PostgreSQL, and reconciliation against actual immutable quantity and value evidence. Preserve the 245 existing tests. Phase 7.6 and later remain separately gated.

Phase 7.5 implements the scoped fulfillment endpoint using the shared posting evidence query and no additional schema. [Actual read contract](API_PURCHASE_FULFILLMENT.md)
