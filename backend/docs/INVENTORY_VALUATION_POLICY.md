# Inventory valuation policy

## Current persistence and proposed authority

V24 stores `stock_balances.average_unit_cost` per warehouse/location/product/batch coordinate and `stock_movements.unit_cost` on immutable ledger entries. Purchase-order and receipt/issue lines also carry unit cost, and sales-order lines carry unit price. Product reference cost and sale price are catalog attributes. There is no warehouse/SKU valuation record, persisted warehouse-level quantity or extended inventory value. Warehouse physical quantity is the sum of location/batch balances for that product. Existing balance cost cannot establish an authoritative warehouse average or serialize concurrent receipts.

Use one valuation state per warehouse and product ID, the stable identity of the SKU. Create it transactionally under ordered valuation coordination, including when there are no balances. Its authoritative value basis must be explicit. Prefer carrying warehouse inventory value and deriving the average from that value and physical quantity, subject to approval of monetary precision and residual handling. If quantity is also persisted for efficient costing, it is a controlled projection reconciled to the sum of balance quantities. Use the existing balance average only as a snapshot and keep it out of authoritative costing and aggregation. Snapshot the applied per-base-unit cost on the ledger and applicable financial document lines.

## Supported costing rules

- For an ordinary receipt, let Q be current physical warehouse quantity, V current authoritative value and q positive incoming base-unit quantity. Add approved incoming value to V and divide by Q + q to derive the new moving average. Validate the cost basis from the approved source document.
- An ordinary issue uses the applicable pre-issue warehouse average. Apply the issued quantity times that average to valuation and preserve the applied cost on the movement. Establish how an authoritative value delta and the six-decimal unit cost snapshot reconcile before enabling the writer.
- Reservations change neither physical quantity nor valuation. A location move within the same warehouse has zero net change in warehouse quantity and value. Different warehouses have independent valuation pools.
- Decide cross-warehouse transfer cost, returns, positive and negative adjustment costing and compensating reversal treatment before those commands are enabled. Also approve acquisition-cost components, currency, zero incoming cost eligibility, zero-stock value and average behavior, and how a subsequent receipt restarts cost calculation. Never divide by zero.

## Precision

| Measure | Contract |
| --- | --- |
| Persisted stock/line quantity and unit cost | Existing `numeric(20,6)`, maximum absolute magnitude 99,999,999,999,999.999999. Movement quantity may be signed. Cost must be nonnegative. |
| Conversion factor | Existing `numeric(24,12)`, positive. Preserve the exact stored factor and direction. |
| Canonical quantity | BigDecimal. Apply six-decimal HALF_UP once at the existing conversion boundary. Reject positive input rounded to zero and values outside range. Use one canonical quantity throughout the transaction. |
| Intermediate value | BigDecimal, exact multiplication and addition/subtraction; a product of two maximum `numeric(20,6)` operands can need 28 integer and 12 fractional digits. Aggregate sums may need more integer digits. Avoid prematurely narrowing to the balance column type. |
| Average and extended monetary value | Six decimals for existing unit-cost storage. Final cost rounding mode, value scale, currency and conversion of extended amounts are unresolved. Choose explicit division precision/rounding and a persistence boundary before implementing valuation. |

Reject overflow before writes, including after normalization, rather than rely on database coercion. Quantities have an established HALF_UP rule. A monetary rounding rule requires approval. Evaluate repeated receipt/issue cycles and a final depletion to decide where residuals are carried and reconciled. Multiplying the rounded historical unit-cost snapshot by quantity can differ from the actual value delta. If exact financial replay is required, the posting persistence must retain sufficient value evidence.

Before the first writer ships, reconcile any opening balances, establish the authoritative value and secure financial projections with warehouse scope and `INVENTORY_COST_READ`. Test first/subsequent receipts, issues, full depletion, fractional and large values, multiple coordinates, independent warehouses, same-warehouse relocation, concurrent costing, redaction and rollback in isolated PostgreSQL. Do not reconstruct an opening cost from mutable catalog prices or assume incomplete history is an opening ledger.
