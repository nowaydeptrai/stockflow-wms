# Supplier and customer management API

Use a bearer session and the shared API response envelope. Both resources are company-wide.

| Method | Supplier route | Customer route | Supplier grant | Customer grant |
| --- | --- | --- | --- | --- |
| GET | /api/v1/suppliers | /api/v1/customers | SUPPLIER_READ | CUSTOMER_READ |
| GET | /api/v1/suppliers/{id} | /api/v1/customers/{id} | SUPPLIER_READ | CUSTOMER_READ |
| POST | /api/v1/suppliers | /api/v1/customers | SUPPLIER_MANAGE | CUSTOMER_MANAGE |
| PUT | /api/v1/suppliers/{id} | /api/v1/customers/{id} | SUPPLIER_MANAGE | CUSTOMER_MANAGE |
| PATCH | /api/v1/suppliers/{id}/status | /api/v1/customers/{id}/status | SUPPLIER_MANAGE | CUSTOMER_MANAGE |

ADMIN has both read and manage grants. WAREHOUSE_MANAGER and ACCOUNTANT have both read grants by default. Read and manage grants are independent and resolved from current permissions on every request.

## Requests and responses

POST returns 201 with a Location header. Example request:

```json
{"code":" abc-01 ","name":"Example Trading","email":"office@example.test","phone":"+84 90 000 1234","address":"Building A\nFloor 2"}
```

Example response data:

```json
{"id":42,"code":"ABC-01","name":"Example Trading","email":"office@example.test","phone":"+84 90 000 1234","address":"Building A\nFloor 2","status":"ACTIVE","version":0,"createdAt":"2026-12-01T05:30:00Z","updatedAt":"2026-12-01T05:30:00Z"}
```

Codes contain 1 to 60 ASCII letters, digits, periods, underscores or hyphens and start with a letter or digit. The API trims surrounding whitespace and uppercases the code. Codes are immutable and reserved independently per table, including inactive and soft-deleted records. PostgreSQL retains original spelling for legacy records and enforces the normalized reservation with unique expression indexes. V22 stops if legacy canonical values collide.

Names are required and limited to 200 characters. Email, phone and address are optional, trimmed and stored as null when omitted or blank. Email uses Bean Validation syntax limits and a maximum of 254 characters. Phone is text up to 40 characters so leading zeros, international prefixes and punctuation are preserved. Address is limited to 2,000 characters and allows embedded line breaks and tabs. Other ISO controls and malformed Unicode are rejected. Contacts can be shared across partners.

PUT replaces the editable fields and requires the current version. For example, `{"name":"Example Trading Co","phone":"090 000 1234","version":0}` clears email and address. PATCH takes `{"status":"INACTIVE","version":1}` or `{"status":"ACTIVE","version":1}`. Material writes advance the version. Identical requests with the current version return 200 and preserve the version. Stale PUT and PATCH requests and duplicate codes return 409. Invalid input and unknown request fields return 400. Missing authentication returns 401, insufficient permission returns 403, and missing or soft-deleted records return 404.

## Listing and lifecycle

Lists return content, page, size and totalElements. Defaults are status=ACTIVE, page=0, size=20 and sort=id,asc. Maximum size is 100. Use status=INACTIVE or ALL. Search is a case-insensitive literal substring across code, name, email and phone with a maximum term length of 80. Sort permits id, code or name with asc or desc and an ascending ID tie-breaker. Unsupported and repeated parameters return 400. Leading wildcards can scan candidate rows and large datasets have yet to be benchmarked.

Inactive records remain available for administrative and historical display. Deactivation preserves all purchase orders, goods receipts, sales orders and goods issues, including drafts. Future document writers must lock the selected partner row in their transaction, recheck ACTIVE status and deleted_at after locking, and keep the lock through the new assignment. Those services must define treatment of existing drafts when approving or posting. Historical documents that require stable display or billing information should snapshot the applicable code, name, contact details and addresses. Editing today's contact information affects the master record.

Each edit and status change serializes on the affected row and uses the JPA version. Independent rows and partner types can be changed concurrently. Creation, field updates and lifecycle changes commit with append-only audit events. Events include actor, resource ID, code, name, status, version, contact-presence flags and changed field names. Raw contact values are omitted from the audit.

## Live verification

From the repository root run:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\archive\task4\verify-phase45-live.ps1
```

The script checks the loopback backend and local V22 database before prompting for the existing administrator password. It validates status and response fields, audits and cleanup. Dedicated fixture accounts and partner records are deactivated, temporary fixture roles are removed, and verification sessions are revoked. Sanitized results go to backend/logs.
