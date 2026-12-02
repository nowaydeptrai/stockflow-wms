# Run the Task 5 Postman collection

Import the collection and the Local environment from this directory. Select the Local environment and confirm that StockFlow is healthy at `http://127.0.0.1:8080`. Disable automatic redirects for the run. Enter the development administrator password as a local secret value for `admin_password`. Keep the exported environment blank and avoid sharing Runner output or the Postman Console.

Run folders 00 through 12 in order with one iteration and no request data file. Keep environment values available between requests. The login creates the run identifier and generates independent fixture passwords. Successful requests populate tokens, IDs and versions for later requests. The final folder removes assignments, revokes the three verification sessions, deactivates the users, retires locations before warehouses, and checks health.

If interrupted, keep the local run state and identify the fixtures by the recorded `W55P-` run identifier. Verify each recorded ID and code before any cleanup write. Clear the fixture users' warehouse assignments and revoke their verification sessions. Deactivate those users. Read each fixture warehouse and location to obtain current versions. If a fixture parent is already inactive and a child still needs cleanup, reactivate the fixture parent, retire the child, then retire the parent. Logout the administrator session used for this run and verify its old bearer returns 401. Clear the local password and tokens. Use fresh authentication if the original session has expired. Preserve assignments and sessions belonging to unrelated users or runs.

Expected results and the distinction between HTTP assertions and PostgreSQL assertions are in [TASK5_TEST_SCENARIOS.md](TASK5_TEST_SCENARIOS.md).

Run the independent PowerShell verifier from the repository root when PostgreSQL audit and cleanup checks are required.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-task5-live.ps1
```
