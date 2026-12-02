# Inventory business rules

Phase 6.0 defines the domain contract for the Inventory Core Engine in the existing modular monolith. The persistence assessment is in the implementation report. Transaction and authorization rules apply to later implementations.

## Quantity and identity

- A balance is identified by warehouse, owned location, product and optional batch. The numeric balance ID identifies that row for dependent records. PostgreSQL treats two null batches as equal for coordinate uniqueness. A tracked product requires a batch belonging to that product. An untracked product uses null.
- Physical quantity is `quantity_on_hand` and reserved quantity is `quantity_reserved`. Available quantity is derived as physical minus reserved. Require physical ≥ reserved ≥ 0. Do not clamp invalid values or edit availability independently.
- Persist in the product's base unit. New additions, issues and reservations take positive magnitudes. An ordinary issue reduces physical by at most available quantity. A reservation-backed issue reduces both physical and reserved by the authorized reserved amount inside posting.
- Phase 6.1 availability groups matching visible rows by product and warehouse before pagination. Location and batch filters narrow the contributing balances. An existing zero balance can yield a zero group. A group without matching balances is absent. Quantities of different products or units have no common total by default. [Inventory balance and availability API](API_INVENTORY_BALANCE.md)

## Eligibility and batch handling

| Operation | Required behavior |
| --- | --- |
| Add physical stock or create an allocation | Require active, undeleted warehouse and owned active, undeleted location, active undeleted product, eligible base unit, matching batch and applicable valid conversion and partner. |
| Ordinary issue | Validate the same ownership and operational scope, source document and sufficient available quantity. Expiry and product exceptions require an approved workflow. |
| Resolve existing commitments or remove restricted stock | Preserve a path for controlled release, correction, return or removal without granting new allocation eligibility. Approve exact eligibility, grants and review rules before exposing it. |
| Read current inventory | Apply active warehouse scope. Preserve existing stock on inactive products and locations and expired batches within that scope. Available quantity is arithmetic and each future allocation checks operational eligibility separately. |
| Read history | Preserve historical identity and visibility for inactive products and locations within permitted warehouses. Access to history in inactive warehouses requires an explicit approved policy. |

The database enforces product ownership, required expiry for expiry-tracked products and manufacture on or before expiry when both dates exist. Internal registration keeps exact case, whitespace and punctuation under product-local uniqueness. It rejects blank codes, control characters and codes over 100 characters. Manufacturing date is optional, and incoming dates use years 0001–9999. V25 protects the ID, owner, batch number and both dates from changes after creation. Foreign keys protect referenced rows from deletion. Corrections require a separately approved workflow. The domain comparison accepts an explicit business date and reports no date, before date, on date or after date. The business timezone, operational expiry boundary, near-expiry window and allowed removal/return operations remain open. Expiry does not change stock, reservations or value. [Batch metadata API](API_BATCH_MANAGEMENT.md)

Use the existing conversion rules with a product-specific definition taking precedence over a global definition, even when the specific definition is retired. Require approved global pairs, active units and direct, reciprocal or identity conversion. Preserve original quantity, entered and base unit identities, definition identity and version where applicable, factor, direction and canonical quantity for historical postings. Barcode lookup identifies a product. Packaging-unit barcode association remains deferred.

## Reservation transitions

The existing status constraint admits `ACTIVE`, `RELEASED`, `FULFILLED` and `EXPIRED`. Phase 6.4 supports whole-reservation transitions using the existing model. Partial transitions, automatic and manual expiration, and consumption of legacy timed reservations are deferred.

| Transition | Effect |
| --- | --- |
| Create → ACTIVE | Validate source sales-order item and balance coordinate. Require enough available quantity and increase reserved by the reservation quantity. |
| ACTIVE → RELEASED | Validate current source eligibility and authorization, decrease reserved once, and retain the original quantity and row. |
| ACTIVE → EXPIRED | Reserved for an approved future expiry workflow. A due timestamp alone changes no quantity or status. |
| ACTIVE → FULFILLED | An authorized issue for the same source and coordinate decreases physical and reserved, appends its ledger entry and updates valuation atomically. |

Terminal states have no outgoing transitions. The retained quantity is the original commitment. Remaining quantity equals that number while ACTIVE and zero after a terminal transition. A confirmed sales-order line can reserve only within both availability and the line quantity less active and fulfilled reservations. Release can resolve commitments on inactive products or locations within an authorized active warehouse and can use a cancelled source. Creation and consumption reject dated batches pending operational expiry rules. Read-only reconciliation compares stored reserved quantity to the sum of ACTIVE reservations, including due rows. Mutations reject mismatches and perform no repairs.

Phase 6.4 acceptance passed. Isolated PostgreSQL exercised creation, full release, full consumption, replay and quantity reconciliation. Authenticated V27 run `P64-1A3C069C32C3` verified persistent reads and unchanged inventory fingerprints. Operational batch expiry boundaries and near-expiry rules still require approval. [Phase 6.4 acceptance evidence](TASK6_IMPLEMENTATION_REPORT.md)

## Ledger, errors and audit

`stock_movements` is the append-only ledger. RECEIPT and TRANSFER_IN are positive, ISSUE and TRANSFER_OUT negative and ADJUSTMENT nonzero with direction determined by sign. A supported movement requires a verified document and line, stable posting identity, authenticated actor, canonical quantity and applicable historical cost. Preserve foreign-key references and completed source documents. Corrections require approved compensating postings. A current-master rename or conversion edit must never rewrite the recorded facts of a posting.

Phase 6.3 supports confirmed receipt and ordinary unreserved issue lines through the internal writer. Date-bearing batches require an approved operational expiry policy before a new posting. Receipts use strictly positive base-unit cost. Issues use the warehouse valuation pool and leave reserved quantity unchanged. [Posting integration contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

Phase 6.5 reads one row per economic movement in active warehouse scope. Inactive product and location references remain visible in that scope. A reservation-backed issue contributes its signed physical quantity once. Legacy conversion fields stay unknown when evidence is absent. [Stock movement API](API_STOCK_MOVEMENT.md)

Use the existing error envelope and business exception mapping. Reject invalid input, cross-scope requests, insufficient available stock, stale workflow state and conflicting retries without committing business effects. Audit successful changes in the same transaction with actor, source and affected identities. Control or omit sensitive cost data in audit payloads.

Acceptance requires isolated PostgreSQL coverage of null and tracked coordinates, quantity limits, inactive masters, batch dates and immutability, terminal reservation races, reconciliation, conversion history and immutable ledger evidence.

Phase 6.7 verified that receipt and full reservation consumption serialize against the shared warehouse/product pool, and that replay repeats neither the stock effect nor the audit. [Inventory audit](INVENTORY_SECURITY_CONCURRENCY_AUDIT.md)

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).
