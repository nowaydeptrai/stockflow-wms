# Development authentication

For the unpublished Task 12 frontend candidate, see [final acceptance](../../frontend/docs/TASK12_FINAL_ACCEPTANCE_REPORT.md) and [release manifest](../../frontend/docs/TASK12_RELEASE_MANIFEST.md). Existing local environments and keys must be reused. No production infrastructure is installed by this candidate.

Use a currently patched Java 21 distribution, set `JAVA_HOME` to its root and verify it with `& "$env:JAVA_HOME\bin\java.exe" -version`. The development Compose ports publish on `127.0.0.1`. To apply the local-only database binding to a container started with older settings, run `docker compose up -d --no-deps postgres` and retain the existing named volume.

## Start the development backend

Keep the existing PostgreSQL database running. If you use Compose and PostgreSQL is stopped, run `docker compose up -d postgres` from the repository root.

Set `DB_PASSWORD` in the launching shell before starting the host backend. For Compose, supply it in the shell or in the ignored root `.env` file using the [root environment template](../../.env.example). The host launcher reads its shell environment. Use the existing PostgreSQL role password for an initialized volume. A new environment value does not change that role password.

Keep the development RSA pair in `backend/secrets/jwt-private.pem` (PKCS#8) and `backend/secrets/jwt-public.pem` (X.509). If this is a fresh setup without a development pair, follow the [development key setup](TASK3_IMPLEMENTATION_REPORT.md#development-keys-and-startup) using `backend/secrets/` as the key directory. Restrict access to that directory to accounts that need the keys.

From the repository root, run:

```powershell
.\backend\run-dev.ps1
```

The launcher resolves both key paths, sets the JWT environment variables for the application, and starts the `dev` profile at `http://127.0.0.1:8080`. Run the same command after restarting Windows or opening a new VS Code terminal. In a second terminal, check health with `curl.exe -fsS http://127.0.0.1:8080/actuator/health`.

## First administrator

With PostgreSQL running and the development keys in place, run the following from `backend` in Windows PowerShell. Choose a new dedicated username and a password of at least 12 characters and at most 72 UTF-8 bytes. Give the administrator a password distinct from the database password.

```powershell
$env:APP_ADMIN_BOOTSTRAP_ENABLED = 'true'
$env:APP_ADMIN_USERNAME = Read-Host 'Initial administrator username'
$secret = Read-Host 'Initial administrator password' -AsSecureString
$env:APP_ADMIN_PASSWORD = [pscredential]::new('bootstrap', $secret).GetNetworkCredential().Password
try {
    .\run-dev.ps1
} finally {
    Remove-Item Env:APP_ADMIN_BOOTSTRAP_ENABLED,Env:APP_ADMIN_USERNAME,Env:APP_ADMIN_PASSWORD -ErrorAction SilentlyContinue
    Remove-Variable secret -ErrorAction SilentlyContinue
}
```

After verifying the administrator login, restart with bootstrap disabled and remove its secret from deployment configuration. Production uses the same explicit switch with its secret manager. An existing ADMIN account at the configured username is preserved. An existing ordinary account is never promoted. A different username is rejected if an active administrator already exists. Bootstrap and ordinary development provisioning require distinct usernames when both are enabled.

## Ordinary development account

The `dev` profile can create an ordinary, unprivileged account on startup. From `backend`, supply both environment variables and choose a dedicated username. An existing name is left untouched. The app hashes the password before insertion. Production never activates this provisioner.

```powershell
$env:DEV_AUTH_USERNAME = Read-Host 'Dedicated development username'
$env:DEV_AUTH_PASSWORD = Read-Host 'Development password' -MaskInput
try {
    .\run-dev.ps1
} finally {
    Remove-Item Env:DEV_AUTH_PASSWORD -ErrorAction SilentlyContinue
}
```

`-MaskInput` requires PowerShell 7.2 or later. Existing account credentials can be used without enabling provisioning. Avoid printing token responses or saving them in shell history. For a manual check in a second PowerShell terminal, collect the response into variables.

```powershell
$baseUrl = 'http://127.0.0.1:8080'
$user = Read-Host 'Development username'
$password = Read-Host 'Development password' -MaskInput
curl.exe -fsS "$baseUrl/actuator/health"
$session = (Invoke-RestMethod -Method Post -Uri "$baseUrl/api/v1/auth/login" -ContentType 'application/json' -Body (
    @{ username = $user; password = $password } | ConvertTo-Json
)).data
Invoke-RestMethod -Uri "$baseUrl/api/v1/auth/me" -Headers @{ Authorization = "Bearer $($session.accessToken)" }
$rotated = (Invoke-RestMethod -Method Post -Uri "$baseUrl/api/v1/auth/refresh" -ContentType 'application/json' -Body (
    @{ refreshToken = $session.refreshToken } | ConvertTo-Json
)).data
Invoke-RestMethod -Method Post -Uri "$baseUrl/api/v1/auth/logout" -Headers @{ Authorization = "Bearer $($rotated.accessToken)" }
Remove-Variable password,session,rotated
```

From `backend`, run `.\mvnw.cmd clean verify` with Docker available for PostgreSQL Testcontainers. Use an available port if another Java process owns the development port.

## Administrative HTTP example

After signing in with the initial administrator account, keep the login response in a variable and make requests with its bearer credential.

```powershell
$headers = @{ Authorization = "Bearer $($session.accessToken)" }
Invoke-RestMethod -Uri "$baseUrl/api/v1/users?page=0&size=20" -Headers $headers
Invoke-RestMethod -Uri "$baseUrl/api/v1/roles" -Headers $headers
Invoke-RestMethod -Uri "$baseUrl/api/v1/permissions" -Headers $headers
```

Use separate migration and runtime PostgreSQL credentials for production. Restrict network access, keep the database private and leave bootstrap disabled after setup. Keep at least two independently managed administrators and document an audited recovery path for temporary lockouts or exceptional database maintenance.

## Phase 12.1 local browser development

Use the existing PostgreSQL service and the matching ignored root .env. The backend startup script reads only DB_PASSWORD from that file when the process has no value. Explicit shell environment variables take precedence. Supply a single-line literal password, optionally surrounded by a matching pair of quotes. The script does not evaluate dotenv values as shell code. It uses the existing local JWT key files when no key paths were provided, restores the original process environment on exit and passes UTC to the JVM so JDBC works on hosts whose timezone alias PostgreSQL rejects.

From the repository root in PowerShell:

```powershell
.\backend\run-dev.ps1
```

In a second PowerShell terminal with Node 24 LTS:

```powershell
Set-Location frontend
node docker/install-pnpm.cjs ../.temp/frontend-tools/pnpm
$env:Path = "$(Resolve-Path ../.temp/frontend-tools/pnpm);$env:Path"
pnpm install --frozen-lockfile
pnpm run dev
```

Open https://localhost:5173. The local certificate is self-signed. Use an explicitly approved local trust arrangement with certificate verification enabled. The controlled demo at https://localhost:18443 uses its separately verified CA; development test fixtures or API checks cannot establish ordinary Edge demo acceptance. Do not bypass certificate warnings for acceptance. Browser authentication is bound to this exact origin. For a production deployment configure BROWSER_AUTH_ORIGIN to the public HTTPS origin, terminate TLS at a trusted ingress, set HSTS there, forward /api to the backend and keep the backend inaccessible from the public network. Do not enable browser auth across origins.

Verify frontend source with pnpm run typecheck, pnpm run lint, pnpm test, pnpm run build, and pnpm run test:e2e. Playwright uses the installed Edge channel. For live verification, configure STOCKFLOW_TEST_USERNAME and STOCKFLOW_TEST_PASSWORD in the terminal from your local credential provider and run pnpm run test:e2e -- --grep "live login" from frontend while the backend serves the updated source and port 5173 is free. The fresh browser context creates and revokes its own verification family. Trace, video and screenshots are disabled for credential-bearing tests.

## Final frontend release-candidate verification

Use Node 24 with installed Edge, Docker and the existing JDK/key setup. From the repository root, after `pnpm run build` in frontend:

```powershell
./frontend/scripts/verify-release-integrations.ps1
```

This runs nine authenticated production-build journeys on disposable PostgreSQL V42, backend 18083 and HTTPS 5175, generates credentials in process, revokes verification sessions and removes resources. Keep those ports free. It does not mutate the persistent database. Do not run heavy compilation alongside controlled performance sampling. The 47-fingerprint read-only checker is `frontend/scripts/verify-reports-preservation.ps1`; retain its accepted audit exclusion and baseline. Do not repeat the owner's already-revoked persistent report verification.

For production preview on the accepted local origin, use `pnpm run preview -- --host localhost --port 5173` from frontend, with the existing backend on 8080 and 5173 free. For deterministic production Edge regression use the direct Node command and environment switches in the final acceptance report. Trusted public TLS, HSTS, secrets, network isolation, backup/restore, monitoring and load acceptance belong to separately approved Task 13; the candidate does not configure them.
