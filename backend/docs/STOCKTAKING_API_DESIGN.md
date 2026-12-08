# Stocktaking API — Phase 10.1

All paths are relative to `/api/v1/stocktaking-sessions`. All operations require current authentication, STOCKTAKING_READ and active warehouse scope.

| Method and path | Additional grant | Input and success |
|---|---|---|
| POST collection | STOCKTAKING_REVIEW | Warehouse ID, FULL or TARGETED mode, and coordinates for TARGETED. HTTP 201 with session and Location. |
| GET /{id} | STOCKTAKING_REVIEW only for showExpected=true | Optional showExpected (default false), after coordinate ID (default 0), limit (default 50, max 100). HTTP 200 with session and coordinates ordered by ID. Use the last ID as the next cursor. |
| POST /{id}/coordinates | STOCKTAKING_REVIEW | Exact version, coordinate, and mandatory scope reason. HTTP 200 with updated session. |
| POST /{id}/coordinates/{coordinateId}/open | STOCKTAKING_ENTRY | Exact version. HTTP 200 with updated session. |
| POST /{id}/coordinates/{coordinateId}/observe | STOCKTAKING_ENTRY | Exact version, nonnegative numeric base quantity (14 integer digits and six fractional digits), and nonblank evidence reference of up to 200 characters. HTTP 200 with updated session. |

Coordinates contain locationId, productId, and nullable batchId. Document and coordinate IDs are positive integers. JSON identifiers and versions require integral numeric tokens. Unknown and duplicate fields are rejected. An expired or stale observation, duplicate or ineligible extension, and stale version return HTTP 409. Missing grants and an unauthorized create warehouse return 403. Anonymous or revoked sessions return 401. A missing session or a session outside active warehouse scope returns 404.

Line statuses are UNCOUNTED, OPEN, OBSERVED, EXPIRED, and STALE. Observed zero is numeric zero. Expected quantity is omitted from blind responses. No financial fields are returned. Each write increments the session version once after creation at version zero. Separate page requests can observe different commits.

## Phase 10.2 — Review, recount, and correction

| Method and path | Additional authority | Evidence and result |
|---|---|---|
| POST /{id}/coordinates/{coordinateId}/review | STOCKTAKING_REVIEW and independent reviewer | Exact version. Returns signed base-unit variance and updated session version. |
| POST /{id}/coordinates/{coordinateId}/recount | STOCKTAKING_REVIEW | Exact version and reason. Creates a new attempt and returns updated session. |
| POST /{id}/coordinates/{coordinateId}/correction | STOCKTAKING_REVIEW, STOCK_ADJUSTMENT_READ, STOCK_ADJUSTMENT_CREATE | Exact version and Idempotency-Key. An increase also requires explicit positiveUnitCost and ADMIN cost-write authority. |
| POST /{id}/coordinates/{coordinateId}/replace-correction | Correction authority and STOCKTAKING_CORRECTION_REPLACE | Same input. Requires a cancelled correction with current reviewed evidence. |
| POST /{id}/complete | STOCKTAKING_REVIEW | Exact version. Closes a complete reviewed session. |
| POST /{id}/cancel | STOCKTAKING_REVIEW | Exact version and reason. Closes a session with no active or posted correction. |

All six return HTTP 200 on success. Exact correction replays return the same operation ID, coordinate ID, draft ID, adjustment line ID, and session version with current authority and scope. Conflicting keys return generic HTTP 409. Cost is omitted from correction receipts. Omit positiveUnitCost for decreases. The latest attempt appears in the session detail. Expected quantity and reviewed variance require the explicit reviewer projection.

Count-generated adjustment lines are immutable, including while the adjustment is DRAFT. Use the existing adjustment lifecycle to cancel an incorrect draft. Stale evidence returns HTTP 409 and requires recount. Attempts to consume reserved stock retain the existing posting error contract.

## Phase 10.3 investigation

`GET /api/v1/stocktaking-sessions/{id}/investigation` uses current STOCKTAKING_READ and active warehouse scope. An unknown or hidden session returns HTTP 404. Attempts carry visible predecessor IDs, count actors, observation quantities, and review metadata. Include expected quantities and variance with `showExpected=true` and STOCKTAKING_REVIEW.

The optional corrections section requires STOCK_ADJUSTMENT_READ. It preserves chronological lineage via the operation and replaced-operation IDs, includes authorized adjustment and line references, and shows adjustment cancellation metadata. INVENTORY_READ enables links to existing adjustment reconciliation and filtered Inventory movements. Financial fields are excluded. A contradictory foreign link can change the evidence outcome. Its document and line IDs, operation IDs, and cursor are excluded. Closure actor and timestamp are present for completed or cancelled counts.

Observation and correction outcomes separately report VERIFIED, INSUFFICIENT_EVIDENCE, or DISCREPANCY. Contradictions take precedence across the entire authorized session, independent of pagination. Historical superseded attempts with no observation or review retain their own insufficient status. Incomplete superseded or intentionally cancelled observations do not make the current coverage incomplete. Correction verification covers count-to-adjustment provenance. The existing reconciliation route continues to assess posting and economic evidence.

Each section takes up to `limit` records, default 50 and maximum 100. Pass the returned `nextAfterId` as `afterAttempt`, or `nextAfterAdjustmentId` as `afterCorrection`, to advance the corresponding section. IDs are ascending. Correction cursors require correction read authority. Unknown, repeated, and malformed parameters are rejected. The response uses one read-only REPEATABLE READ snapshot and leaves all evidence intact.

## Task 10 integrated verification

The Task 10 suite exercises a Goods Receipt, blind count, intervening receipt, recount, reviewed correction, adjustment posting and exact replay, and final inventory and investigation reads on isolated PostgreSQL. The persistent-safe collection separately exercises all 13 Task 10 routes. See the [Task 10 final acceptance report](TASK10_FINAL_ACCEPTANCE_REPORT.md).
