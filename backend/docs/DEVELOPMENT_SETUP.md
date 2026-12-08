# Development authentication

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
