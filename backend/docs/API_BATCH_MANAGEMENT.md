# Batch metadata API

Both routes require an RS256 bearer session and the current effective `BATCH_READ` permission. An active, undeleted warehouse in the caller's current scope must have a balance referencing the batch. Zero balances count as persisted associations. Inactive products and locations or an elapsed expiry date do not hide an otherwise visible record. A batch registered without any qualifying balance is hidden even from global administrators. Counts use the same scope as data.

| Method and route | Parameters | HTTP 200 response |
| --- | --- | --- |
| GET `/api/v1/inventory/batches` | Optional positive `productId`, positive `warehouseId`, exact `batchNumber`, `page`, `size`, `sort` | Page of batch metadata |
| GET `/api/v1/inventory/batches/{id}` | Positive batch ID. No query parameters. | Batch metadata |

The existing `ApiResponse` envelope contains a data object with `id`, `productId`, `batchNumber`, `manufacturedOn` and `expiresOn`. Dates are ISO date strings or null. Pages include `content`, `page`, `size`, `totalElements` and `totalPages`. No quantity, valuation, warehouse identity or audit data is returned.

Use zero-based `page` (default 0) and `size` 1–100 (default 20). Sort accepts `batchNumber,asc|desc` or `expiresOn,asc|desc`, with null dates last and ascending batch ID breaking ties. The default sorts by batch number then ID. Batch number matching preserves case, leading zeros, whitespace in a nonblank identifier, and punctuation. A number is limited to 100 Unicode characters. Blank identifiers and control characters are invalid.

Invalid, unknown or repeated parameters return 400. Missing or invalid bearer returns 401. Missing permission or an explicit warehouse outside active scope returns 403. Hidden and nonexistent batch IDs return the same 404. A well-formed product filter without visible matches yields an empty page. Read operations generate no business-change audit. There are no public batch mutation routes.

Date sorting exposes stored expiration metadata. Expiry range filters, near-expiry windows and claims about allocatability depend on an approved business calendar and expiry boundary. Phase 6.1 arithmetic availability remains physical minus reserved.

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).
