# Inventory valuation policy

## Phase 6.3 authority

The approved inventory currency is configurable through `stockflow.inventory.currency` and defaults to VND. The first committed valuation pins the single currency in `inventory_valuation_currency`. Foreign keys enforce that currency for every pool and posting snapshot. A different configuration is rejected for new writes. Foreign exchange and multi-currency valuation require a separate design. V26 stores one `inventory_valuations` row per warehouse/product. Its 12-decimal inventory value is authoritative, the six-decimal quantity reconciles to the sum of physical balances, and the current average is derived. The existing balance average is a coordinate snapshot only. The pool rejects an inconsistent quantity or currency and starts at zero only when there is no positive opening stock. Opening stock with no reliable valuation requires reconciliation.

For a receipt the authorized source line supplies a strictly positive six-decimal cost per base unit. Multiply the final six-decimal canonical quantity by this cost exactly and add the 12-decimal value to the pool. For partial ordinary issues, calculate pool value × canonical issued quantity ÷ pool quantity directly with BigDecimal and round HALF_UP at 12 decimals. Subtract the resulting amount. For full depletion, consume the exact remaining value and derive zero average from zero quantity and value. The next receipt establishes a fresh average.

The immutable movement stores the applied cost per base unit at six decimals. Issue snapshots use the pre-issue average rounded HALF_UP. The immutable evidence stores the exact signed 12-decimal applied value delta. Neither the rounded movement cost nor the coordinate snapshot feeds later valuation. Physical quantities, value, ledger, evidence and audit commit together. Unsupported precision or overflow rejects the transaction. Reservations and reservation releases have no valuation effect.

Operational expiry, zero-cost receipts, FX, adjustments, returns, transfers and reversals remain deferred.

Phase 6.4 leaves authoritative valuation, movement history and physical stock unchanged for reservation creation and release. Full reservation consumption reuses the existing issue valuation against the current pool and commits it with the terminal reservation state. Reservation creation establishes no cost basis.

Phase 6.5 reconciles quantities and reads quantity-only history. Phase 6.6 adds a separate scoped valuation list and internal reconciliation using `INVENTORY_READ` and `INVENTORY_COST_READ`. Reconciliation sums exact signed 12-decimal historical evidence and compares opening plus movements with the authoritative pool. Six-decimal historical unit costs remain independent of later valuation changes. Missing openings, missing movement evidence and missing pools remain incomplete. A positive issue whose proportional value rounds to zero records a zero value delta and carries the residual in the pool. [Inventory valuation API](API_INVENTORY_VALUATION.md)

Phase 6.3 acceptance passed. Isolated PostgreSQL verified moving weighted average, exact depletion, immutable historical costs, replay and rollback. Persistent V26 run `P63-CA5E44B31573` verified that authenticated inventory reads retain their quantity and metadata contracts and reject financial selectors. The three V26 tables remained empty, all seven inventory fingerprints matched and final health was HTTP 200 UP. The absolute sanitized log is `C:/Users/PC/Desktop/stockflow-wms/backend/logs/task6-phase63-P63-CA5E44B31573.log`. [Implementation report](TASK6_IMPLEMENTATION_REPORT.md)

## Foundation assessment

V24 stores `stock_balances.average_unit_cost` per warehouse/location/product/batch coordinate and `stock_movements.unit_cost` on immutable ledger entries. Purchase-order and receipt/issue lines also carry unit cost, and sales-order lines carry unit price. Product reference cost and sale price are catalog attributes. There is no warehouse/SKU valuation record, persisted warehouse-level quantity or extended inventory value. Warehouse physical quantity is the sum of location/batch balances for that product. Existing balance cost cannot establish an authoritative warehouse average or serialize concurrent receipts.

## Precision

| Measure | Contract |
| --- | --- |
| Persisted stock/line quantity and unit cost | Existing `numeric(20,6)`, maximum absolute magnitude 99,999,999,999,999.999999. Movement quantity may be signed. Cost must be nonnegative. |
| Conversion factor | Existing `numeric(24,12)`, positive. Preserve the exact stored factor and direction. |
| Canonical quantity | BigDecimal. Apply six-decimal HALF_UP once at the existing conversion boundary. Reject positive input rounded to zero and values outside range. Use one canonical quantity throughout the transaction. |
| Intermediate value | BigDecimal, exact multiplication and addition/subtraction; a product of two maximum `numeric(20,6)` operands can need 28 integer and 12 fractional digits. Aggregate sums may need more integer digits. Avoid prematurely narrowing to the balance column type. |
| Pool quantity and extended value | `numeric(26,6)` and `numeric(40,12)`. Partial issue value uses HALF_UP once at scale 12. The ledger snapshot uses HALF_UP at scale 6. |

Reject overflow before persistence, including after normalization. The pool carries the residual until the next issue or exact full depletion. The immutable extended delta reconciles the movement even when multiplying its rounded unit cost by quantity gives a different number.

Before the first writer ships, reconcile any opening balances, establish the authoritative value and secure financial projections with warehouse scope and `INVENTORY_COST_READ`. Test first/subsequent receipts, issues, full depletion, fractional and large values, multiple coordinates, independent warehouses, same-warehouse relocation, concurrent costing, redaction and rollback in isolated PostgreSQL. Do not reconstruct an opening cost from mutable catalog prices or assume incomplete history is an opening ledger.

Phase 6.6 acceptance passed. Populated costing and reservation cases ran in isolated PostgreSQL. Authenticated persistent run `P66-95F0A810E685` confirmed protected valuation reads on an empty inventory and preserved all eight inventory fingerprints. [Phase 6.6 acceptance](TASK6_IMPLEMENTATION_REPORT.md#phase-66-inventory-valuation-and-costing)

Phase 6.7 verified that reservation consumption waiting behind a receipt uses the new committed pool and retains exactly one immutable applied issue value after replay. [Inventory audit](INVENTORY_SECURITY_CONCURRENCY_AUDIT.md)

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).
