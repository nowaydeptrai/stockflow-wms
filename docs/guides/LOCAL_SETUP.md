# Local setup and verification

Run these commands from the repository root unless a command explicitly changes directory. Use a fresh development environment; dedicated demo provisioning and preserved credentials have separate restrictions. See the [documentation index](../README.md) and [acceptance register](../release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md).

## Development setup

Prerequisites: JDK 21, Node 24 (pinned security baseline 24.24.0), Python 3, Docker with Compose, PowerShell and OpenSSL. Use a fresh development environment; do not initialize or overwrite a preserved database. Existing development credentials require separate assessment before reuse under the [D09 restrictions](../security/D09_DEMO_REMEDIATION_REPORT.md).

1. Clone the repository and enter its root directory.
2. Copy `.env.example` to the ignored `.env` only if absent. Set your own local database password privately. Changing this file does not change a role password in an initialized PostgreSQL volume.
3. For a fresh environment, generate a local JWT key pair in the ignored directory. Reuse a valid existing pair; never overwrite keys blindly:

```powershell
if ((Test-Path backend/secrets/jwt-private.pem) -or (Test-Path backend/secrets/jwt-public.pem)) {
    throw 'JWT material already exists; review the existing pair before proceeding.'
}
New-Item -ItemType Directory -Force backend/secrets | Out-Null
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out backend/secrets/jwt-private.pem
openssl pkey -in backend/secrets/jwt-private.pem -pubout -out backend/secrets/jwt-public.pem
docker compose up -d postgres
```

Provide `DB_PASSWORD` privately in the launching shell, then run:

```powershell
.\backend\run-dev.ps1
```

Check `http://127.0.0.1:8080/actuator/health`. Initial administrator provisioning uses the optional `APP_ADMIN_*` settings in [backend/.env.example](../../backend/.env.example); follow the [development setup guide](../../backend/docs/DEVELOPMENT_SETUP.md) and disable bootstrap afterward. No shared default login is published.

In another terminal:

```powershell
Set-Location frontend
node docker/install-pnpm.cjs ../.temp/frontend-tools/pnpm
$env:Path = "$(Resolve-Path ../.temp/frontend-tools/pnpm);$env:Path"
pnpm install --frozen-lockfile
pnpm run dev
```

Open `https://localhost:5173`. The bootstrap refuses an existing destination; reuse the pinned executable on subsequent runs. Development TLS is separate from the trusted demo configuration. Follow [frontend setup](../../frontend/README.md) for browser/account configuration; do not disable certificate validation to establish acceptance.

## Isolated Local/Demo operation

Dedicated demo provisioning, protected external credentials and trusted local HTTPS are prerequisites. Follow the [deployment guide](PRODUCTION_DEPLOYMENT_GUIDE.md) and [attended demo runbook](../operations/ATTENDED_DEMO_RUNBOOK.md); the guide filename does not imply production approval.

```powershell
python deployment/demo.py start
python deployment/demo.py status
python deployment/demo.py stop
```

Do not substitute development secrets or volumes. [Windowless scheduled jobs](../operations/WINDOWLESS_DEMO_JOBS.md) preserve synchronous exit codes and existing guards. Host availability, user logon and Docker availability limit scheduling; these jobs provide no unattended availability guarantee.

## Testing

With Docker available for PostgreSQL Testcontainers:

```powershell
Set-Location backend
.\mvnw.cmd clean verify
```

From `frontend`, with the pinned pnpm executable on PATH:

```powershell
pnpm run typecheck
pnpm run lint
pnpm test
pnpm run build
pnpm run test:e2e
```

Browser fixtures and live authenticated checks have different prerequisites; consult [frontend verification](../../frontend/README.md). CI runs policy/actionlint and guard tests, current/full reachable-history secret scans, Java 21 PostgreSQL regressions, frozen frontend installation/type/lint/unit/build/browser checks, seven image builds, isolated trusted HTTPS smoke, complete vulnerability gates and allowlisted packaging/checksums. Acceptance requires the hosted run for the exact release commit; historical test counts are not current release results.
