# Operational audit query

`GET /api/v1/operational-audit` returns HTTP 200 with `events` and a nullable `nextBeforeId`. It requires a current bearer session with `AUDIT_READ`, the corresponding entity read grant, and active scope for every owning warehouse. Transfer events require both source and destination scope, including if the caller holds a global warehouse grant. An explicitly selected inactive or unauthorized warehouse returns HTTP 403.

The query supports stocktaking sessions, stock adjustments, stock transfers, purchase orders, goods receipts, sales orders, goods issues, warehouses, and locations. It resolves ownership by canonical entity ID against the corresponding table. Legacy documents with no verifiable warehouse, unknown event types or actions, orphaned or malformed references, and organization-level and authentication events are excluded. Audit JSON is never used to infer scope. Movement and economic evidence remain available through the existing authorized Inventory and reconciliation routes.

| Filter | Contract |
| --- | --- |
| actorId, entityId, warehouseId | Optional canonical positive integer IDs. The warehouse selector can match either end of a transfer within the caller's allowed scope. |
| action, entityType | Optional exact case-sensitive allowlisted values. Example entity types are STOCKTAKING_SESSION and STOCK_TRANSFER. Example actions are STOCKTAKING_REVIEWED and STOCK_TRANSFER_POSTED. |
| from, to | Optional ISO 8601 timestamps with offsets and microsecond precision. The bounds are inclusive and exclusive respectively. When both are supplied, from precedes to. |
| beforeId, limit | Optional exclusive descending audit ID cursor and limit from 1 to 100, default 50. Reuse the returned cursor with the same filters. |

Unknown, duplicate, or malformed filters return HTTP 400. The query applies authorization and owner predicates before the page limit. Results use descending audit ID order and have no total count. Each response uses one read-only REPEATABLE READ snapshot. Separate requests can see later commits. A new event does not shift already returned rows into a later page.

Events contain the audit ID, timestamp, optional actor ID, action, entity type and ID, primary warehouse ID, and destination warehouse ID where applicable. Raw audit payloads, credentials, tokens, contact details, and money are excluded. The query does not write an audit event.
