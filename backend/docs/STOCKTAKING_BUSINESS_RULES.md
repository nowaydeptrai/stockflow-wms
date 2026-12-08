# Stocktaking business rules

Phase 10.0 approved D1–D6 and the Task 10 operational completion scope on v0.9.0. Stocktaking records physical evidence in a single active warehouse. A TARGETED session selects 1–200 existing stock coordinates. A FULL session starts with all persisted coordinates of active products and locations, including zero balances. FULL creation rejects positive stock on inactive coordinates. The session scope does not silently expand. REVIEW can add an eligible coordinate with a reason, including verified newly discovered stock without a balance. Batch ownership and tracking are checked. Quantities are entered in the coordinate's snapshotted base unit.

A counter opens each coordinate immediately before counting and submits within five minutes using the same account. Expected on-hand quantity, balance identity, and movement count are captured when the window opens. Uncounted lines have no observation. A count of zero is explicit. A committed change in movement count or balance identity makes the window or saved observation stale, even when physical quantity returns to its prior value. Operators must control physical custody while observing a coordinate and reschedule if goods are in motion. The database records the window and committed posting evidence.

The default projection is blind. REVIEW and explicit expected-quantity selection are required to reveal the snapshot. Count writes and audit commit together. Counting never posts a correction. Phase 10.2 owns variance, independent review, recount, cancellation, completion, and controlled adjustment links. Existing adjustment maker-checker, cost authority, reservation protections, valuation and replay remain authoritative.

Supplier returns, customer returns and posted-document reversal are deferred. Their exclusion from v1.0.0 requires an approved operational exception process. Stock Adjustment cannot substitute for return or reversal document effects.

## Phase 10.2 rules

A FULL or TARGETED session can complete only when each current scoped coordinate has an explicit observation and independent review. Zero observed quantity is valid. Zero variance requires current review evidence and generates no adjustment. Nonzero variance requires a completed linked correction. FULL also rejects completion while a positive balance exists on an omitted coordinate. An empty session cannot complete.

The reviewer must differ from the session creator and all opening or observing actors for that coordinate, including prior attempts. An expired observation window, intervening movement, or changed balance identity requires a fresh attempt. Recount keeps the original observation and review records, creates a new attempt with a reason, and preserves the five-minute window. Cancel any outstanding adjustment through the existing adjustment workflow before recount. A coordinate with a posted correction is closed to recount in that session.

A reviewed nonzero variance creates one adjustment with one base-unit line. The distinct replacement route requires the effective replacement grant and a cancelled previous draft. Links, reviewed amounts, and prior attempts remain durable. The posting path rechecks current count evidence before its first economic write. Replay keeps the accepted behavior of returning only the committed receipt after current authority and scope checks.
