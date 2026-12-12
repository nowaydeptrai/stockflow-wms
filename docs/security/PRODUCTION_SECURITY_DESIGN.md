# Production security design — through Phase 13.9

## Phase 13.9 current security checkpoint

**CONDITIONAL PASS for local hardening; release BLOCKED.** See the
[security hardening report](SECURITY_HARDENING_REPORT.md) and its individual CVE
ledger. The fresh Phase13.8 runtime baseline reproduced7 Critical/154 High across69
CVEs; patched final runtime images scan0 Critical/0 High. Actual compiler stages
still contain21 High tar CVEs and5 Medium findings. They remain build-integrity
release blockers; no ignore rules or severity gates were weakened. Original scan
reports and images remain available. Only compatible supported patch versions were
applied; no application dependency major upgrade or owner credential rotation.

New production controls include separate login/refresh ingress quotas, bounded
expired-family retention with preview default, PostgreSQL read-only root and
minimal initialization capabilities, exact image/volume guards, and signed,
authenticated encrypted backup envelopes. All services retain resource/PID limits,
read-only secret mounts, exact proxy trust and private operational endpoints.
Cryptography runs networkless using an immutable local image ID. Restore always
creates a new quarantined database; recovery uses fresh signing keys/issuer and
revokes restored refresh sessions. Never switch a PostgreSQL distro/locale/image
on an existing owner volume.

The original missing private-history report/commit remains an unresolved gate.
Current clean source/reachable-history scans and exact public GnuTLS fixture
classification cannot close it. Local encrypted-copy recovery does not demonstrate
physically disconnected storage, replacement-host recovery, host disk encryption
or operational scheduling. Phase13.6 remains CONDITIONAL PASS. No Phase13.10 work,
remote Actions success or production security acceptance is claimed.

## Implemented Phase 13.5 secret contract

The Phase 13.5 contract supersedes the earlier proposed secret workflow below.
Development keeps its existing Compose, `.env`, keys and volume. Production uses
only `docker-compose.production.yml`, a separately selected path-only environment
file, isolated project volumes and externally provisioned files. Disposable tests
use `stockflow-phase135-*` and ignored evidence directories. Public deployment is
not enabled or accepted. Do not copy development credentials into production.

`deployment/preflight.py` allows only declared configuration keys, rejects private
value keys and undeclared host overrides, verifies the three accepted image IDs,
and validates absolute, distinct, nonempty, nonsymlink files (maximum 1 MiB).
Database passwords must be distinct, 32–72 printable non-whitespace ASCII bytes,
with at least 12 distinct characters and no obvious default prefix. This is an
input policy, not proof of entropy: use the CSPRNG provisioner. RSA pairs must be
matching supported RSA keys (2048/3072/4096 bits); provisioning generates 3072.
TLS validation retains Phase 13.4 chain/hostname/pair/expiry and reader checks.

| Reader | Read-only secret inputs | Explicit exclusion |
| --- | --- | --- |
| Backend UID 10001 | Runtime database password as Spring config-tree property; signing pair | No database admin/migration or TLS key |
| Migrator UID 10001 | Migration password | No runtime/admin, signing or TLS key |
| PostgreSQL | Admin and two role credentials during first initialization | No signing/TLS/backup key |
| Proxy UID 101 | Leaf TLS certificate/private key | No database/signing/CA private key |
| Static frontend | None | All private configuration |
| Offline operator | Issuing CA key, backup encryption key, versioned recovery files | Never mounted in running stack |

Compose file secrets are read-only bind mounts, not encrypted secret storage.
Host owner/System/administrators and Docker administrators remain privileged.
Windows preflight checks both file and immediate parent ACLs; provisioner removes
inheritance and grants only the operator and SYSTEM. On Linux use owner-controlled
0700 generation directories, immutable/read-only files, JWT private 0400 UID10001,
TLS private 0400 UID101 and public material 0444. Password files may be 0444 within
the protected parent so the distinct container users can read their own mounts.
Local Compose does not reliably apply `uid/gid/mode` declarations to bind secrets;
actual reader/mount checks are authoritative. Protect ancestor directories from
replacement and use encrypted host storage for real secrets.

The production-mounted launcher imports the database password directly through
`configtree:/run/stockflow-db/`; it never exports a password or places it on the
Java command line. It independently rejects absent, short/default or low-complexity
passwords and plaintext password environment inputs. Explicit one-time bootstrap
adds only its own config-tree mount. The frozen standalone image launcher still
supports its historical environment interface; use the guarded production stack
for this stronger contract. The pinned PostgreSQL entrypoint unsets `POSTGRES_*`
before its final exec. Initialization necessarily has transient privileged
password handling; host memory inspection remains outside this boundary. Role
initialization disables statement/error statement logging before interpolation.
Rotation sends SCRAM verifiers through psql stdin, never password arguments or
`PGPASSWORD`; verification clients use an ephemeral 0600 `PGPASSFILE`.

No private values belong in Git, Docker build arguments/layers, frontend env or
bundles, generated Nginx configuration, logs, shell history or reports. New ignore
rules cover secret/credential/pgpass/keystore files and manifests; allowlisted
Docker contexts independently exclude them even below allowed source folders.
Ignore rules cannot detect arbitrary secrets pasted into legitimate source: keep
review and the bounded scanner in the publication gate. Never publish `docker
inspect`, expanded Compose config, auth response bodies or raw scanner matches.

### Compromise response and revocation

1. Contain access: stop ingress/backend as needed with the selected production
   project; preserve logs and data. Remove compromised deployment/OS/Docker access
   before issuing replacements. No SSH/cloud/CI tokens are needed for local Docker;
   if later introduced, revoke them at their issuer and review account access.
2. Database exposure: run the database rotation workflow below. It replaces all
   three roles, disconnects their existing sessions and recreates clients against
   the same production volume. Change the limited runtime role alone only through
   an explicitly reviewed recovery operation. Preserve role grants and Flyway
   history; never reset a database to rotate a password.
3. Signing key exposure: rotate the pair, revoke every active refresh family and
   recreate backend. Existing single-key JWT validation rejects old access tokens;
   family revocation also blocks refresh recovery. Require fresh login. There is
   no overlapping-key/keyring rollout and no rollback to a compromised key.
4. Account/bootstrap exposure: use the accepted authenticated change-password
   endpoint or authorized user reset-password operation; account security-version
   triggers revoke sessions. Disable compromised users where appropriate while
   preserving last-admin protection. Remove bootstrap mount/switch; that file is
   an initial credential, not a mechanism for resetting existing accounts.
5. TLS leaf exposure: stop proxy, issue a new key/certificate and recreate proxy.
   A replaced server key stops being served, but does not revoke certificates
   globally. Request issuer revocation for public certificates; the local CA has
   no OCSP/CRL distribution. If CA key is compromised, replace CA and leaf, remove
   old client trust under owner control and re-establish trust independently.
6. Backup encryption key exposure: quarantine copies, generate a new independent
   key, and plan re-encryption/replacement of affected retained copies. Retain old
   keys securely while legitimate old backups still need recovery. This phase
   provisions a key only; Phase 13.6 below implements local backup/restore and
   records the remaining encrypted offline-copy prerequisite.

After containment validate fresh/old credentials, session rejection, HTTPS trust,
service health, role restrictions and unchanged business fingerprints. If real
credentials were committed, revoke them first; history rewriting requires owner
approval and coordinated clone/cache handling. Do not claim that deleting a file
or creating a new commit revokes an exposed credential.

### Sanitized scan finding ledger

The Phase 13.5 bounded scanner reviews current unignored publication text files
and reachable Git text blobs up to 5 MiB for complete PEM keys, JWT literals,
selected provider token formats and dotenv password assignments. Its report
contains rule/path/line/blob metadata only. It does not scan unreachable objects,
every possible token format or the unavailable original private history.

- No current candidate exposure was found by these rules. This is not a universal
  clean-history certification. Ignored owner secrets remain private and untouched.
- Seven GnuTLS public self-test keys in the accepted backend base remain the exact
  Phase 13.1 verified binary/fingerprint fixtures. They are public known-answer
  tests, not deployment credentials. Unchanged image IDs preserve that evidence.
- Historical blocked private-history findings remain **unverified**: original
  commit `119c685e4df7080385c41e44f9b5681e31da2d7e` and original scanner rule/path
  report are absent locally. The ancestry-only pre-push hook is not a secret
  scanner. Do not waive those findings or rewrite history; obtain sanitized
  original evidence and investigate credential validity before publication.
- The initial bounded scan falsely matched blank example-password assignments;
  the pattern was corrected to horizontal whitespace and the rerun is retained.

Date: 2026-12-09 (Asia/Saigon). Proposed controls; no runtime security certification. See [architecture](../architecture/PRODUCTION_ARCHITECTURE.md) for topology/configuration and [audit](../reports/PRODUCTION_READINESS_AUDIT.md) for observed gaps.

## Trust and threats

Protect private keys, database credentials, refresh sessions, business quantities/value, permissions, immutable posting/audit evidence and backups. Threats include malicious browser requests, stolen sessions, spoofed proxy headers, excessive requests, compromised images/build dependencies, overprivileged database connections, accidental development-volume reuse and restore-induced duplicate posting. Host administrators and the Docker daemon remain privileged trust boundaries; container isolation is not protection from a compromised host.

| Boundary | Required control and acceptance evidence |
| --- | --- |
| Browser to ingress | Trusted local HTTPS, fixed host allowlist, strict CSP, no public tunnel; verify certificate trust without ignoring errors |
| Ingress to API | Internal app network, explicit routes and overwritten forwarding headers; backend is not published |
| API to database | Internal-only network, restricted runtime role, dedicated volume; negative DDL/elevation tests |
| Build to runtime | Controlled contexts, immutable provenance, separate build stages, non-root runtime where feasible, no secrets in images/cache artifacts |
| Operator to recovery storage | Restricted ACLs, encrypted external backup copy, checksum/restore verification, documented retention and deletion |

## Preserve accepted authentication

RS256 JWTs remain memory-only in the browser. Keep issuer/audience/expiry/JTI/lifetime checks, server session revocation and refresh rotation/replay detection. RSA keys remain external read-only mounts; current loader enforces matching RSA keys of at least 2048 bits. Do not reuse development keys or real credentials for the demo.

`BrowserSessionCookies` sets both refresh and CSRF cookies Secure, HttpOnly, host-only, SameSite=Strict with path `/api/v1/auth/browser`. The CSRF proof is returned by the adapter and held in memory; it is not read from a JavaScript cookie. Unsafe browser authentication requires exact Origin, `Sec-Fetch-Site: same-origin` and the matching `X-StockFlow-CSRF` proof. Global Spring CSRF is disabled for the stateless bearer API; the browser adapter supplies explicit CSRF enforcement. Preserve this accepted distinction rather than switching off adapter checks or assuming global middleware covers them.

Keep API access-token requests separate from cookie authentication: business fetches omit cookies, browser requests use same-origin credentials and no-store. No frontend credential environment variables, persisted tokens or automatic write retries. Maintain RBAC, warehouse scope, financial/blind-count isolation, last-admin protection, transaction atomicity, exact decimals, original idempotency UUIDs and audit redaction.

## TLS, forwarding and ingress policy

Use a dedicated locally trusted certificate and owner-controlled trust installation. Keep CA and leaf private keys outside Git/build contexts, restrict ACLs and mount the leaf key only into ingress. Document renewal/expiry checks and removal of demo trust when retired; do not weaken browser validation or Secure cookies. Internal HTTP on isolated same-host networks is an explicit local threat-model choice; reassess transport encryption if services leave the host.

Ingress must reject unexpected Host and overwrite client-provided Forwarded/X-Forwarded-* values. Configure backend forwarding trust only for the actual internal proxy; do not trust arbitrary forwarded source addresses. Current rate limiter uses servlet remote address, so proxy/IP integration needs explicit spoofing and multi-client verification. Add bounded ingress rate limiting without replacing account lockout or refresh safety. Define request limits/timeouts against supported CSV/request sizes; never retry mutating proxy requests automatically.

Preserve Origin and Fetch Metadata unchanged on browser adapter routes. Existing Nginx removes exact same-origin Origin only on bearer/business API routes for CORS compatibility. Revalidate that behavior against the fixed external HTTPS origin; never strip cross-origin proofs or use incoming Host as sole trusted-origin authority. Preserve Authorization and CSRF headers, query/path semantics and correct SPA fallback. Block all public actuator routes, avoid API caching, preserve no-store auth responses and prevent cache headers from overriding CSP/security headers.

## Secret lifecycle and database privileges

Provision secrets locally outside the repository using protected files/ACLs. Plain local Compose secrets provide mounts, not encrypted storage. Review Docker build contexts independently of Git ignore rules. Never echo expanded environment configuration or dump container environments into reports. Avoid build arguments containing secrets and prevent private logs/task briefs/dumps from entering contexts. Use no credentials on untrusted CI pull requests.

Maintain a separate deployment RSA pair, database admin/migration/runtime/backup identities and TLS key. One-time bootstrap uses the accepted explicit switch and dedicated valid password; disable it and remove bootstrap inputs after first provisioning. Existing ADMIN accounts must retain the accepted no-reset/no-promotion behavior. Coordinate RSA replacement with current single-key decoder behavior: a key change invalidates old access tokens, and session revocation/reauthentication must be planned. No automatic overlapping-key rotation is claimed.

Use schema ownership and restricted migration/runtime grants as defined in the architecture. Validate required JPA/auth/audit SQL against those grants before enforcing them. Protect Flyway history from runtime writes and keep clean disabled. No persistent development role, schema or data changes are authorized by this design phase.

## Recovery, logging and software supply chain

Backups contain sensitive account/session/business state even for a synthetic demo. Encrypt copies, restrict readers, inventory timestamps/checksums and test restoration to an isolated volume. After restore, review restored session validity, revoke affected restored sessions through a controlled procedure, and reconcile browser pending-operation identities before allowing new writes. Never clear uncertainty by minting replacement posting keys. Preserve the old volume until the cutover decision is reviewed; destructive deletion is outside routine shutdown.

Log status, duration and safe request correlation rather than Authorization, Cookie/Set-Cookie, CSRF proofs, passwords or request bodies. Use bounded Docker/Nginx logging and restricted retention; business audit evidence has a separate integrity/retention policy. Health reveals status only and stays internal. No additional observability dependency is required initially.

Later CI should pin third-party actions by reviewed commit, minimize permissions, separate untrusted checks from trusted delivery, scan current dependencies/images and use a free secret scanner with redacted findings. Revalidate findings against exploitability and fixed versions; inherited npm audit results are not a new scan. Retain the local ancestry pre-push hook; it is not a portable credential-control substitute. No purchases, publication or automatic deployment are authorized.

Release security gate: no unresolved applicable Critical/High security or integrity findings; Medium findings documented and explicitly accepted; trusted HTTPS/authentication and isolation verified; secrets absent from image/artifact contents; backup/restore and rollback rehearsed. Phase 13.0 documents this gate and does not claim it has passed.

## Phase 13.1 backend controls

Backend build inputs now use an allowlist, with secret/log/brief exclusions inside
otherwise allowed source paths. Runtime receives only the JAR and reviewed scripts,
uses UID/GID 10001 and root-owned non-writable application files, and supports a
read-only filesystem and isolated temporary directory. Database password-file
support reads an external mount at startup; it is not an encrypted secret store.
Production required-input validation precedes Java; accepted Java security
validators still enforce actual key/origin/token rules. Explicit development
profile compatibility remains for the unchanged development Compose configuration.

The [container verifier](../../backend/scripts/verification/verify-backend-container.py)
uses fresh disposable keys/credentials, no host ports and a restricted database
runtime identity. It produces sanitized evidence and removes its resources. These
checks do not close historical scanner findings without their original evidence,
prove current CVE absence or certify the later full deployment security gate.

## Phase 13.4 verified local TLS controls

The edge has validated hostname/SNI, canonical HTTPS redirect, read-only TLS
certificate/key mounts, TLS 1.2/1.3, bounded request/connection/time/rate policies
and one consistent CSP/HSTS/security-header set. The frontend is static-only;
API requests go directly through the edge to backend. Canonical native Tomcat
options trust only the explicit ingress IP, and untrusted forwarding metadata is
overwritten. Trusted/untrusted source probes verify the effective boundary.

Actual Edge login, protected reads, cookie flags/scope, refresh rotation, reload,
cross-tab recovery, CSRF/origin rejection, logout and revocation pass without API
mocks or certificate-error overrides. Test CA trust was installed only in
CurrentUser Root, then removed by exact thumbprint; original Root/My stores and
owner environments/keys/data remain unchanged. Bootstrap is enabled only in the
disposable verification overlay. CA private keys never enter runtime services.
Public trust/renewal, general secret lifecycle and final security scans remain
later gates; inherited historical scanner findings are not certified closed.

## Phase 13.6 recovery security boundary

The [backup guide](../operations/BACKUP_AND_RECOVERY_GUIDE.md) defines protected storage,
encryption requirements and retention; the [incident runbook](../operations/DISASTER_RECOVERY_RUNBOOK.md)
defines quarantined recovery and validation before cutover. A dedicated NOLOGIN
backup role has table/sequence SELECT and schema USAGE, including future owner
objects. Native local peer authentication and `pg_dump --role` avoid credential
export and argument/environment injection. Docker exec and role provisioning still
require privileged operator access; this is not separation from a compromised
Docker administrator. No PostgreSQL role password globals are dumped. Required
fresh-cluster roles and credentials are provisioned by the existing accepted flow.

Completed custom archives are published with sanitized SHA-256 manifests. Restore
validates size, digest, PostgreSQL major and current migration inventory, refuses
existing databases and uses an atomic exit-on-error import. Failed imports remain
quarantined. Runtime/migrator CONNECT is withheld pending operator approval of
validation results. Archive authenticity requires independently protected digests;
SHA-256 alone cannot detect a maliciously replaced manifest and archive pair.

Recovery revokes every active restored refresh token and assigns every user
security version a fresh random recovery epoch before reopening access. This
avoids predictable reuse of post-snapshot token versions; active session-family
validation remains authoritative. This blocks snapshot sessions including
families revoked after backup. Operators must reconcile post-snapshot account/RBAC
changes independently and provision fresh signing keys/issuer before production
cutover. Database backup does not recover separate keys, certificates or lost
post-backup changes.

Local archives contain password hashes and token history and are unencrypted by
the tool. Enforced host ACLs do not replace full-disk encryption or an authenticated
encrypted offline copy with separate key custody. Those host-loss recovery controls
remain operational prerequisites. No backup is uploaded. Historical secret-scan
findings, including the unavailable original blocked commit/report, remain unresolved;
Phase 13.6 does not waive them or claim public production acceptance.
