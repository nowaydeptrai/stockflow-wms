# Task 5 Postman scenarios

The 64 requests exercise the routes in the order below. Each request specifies its expected HTTP status. Successful responses also check contract fields where later verification depends on them.

| Folder | Expected evidence |
| --- | --- |
| 00 | Health returns 200 and UP. |
| 01 | Administrator login and identity return 200. The identity has the expected administrative grants. |
| 02–03 | Warehouse and owned location creation return 201. Reads, paginated searches and updates return 200. Two warehouses accept the same canonical location code. |
| 04–05 | Resolve existing roles, create and authenticate fixture users, assign warehouse A, verify manager visibility and allow a scoped edit. |
| 06–08 | Read-only writes return 403, cross-scope reads and writes return 404, wrong-owner access returns 404, and ownership overposting returns 400. |
| 09 | Canonical duplicates and stale writes return 409. |
| 10 | Status changes and administrative reads return 200. The dormant scope is concealed with 404 and inactive-parent writes conflict with 409. Independent child status survives warehouse reactivation. |
| 11 | Assignment and role revocation affect the existing bearer. Scoped totals drop to zero, detail returns 404 on loss of scope, and loss of the required grant returns 403. The unaffected viewer retains access. |
| 12 | Assignment cleanup, account deactivation, fixture retirement and logout return 200. Each revoked bearer returns 401 and final health is UP. |

The local environment, templated request JSON, variable references and script syntax passed static validation. Postman and Newman execution is pending. PostgreSQL audit and row-preservation checks belong to the PowerShell verifier. Automated PostgreSQL tests cover dependency and concurrency fixtures independently.
