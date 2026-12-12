# Production readiness audit — Phase 13.0

Date: 2026-12-09 (Asia/Saigon). Verdict: **PASS for architecture/readiness assessment only; production deployment remains unaccepted.** Baseline `1f2aadee39918a4ca1543678ef86a7e23ce528ef` matches HEAD and the peeled annotated `v0.12.0` tag on `main`. Initial tracked working tree was clean. Owner verification of remote baseline is inherited; no remote query or publication was performed.

## Evidence and scope

Inspected both Dockerfiles and `.dockerignore` files, development Compose, frontend Nginx/Vite/package configuration, Maven POM, base/dev/prod Spring profiles, environment templates, browser cookie/controller/security/RSA/bootstrap code, frontend session/API transport, development launcher, ignore rules and local `.git/hooks/pre-push`. No applicable AGENTS.md was found in the inspected repository/parent locations. No tracked GitHub Actions workflow exists.

Accepted sources: [Task 12 final acceptance](../../frontend/docs/TASK12_FINAL_ACCEPTANCE_REPORT.md), [release manifest](../../frontend/docs/TASK12_RELEASE_MANIFEST.md), [security audit](../../frontend/docs/PHASE1211_SECURITY_AUDIT.md), consolidated implementation report and [v0.12.0 notes](../archive/RELEASE_NOTES_v0.12.0.md). Their historical unpublished-RC language predates the owner's accepted release checkpoint; it does not override the current commit/tag identity.

New read-only integrity checks:

| Evidence | Result |
| --- | --- |
| Baseline diff, backend/frontend/deployment configuration | No difference |
| `backend/logs/phase1212/backend-source-after.json` | All 309 recorded entries exist and match SHA-256 |
| `backend/logs/phase1212/release/checksums.json` | All 111 artifact/dist/source/configuration entries exist and match SHA-256 |
| Frontend lockfile SHA-256 | `5352cdb2a2f565ec1adfdb5d28725fbd8666646cdb02d9d33ac1ce4775dabd72` |
| Accepted backend regression log SHA-256 | `728f2099266efb13f40cbd21e9fcd0afc7e54d81185628d246b405250574257f` |
| Accepted frontend ZIP SHA-256 | `38eb4e27437e1c595fec7dacbbc8ce9d1d5ecf0b8285b5216e4e806dd33aba68` |

Reuse 441 backend regressions, 52 frontend unit tests, 17 production Edge regression cases, nine authenticated disposable journeys and 47 matching preservation fingerprints as **inherited acceptance evidence**, not new runs. Reported 160 handlers/adapters, V42, 48 tables, six roles and 76 permissions are inherited accepted metrics. This phase does not recount the live database, rerun tests or recertify runtime state. Evidence paths under logs are ignored local records, not public downloads. Matching inventories support reuse for unchanged code; they are not new vulnerability scans.

Repository versions: Java target 21, Spring Boot 4.0.10, PostgreSQL image major 16, JDBC 42.7.15 and Tomcat override 11.0.29. Frontend declares Node >=24 <25, React ^19.3.1, TypeScript ~6.0.3 and Vite ^8.3.6; exact resolved packages remain in the verified lockfile. Frontend Docker build specifies Node 24.23.0 while accepted artifact manifest records Node 24.14.0. This provenance difference needs later reconciliation; image availability/builds were not checked.

## Production gaps

Severity is deployment risk if reused as production, not a claim of an exploited vulnerability in the accepted development environment. All remediations below are planned, not implemented.

| ID / severity | Evidence and impact | Required remediation and later verification |
| --- | --- | --- |
| R01 High | Compose runs `dev`; HTTP frontend, no TLS ingress; defaults target the Vite browser origin. Browser Secure-cookie flow cannot be accepted at the HTTP Compose entry | Dedicated prod Compose, exact HTTPS origin and trusted TLS; real cookie/CSRF/browser acceptance |
| R02 High | PostgreSQL initial `POSTGRES_USER` is also API datasource identity; standard fresh image provisioning gives that role administrative privileges. Existing live grants were not queried | Separate administrator/migration/runtime roles; prove runtime cannot DDL or elevate in disposable deployment |
| R03 High | Base Flyway executes under application datasource credentials | Migration-only job and limited runtime role; failure gating, migration and JPA validation checks |
| R04 High | `frontend/.dockerignore` excludes only node_modules/dist/editor directory and Dockerfile uses `COPY . .`; ignored `.env` and other private local files can enter build stage/cache | Explicit context exclusion, VITE inspection and image/build-cache hygiene; no finding that current final image contains credentials |
| R05 High | No accepted full-deployment backup/restore/rollback drill | Protected backups, separate-volume restoration, invariant comparison, measured recovery and compatible rollback |
| R06 Medium | Backend image has no explicit USER; frontend inherits standard Nginx runtime; floating runtime tags, no explicit limits or hardening | Non-root where feasible, pinned verified images, controlled writes/capabilities/resources; inspect running identities and image content |
| R07 Medium | Compose publishes loopback DB/API ports, flat network, fixed container names, plain depends_on; no health/restart/resource policy | Dedicated project/networks/volume; ingress-only publishing and health-gated startup; inspect ports and restart persistence |
| R08 Medium | Existing Nginx has CSP/nosniff/referrer controls and SPA fallback, but no TLS, canonical host/proxy trust contract, explicit limits/rate policy or caching/compression policy | Preserve CSP; validate headers, origin handling, client IP spoof resistance, timeout/body policy, index no-cache and hashed-asset caching |
| R09 Medium | Production profile suppresses error details but has no complete deployment secret/template contract; root template only covers DB password; backend template omits browser origin | Required-value validation, isolated credentials/keys, safe bootstrap and documented file-based provisioning |
| R10 Medium | No tracked CI workflow or deployment image scan evidence | Minimal checks/scans with safe PR permissions; distinguish local workflow validation from actual remote runs |
| R11 Medium | Health-only actuator and hidden details exist; no accepted full deployment monitoring/log rotation/disk/retention evidence | Internal probes, ingress actuator denial, bounded redacted logs and disk/backup checks |
| R12 Low | Backend context excludes env/keys but not all docs/private reports/log-like future src content; frontend floating runtime tag; build skips tests | Tight build allowlist/exclusions; CI verification gate and reproducible provenance; skipping image-build tests alone is not a defect if separately gated |
| R13 Informational | Local pre-push hook protects sanitized ancestry; no configured core.hooksPath override; hook is local and not a secret scanner | Preserve hook, document local installation later and add independent secret scanning; never bypass it |

No confirmed Critical vulnerability or actual exposed credential was identified by this bounded static review. Applicable High production gaps remain launch blockers; a Phase 13.0 PASS does not waive them. Dependency/image vulnerability status is not current: historical zero-vulnerability npm evidence is inherited only.

## Secret-finding investigation

No original inherited secret-scanner result with rule IDs/path findings was located in inspected accepted reports or local evidence filenames. It is therefore not possible to certify closure of an unspecified historical scanner finding or all Git history.

A bounded scan of current tracked text files (up to 3 MB each) found **zero complete literal JWTs** matching the common base64url JSON-header, payload and signature form. The only tracked `eyJ` occurrence is the leakage-detection regex at `backend/scripts/verification/verify-phase63-read-local.ps1:108`, not a credential. Mock browser tests use explicitly synthetic bearer/CSRF values and intercept requests; session tests construct fake access markers. Backend security tests generate/sign tokens at runtime with verification keys. These are synthetic test mechanisms, not discovered production credentials. No raw values were printed. This is not an entropy scan, signature verification, exhaustive historical scan or scan of private environments/log contents.

Do not label all unspecified inherited findings false positives. If the original scanner output becomes available, correlate sanitized rule/path/line/fingerprint with this evidence. If a genuine credential is identified, revoke affected sessions/credentials and rotate exposed keys/passwords through a controlled owner operation; preserve evidence, assess scope and do not rewrite history without explicit approval.

## Inherited operational restrictions

Retain Task 12 Medium restrictions: browser recovery metadata can be lost; reservation/correction payloads cannot be reconstructed after closure; some stocktaking/reference discovery requires exact IDs; administrative full replacements lack optimistic versions; broad report latency and independent snapshots need bounded filters. A restore/database replacement under the same origin requires deliberate pending-operation reconciliation. Returns/reversal remain separate inherited launch/product gates. Infrastructure must not claim to resolve these restrictions.

Phase 13.0 exit criteria are met by this assessment and the companion architecture/security/report documents. Later implementation must close High gaps, verify deployment-specific behavior and obtain explicit acceptance of applicable Medium limitations before production acceptance.

## Phase 13.1 disposition

The [backend checkpoint](../../backend/docs/TASK13_IMPLEMENTATION_REPORT.md) now verifies
the backend portion of R06 (non-root pinned JRE/runtime controls), R09 (required
backend configuration and external password/key inputs) and R12 (allowlisted
backend context). Sixteen synthetic forbidden paths are excluded; nine final
runtime layers contain no build cache or application secrets. Forty-seven runtime
checks passed on isolated PostgreSQL, including failure cases and graceful stop.
Current application source/resources/tests remain identical to accepted inventory.

Layer scanning identified seven public GnuTLS self-test key fixtures in the
upstream binary. Exact DER fingerprint matching to the pinned public source and
an exact library-hash allowance distinguish these fixtures from credentials;
unknown key material still fails verification. No owner secrets were exposed.
Original historical scanner output remains unavailable and is not certified closed.

R01–R05 and the full-deployment portions of the Medium gaps remain launch gates:
in particular the frontend build context, migration-only orchestration, database
provisioning, trusted ingress and recovery are not implemented here. Disposable
network/role checks prove the image can operate within those boundaries, not that
the production stack has been deployed. No new dependency/CVE clearance is claimed.

## Phase 13.2 disposition

The dedicated frontend production image closes R04's build-context issue and the
frontend portions of R06/R12: pinned non-root Nginx, static-only runtime and an
allowlist verified against 24 forbidden canaries. All 29 assets match accepted
release hashes; 34 runtime checks, 10 targeted units and four Edge cases passed.
Caching, compression, actual CSP and proxy/cookie compatibility are verified.
Development Dockerfile/Nginx/Compose and backend image remain unchanged. Trusted
TLS/full-stack authentication, production orchestration, recovery and current
vulnerability scanning remain later gates. See the current implementation report.

## Phase 13.3 scope

Production Compose now separates project resources, administrative/migration/runtime
credentials and private networks. The one-shot helper uses the accepted backend
artifact without starting Spring or HTTP. Runtime DDL and Flyway-history writes
are denied. Backend/frontend/database have no host ports; only the HTTP integration
scaffold is loopback-published. This addresses the Compose/privilege/migration
portions of R02/R03/R07; trusted TLS, real browser launch, recovery/backup acceptance,
current scans and CI remain separate gates. The current implementation report
supersedes pre-demo preservation counts with the reconciled owner-authorized data
snapshot; historical evidence is retained, never used as a restore target.

## Phase 13.4 local HTTPS disposition

R01's local trusted-HTTPS/authentication gate and the local R08 proxy/header
foundations are now verified through 34 infrastructure checks and two real-backend
Edge journeys. Missing/invalid/mismatched TLS files fail before normal startup;
only the assigned ingress address is trusted. Accepted CSP is emitted once.
Temporary CurrentUser Root trust was removed and Root/My stores restored exactly.
All current 47 fingerprints, owner secrets, images and accepted artifacts remain
unchanged. No public TLS, production load, current CVE/history-scan or final launch
clearance follows from this local PASS. See the implementation report for timings,
client-method limitations, failed-attempt records and remaining gates.
