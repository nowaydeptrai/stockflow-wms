# Sales fulfillment and reconciliation API

GET /api/v1/sales-orders/{id}/fulfillment returns the standard success envelope. The order ID is positive. SALES_ORDER_READ and current active scope over the stored warehouse are required. Missing, unsupported or invisible orders return 404. Missing authentication returns 401 and missing route or requested trace authority returns 403. Invalid, repeated or unsupported parameters return 400.

The payload contains salesOrderId, warehouseId, orderStatus, fulfillmentState, reconciliationStatus and lines sorted by salesOrderLineId. Each line includes productId, baseUnitId, orderedBaseQuantity, activeReservedBaseQuantity, issuedBaseQuantity, outstandingBaseQuantity and remainingAllocationCapacity. Outstanding is ordered minus issued. Capacity is outstanding minus active reserved. Quantities use historical base units and remain independent by Sales Order line. Known negative discrepancies are preserved. Unknown operands produce null.

The read checks completed Goods Issue history against trusted claims, reservations, V27 consumption, movements, V26 conversion evidence and V35 posting records. Replays have no independent economic effects. Operational evidence is VERIFIED, UNSUPPORTED_LEGACY or DISCREPANCY. Fulfillment states are UNISSUED, PARTIALLY_ISSUED, FULFILLED and INDETERMINATE. Financial evidence status is projected independently.

| Trace flag | Cursor | Limit | Additional grants |
| --- | --- | --- | --- |
| reservationTrace | afterReservationId | reservationLimit | INVENTORY_READ and INVENTORY_RESERVE |
| issueTrace | afterIssueLineId | issueLimit | GOODS_ISSUE_READ |

Trace flags default to false. Enabled traces return items and nextAfterId. Cursors are positive exclusive IDs, limits default to 20 and accept 1 through 100. Reservation rows carry reservationId, salesOrderLineId, baseQuantity and reservationStatus. Issue rows carry goodsIssueId, goodsIssueLineId, salesOrderLineId, issueStatus and evidenceStatus. Movement identity additionally requires reservation trace authority. The claimed and unclaimed partition requires both trace authorities. Aggregate calculations cover all target history independently of trace parameters.

SALES_PRICE_READ controls commercial, containing enteredUnitId, enteredQuantity, unitPrice, currency and orderedAmount for frozen terms. Ordered amount uses entered quantity times frozen price. GOODS_ISSUE_READ, INVENTORY_READ and INVENTORY_COST_READ control issueCost, containing currency, historicalIssuedValue and financialEvidenceStatus. Historical issue value negates the sum of verified V26 signed deltas. Unauthorized objects are omitted.

One PostgreSQL read-only REPEATABLE READ transaction covers the scoped lookup, aggregates and trace pages within the request. Each cursor request takes a fresh committed snapshot.

The Phase 8.7 audit exercises independent trace authorities and financial projections in populated PostgreSQL. A caller whose current warehouse assignment or functional grants are revoked must pass a fresh authorization check on any later request, including a cursor request. [Role and route evidence](SALES_SECURITY_AUTHORIZATION_AUDIT.md)

## Phase 8.7 audit plan

Review effective grants and active warehouse enforcement for sales drafts and transitions, reserve and release, preselection, trusted claims, Goods Issue lifecycle, posting and replay, fulfillment and traces. Exercise same-bearer role and warehouse assignment revocation, cross-warehouse lookups, exact version validation, UUID confidentiality and recipient-bound preselection. Compare commercial-only, cost-only and nonfinancial projections, including financial-only discrepancies. Verify denied requests preserve audit integrity and all Task 7 and Inventory fingerprints.

| Audit surface | Planned verification |
| --- | --- |
| Sales Order create, edit and lifecycle | Exercise scoped create and update grants, independent price write, submitted term freeze, exact versions and each lifecycle grant. Compare audit and business data after a denied transition. |
| Allocate and release | Require the existing sales and Inventory grants, current balance ownership and scoped whole-row semantics. Exercise conflicting global V27 UUIDs and dark references across warehouses with equal rejection projections. |
| Preselection and trusted claims | Verify recipient binding, redemption uniqueness, expiry, session revocation, absence of leaked credentials, claim ownership and no reservation mutation from preparation privileges. |
| Goods Issue lifecycle and posting | Verify grants on each lifecycle transition, claim release restrictions, first-write conversion requirements, current replay permission and scoped generic conflicts in the V35 namespace. Compare stored replay and Inventory evidence after denied requests. |
| Fulfillment and both traces | Exercise the base, reservation, issue, sales price and Inventory cost grant combinations. Compare paired operational responses when hidden financial evidence differs. Verify cursor validation and same-bearer access changes. |
| Shared regression | Reuse the Task 7 and Inventory authorization and transaction baselines. Check role, warehouse assignment and session revocation, deny-listed selectors, audit integrity and fingerprint preservation in isolated and persistent evidence. |
