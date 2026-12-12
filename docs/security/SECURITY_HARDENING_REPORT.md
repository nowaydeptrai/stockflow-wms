# Phase 13.9 — Production Security Hardening

Date: 2026-12-10, Asia/Saigon. **CONDITIONAL PASS for locally verified remediation; release BLOCKED.** Stop before Phase 13.10. Expenditure: **0 VND**. No commit, tag, push, image publication, public deployment, credential rotation or history rewrite.

## Vulnerability evidence and acceptance

The complete inherited Phase13.7 reports were retrieved, not reconstructed from summary counts. Their 7 Critical / 154 High occurrences cover 69 distinct CVEs. A fresh scan of the Phase13.8 production candidate reproduces those counts. Original raw reports, accepted images and all Phase13.6–13.8 evidence remain intact.

| Scan scope | Critical | High | Medium | Low | Unknown | Distinct Critical/High CVEs |
|---|---:|---:|---:|---:|---:|---:|
| Inherited/current pre-remediation runtime images | 7 | 154 | 223 | 253 | 32 | 69 |
| Final backend, frontend/proxy, migrator, PostgreSQL runtime images | 0 | 0 | 0 | 0 | 0 | 0 |
| Final actual build/compiler stages | 0 | 21 | 5 | 0 | 0 | 21 |

Trivy 0.69.3 scanned OS packages, Java archives, Go binaries and npm packages, with all severities and no ignore file, `ignore-unfixed`, severity downgrade or new waiver. The database refreshed again after remediation: UpdatedAt `2026-12-09T19:19:53.61263495Z`, NextUpdate `2026-12-10T19:19:53.61263485Z`; Java database refreshed separately. These are point-in-time detections, not a guarantee that every vulnerability is known. SBOM generation alone is not a vulnerability scan.

Private local evidence is in `backend/logs/phase139/`: inherited inventory; before/after raw image JSON and CycloneDX SBOMs; actual build-stage JSON/SBOMs; database metadata; registry resolutions; image/build IDs; regression, crypto, runtime and preservation results. `scan-checksums.json` anchors scan/SBOM hashes. No database backup, key, raw private log or owner credential is a publication artifact. The sanitized [component and CVE ledger](../../deployment/security-findings-before-after.csv) maps every before-scan occurrence and every remaining build finding to image, package, installed/fixed/final version, package path, layer, source advisory, applicability and remediation status. The final immutable local IDs are in [images.lock.json](../../deployment/images.lock.json); these are local candidate identities, not published registry digests.

## Remediation decisions

| Component | Before | Verified remediation |
|---|---|---|
| Backend/migrator Alpine libraries | 12 High each | Signed supported Alpine upgrades, including OpenSSL 3.5.10 and SQLite 3.54.1; application Maven dependencies unchanged because their scan had no findings |
| Nginx runtime/proxy | 5 Critical / 28 High; Nginx 1.30.6 | Official Nginx 1.30.9 Alpine, digest pinned, OS patched, existing UID101/read-only runtime configuration retained |
| PostgreSQL runtime distribution | 2 Critical / 102 High; Debian package set | Supported PostgreSQL 16.16 Alpine on a **fresh** ICU/UTF8 cluster; signed OS upgrades; logical restore verified instead of switching binaries on an existing volume |
| PostgreSQL init privilege drop | Go1.24.6 embedded in gosu | Replace initialization helper with Alpine's signed `su-exec`; explicit expected-entrypoint match, effective UID test and final nonroot/capability check; remove gosu executable rather than hiding its metadata |
| Java compiler stages | Maven base with unnecessary bundled dependencies | Pinned supported Temurin21 JDK Alpine; project Maven wrapper retained; final compiler stages scan clean |
| Frontend compiler | Node24/npm bundled tar/glob | Current pinned Node24 Alpine plus signed OS updates. Exact SHA512-locked compatible tar7.5.24 and glob13.0.7 patches, dependency-range checks and fail-closed download/identity verification remove one High and one Medium. Application package-lock unchanged |

The vendor's [Nginx advisory list](https://nginx.org/en/security_advisories.html) documents the fixed stable branch. [PostgreSQL upgrade guidance](https://www.postgresql.org/docs/current/upgrading.html) does not authorize a distro/locale change on an existing data directory. Preflight checks the volume's exact image-ID label and refuses a mismatched candidate. Original accepted image tags remain available for review/rollback. No owner volume was opened by a candidate server.

The remaining tar fixes require **8.0.0**, or **8.0.2** for CVE-2026-140240. Current npm12.2.3 still declares tar `^7.5.22`, glob `^13.0.6` and minimatch `^10.2.5`. Forcing unsupported major replacements is not accepted. They process dependency inputs in CI and can affect build integrity even though they are absent from the deployed Nginx filesystem. **All 21 High findings remain unacceptable release blockers.** CI now scans actual compiler stages as well as every runtime image and fails its existing High/Critical gate. No remote GitHub Actions execution is claimed.

## Application and infrastructure controls

- Login and refresh have separate bounded proxy zones. Login floods cannot consume the refresh quota; existing backend account lockout and independent IP quotas remain. Proxy trust is the exact configured proxy IP, incoming forwarding/correlation headers are replaced, and mutating requests are not retried.
- Same-origin browser refresh requires double-submit CSRF proof, Origin and Fetch Metadata checks. Credentialed CORS remains exact-origin. Secure HttpOnly refresh cookies, token rotation, replay-family revocation and current-user/version validation are retained. Existing full regression covers warehouse, financial, blind-stocktaking and administrator authorization boundaries.
- All production services have read-only root filesystems, bounded writable mounts, dropped capabilities, `no-new-privileges`, CPU/memory/PID limits and bounded Docker log rotation. PostgreSQL entrypoint temporarily needs only ownership/UID-drop capabilities; server PID1 runs as postgres with CapEff0. Database and backend ports remain private. Management listener remains loopback-only; sensitive public Actuator routes return404.
- Runtime and migration roles are non-superusers. Runtime cannot DDL or update Flyway history. Restricted backup role cannot write/DDL and may have no role memberships. Secret mounts are read-only; no literal secrets enter Compose arguments or image contexts. Cryptography uses an immutable image ID, no network, read-only root, no capabilities and bounded resources.
- New `session-retention.py` previews by default. Explicit apply removes at most1000 rows from families whose **last** expiry is at least30 days old. Families containing any unexpired member and immutable audit records are preserved. No cleanup schedule is enabled automatically.
- Administrator recovery retains last-active-admin protection. Use an existing authorized administrator to unlock users; if none remains, follow the isolated recovery runbook, fresh signing/issuer/session invalidation, independently authorized recovery and post-recovery audit. Do not re-enable bootstrap against an owner/existing database or edit password hashes as a shortcut.

## Recovery and encryption

`backup_crypto.py` adds authenticated encrypted offline envelopes using free OpenSSL tooling: SHA256 RSA3072 SignedData inside AES256-GCM AuthEnvelopedData, RSA-OAEP/SHA256 key transport, encrypted PKCS8 private key and independent protected passphrase file. Canonical manifest and dump are signed together. Trusted recovery certificate is supplied separately and fingerprint checked. Wrong passwords/keys/certificates, truncated/tampered ciphertext even with an updated external checksum, forged metadata and existing destinations are refused; plaintext is published only after successful authentication and integrity checks. The generic tool never deletes plaintext sources or overwrites existing backup/key generations.

The disposable drill uses synthetic transactional data, copies the envelope to a separate protected directory, deletes only its newly generated synthetic plaintext pair, stops the source database, decrypts with network disabled, and restores into a second fresh cluster with fresh credentials/signing keys. It compares business data, inventory/reservations/valuation, purchase/sales fulfillment, audit/posting evidence, sequences, constraints, indexes and Flyway history. Old access/refresh sessions must remain invalid; exact receipt/issue replay must have no duplicate economic effect. Measured outcomes are recorded below after the final drill.

This verifies the encrypted local copy and isolated cryptographic restore. It does **not** verify physically disconnected media, replacement hardware, host/full-disk encryption, an installed unattended scheduler, operator response time or a production-size RPO/RTO. Phase13.6 remains CONDITIONAL PASS. Its proposed RPO24h/RTO2h remain targets contingent on genuine scheduling/off-host custody/replacement-host drills, not guarantees.

## Historical secret findings

- Current publication source scan: no unclassified finding; the sole PEM-header marker is the exact previously reviewed verifier SHA256, with no private key body. The exact public UUID fixture exception remains scoped to one value and file; negative guards reject the same value elsewhere or modified marker source.
- Reachable Git history:23 commits scanned with Gitleaks, no findings. This does not cover absent/unreachable private history.
- Public GnuTLS known-answer key fixtures are classified only when the complete reviewed binary hash and seven DER hashes match. Final candidate layer verification records the result separately; no broad key-path exclusion is introduced.
- **Unavailable evidence remains OPEN:** commit `119c685e4df7080385c41e44f9b5681e31da2d7e` is absent locally and the original blocked scanner rule/path report is unavailable. No actual owner credential exposure is verified from available evidence; absence of that report cannot certify closure. Obtain sanitized original provenance and assess validity/scope before publication. No owner credential was rotated and no Git history was rewritten.

## Changed files

Production inputs: `backend/Dockerfile`, `frontend/Dockerfile.production`, `frontend/.dockerignore`, `frontend/docker/{patch-npm.cjs,npm-build-patches.json}`, `deployment/migration/Dockerfile`, new `deployment/postgres/{Dockerfile,.dockerignore}`, `docker-compose.production.yml`, `deployment/{images.lock.json,image_policy.py,.env.example,preflight.py,backup.py,secretctl.py,nginx/edge.https.conf.template}`.

Verification/tooling: `deployment/{build-security.py,security-scan.py,security-evidence.py,security-preservation.py,security-regression.py,verify-security.py,verify-security-frontend.py,verify-security-logs.py,verify-security-layers.py,verify-crypto-guards.py,scan-security-source.py,backup_crypto.py,session-retention.py,security-findings-before-after.csv}`, Testcontainers configuration, `ci/{pipeline.py,smoke.py}`, `.github/workflows/ci.yml` and the deployment/security/recovery/implementation guides. Prior phase files visible as untracked in Git are accepted existing work, not all new Phase13.9 changes.

## Remaining individual build findings

Every row below remains OPEN. No runtime exemption is used to release these artifacts.

| CVE | Severity | Package | Installed | Available fix | Status |
|---|---|---|---|---|---|
| CVE-2026-137196 | MEDIUM | glob | 13.0.7 | 14.0.6 | OPEN: vendor-compatible upgrade required |
| CVE-2026-144291 | MEDIUM | glob | 13.0.7 | 14.0.6 | OPEN: vendor-compatible upgrade required |
| CVE-2026-118764 | MEDIUM | minimatch | 10.2.5 | 11.0.1 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140006 | MEDIUM | minimatch | 10.2.5 | 11.0.8 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140118 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140119 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140229 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140230 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140231 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140234 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140235 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140236 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140238 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140239 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140240 | HIGH | tar | 7.5.24 | 8.0.2 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140241 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140244 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140245 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140246 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140247 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140248 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140249 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140250 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140251 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140252 | HIGH | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |
| CVE-2026-140237 | MEDIUM | tar | 7.5.24 | 8.0.0 | OPEN: vendor-compatible upgrade required |

## Verification and resource results

| Check | Local result |
|---|---|
| Targeted backend security/administration/operations regression | 60 tests PASS,87.728s |
| Full affected backend regression on patched PG16 Testcontainers | 447 tests PASS; failures/errors/skips0;735.025s |
| Frontend independent workspace | Typecheck/lint/build PASS;52 unit and7 Chromium tests PASS;43.46s |
| Exact patched Node24.24.0 Linux build stage | All52 unit tests PASS; read-only source, bounded temporary caches, network disabled |
| Application npm audit | All severities0;227 dependency entries |
| Workflow syntax and permission/resource policy | actionlint and policy PASS;16 release/security guards PASS; no remote Actions run |
| Crypto boundary tests | 10 PASS, including actual wrong password/key/certificate, tamper with matching outer SHA, forged metadata and no-overwrite |
| Candidate runtime layer private-key scan | 4 images PASS;0 unexpected paths; backend/migrator each match exactly7 public GnuTLS fixtures |
| Current candidate structured/sanitized logging | 8 checks PASS across backend/proxy/frontend/PostgreSQL/migrator, trusted HTTPS and synthetic secret/personal sentinels |
| Preservation | 47 owner fingerprints, original image tags,111 artifacts, owner secrets/dev files and all prior phase evidence match; exact authorized two-input Docker context expansion checked separately |

Three samples of the four-service disposable candidate during verification:
aggregate memory423.726–426.336MiB; aggregate Docker CPU12.22–21.46% (100%=one
logical core). Total captured log bytes17,966; growth0 bytes over9.141s. The backend
and database were doing startup/verification work; this is neither idle resource
usage nor a sustained-load capacity estimate. An earlier in-drill sample was
434.469MiB/23.60% CPU. The final frontend-only compatible patch rebuild took19.018s;
backend44.223s, migrator3.484s and PostgreSQL3.005s were recorded earlier with cache.
These cached local build times do not predict fresh GitHub runner duration.
Phase13.8's accepted monitoring overhead evidence is reused; no new overhead
comparison or duplicate observability/regression suite is claimed.

Failed attempts remain visible: the initial browser harness omitted Fetch Metadata;
a concurrent authorized context edit tripped a preservation checkpoint; a fresh
cross-cluster encrypted restore exposed missing `stockflow_backup` ACL identity.
Recovery now provisions and validates that NOLOGIN/nonprivileged/no-membership
identity before importing ACLs. This requires no exported role passwords or
relaxed `pg_restore` errors. The failed database stayed quarantined and its import
transaction did not partially commit. Final cross-cluster measurements follow.

**Final drill PASS:** all91 runtime/recovery/preservation checks passed, with no
snapshot mismatch. Trusted HTTPS authentication and authorization, persistent
account lockout, spoof-resistant rate limiting, five independent shared-IP refreshes,
safe retention, encrypted restore, revoked-session rejection and receipt/issue
idempotency all passed. Restored inventory remains15 physical /3 reserved /150 VND
value. All disposable Compose containers/volumes and synthetic keys/archives were
removed; owner PostgreSQL and both existing development Java processes remain up.

| Measurement | Observed local value |
|---|---:|
| Initial transactional backup | 0.524s |
| Initial archive size | 398,453 bytes |
| Initial isolated database restore | 3.036s |
| Initial recovery to authenticated HTTPS | 51.462s |
| Later generation signed encryption | 1.874s |
| Encrypted envelope size | 406,603 bytes |
| Offline decryption/signature/integrity verification | 2.825s |
| Encrypted-copy restore into fresh second cluster | 3.103s |
| Encrypted-copy restore start to authenticated HTTPS | 58.750s |

The last timing includes import and service startup/login, but excludes offline
media retrieval, host provisioning, decryption and incident/operator response.
Small synthetic archives and warm local images are not a production RTO benchmark.
The later encrypted generation includes the additional security-test records and
is not a compression/size comparison against the initial archive.

Remaining gates:21 individually listed High build-tool CVEs (plus5 Medium), missing
historical private-history provenance, genuine replacement-host/disconnected-media
and full-disk-encryption exercises, installed/observed operational schedules and
operator/release approval. No cost, deployment or Phase13.10 acceptance is implied.
