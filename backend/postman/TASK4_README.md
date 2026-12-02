# Task 4 Postman verification

Import StockFlow-Task4.postman_collection.json and StockFlow-Task4-Local.postman_environment.json. Run the folders in order against the local StockFlow backend. Set the password for the existing administrator as a local secret value in the Postman environment. Keep persistence of runner variable changes disabled, and clear the secret value after verification. Keep the environment origin exactly http://127.0.0.1:8080.

The runner initializes a new fixture prefix and captures IDs and versions from successful mutations. It checks 99 requests in 14 folders and includes successful requests for all 38 catalog routes. It creates one temporary viewer account to check access restrictions. Requests use the active collection session and logout revokes the administrator and viewer verification sessions. The final folder deactivates the run's fixtures in dependency order.

Review the runner results before exporting anything. A failed request can prevent dependent cleanup from running with a valid ID or version. Keep the runner going through the cleanup folder and inspect remaining fixtures using the run prefix. The PowerShell verifier is the authoritative integrated workflow for secure prompted authentication, fallback cleanup and PostgreSQL evidence.

From the repository root:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-task4-live.ps1
```

The collection and template were statically checked for JSON structure, script syntax, request variables, ordering and endpoint coverage. Newman was unavailable in the development environment.
