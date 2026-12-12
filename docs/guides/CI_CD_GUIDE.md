> Approved scope (2026-12-12): [Local/Demo](../release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md) and [Production](../release/PRODUCTION_READINESS_BACKLOG.md) have separate registers. Hosted run 48605814651 verifies only HEAD `0674a004`; new uncommitted closure/retention changes require their own candidate identity and affected checks. Operations/CA suites remain mandatory in CI; no security threshold is reduced. Current source secret checks do not resolve unavailable historical evidence. Commit/push/publication/hosted closure CI require separate approval; none is triggered by this documentation.

# GitHub Actions CI and controlled local delivery

## Frontend toolchain remediation candidate

The frontend builders now start with pinned Alpine 3.24 and its signed Node 24 LTS
package, without npm, Yarn or Corepack. A checksum-pinned bootstrap installs the
complete supported pnpm 12.28.0 distribution, its native executable and its upstream
Rust source dependency inventory. No bundled build helpers are removed or replaced.
CI installs the same distribution and uses frozen `pnpm-lock.yaml` installs.
The legacy npm lockfile and patcher remain as migration evidence, outside the active
install flow. Application package/version pairs are unchanged.

The dependency gate runs `pnpm audit --json --audit-level high`. Its existing
`npm-audit.json`, `npm_counts` and failure-reason names remain for report consumer
compatibility. The audit accepts pnpm's advisory response and fails closed on
contradictory High/Critical counts. Every runtime and actual build-stage image still
receives the complete Trivy severity scan. The frontend build additionally requires
Rust dependency analysis; missing native-tool inventory blocks acceptance.

Native-tool source inventories can conservatively include dependencies not linked
into the executable. Retain their findings and distinguish them from proven
runtime exploitability. No hosted CI PASS is established by local remediation.
See [the candidate report](../security/FRONTEND_TOOLCHAIN_REMEDIATION.txt),
[per-CVE before/after ledger](../../deployment/frontend-toolchain-findings.csv) and
[sanitized results](../../deployment/frontend-toolchain-remediation.json). The candidate
has zero High/Critical across the seven production components, with one different
Medium and one Low retained in the native-tool source inventory. The same distinct
advisories appear in the development builder; its runtime scan is clean.

## Audit failure diagnostics

The audit stage distinguishes `BLOCKED / vulnerability_findings` from scanner,
network, timeout, malformed-report and missing-tool failures. Its allowlisted
`audit-status.json` reports runtime/build scope, per-component severity counts and
a bounded preview of blocking advisory metadata. The always-run summary displays
this report even when release packaging/upload is skipped; raw logs remain private.
All findings still feed the unchanged High/Critical gate, including unfixed and
build-only findings. Preview truncation never truncates gate input.

Release assembly requires both audit status `PASS` and a complete container audit.
A database-only follow-up requires a complete prior audit and retains the prior
build/dependency blockers. Scanner JSON files use unique names so failed reruns
cannot reuse stale output or overwrite the earlier scanner report.

Targeted checks: `python -m unittest discover -s ci -p test_audit_security.py`.
See [the b6ba1b3 investigation](../reports/CI_AUDIT_INVESTIGATION.md): the hosted failure is a
correct security block, not permission to waive the 21 High build-tool findings.
The f19eae4 baseline's 21 High and five Medium npm build-tool findings are documented in
[the final assessment](../security/FINAL_SECURITY_ASSESSMENT.txt) and
[the individual CVE ledger](../../deployment/final-security-assessment.csv).
The candidate passes 32 audit tests, three adversarial bootstrap tests and the
original 16 guard checks locally. Publication review adds a pnpm consistency
guard (17 total). This does not establish a new hosted CI PASS.

Historical Phase13.9 baseline: CI builds the patched PostgreSQL candidate once and uses that
same image for the full447-test Testcontainers stage and Compose smoke. Container
auditing now includes every runtime image and the actual cached Java compiler /
frontend build stages. The current local candidates have0 runtime Critical/High,
but21 High build-tool CVEs remain and the unchanged gate blocks release. Compatible
tar/glob patches are exact checksum pinned; unsupported major overrides are not
accepted. See [the hardening report](../security/SECURITY_HARDENING_REPORT.md) for individual
findings and evidence. Workflow syntax/policy and representative stages were
verified locally; no remote Actions run or public deployment is claimed.

Phase 13.7 defines automation; it does **not** certify a successful GitHub Actions
run or authorize publication/deployment. No workflow has been pushed or remotely
executed in this phase. Phase 13.6 remains **CONDITIONAL PASS**, with encrypted
offline-copy, disk-encryption/replacement-host recovery and schedule activation
gates unresolved. Its historical evidence remains in the implementation report.

## Workflow structure

`.github/workflows/ci.yml` validates main-branch pushes and pull requests, and is
reusable by the manual release workflow. Main pushes plus PR-only branch validation
avoid running duplicate branch-push and PR pipelines for the same contribution.
One standard `ubuntu-24.04` runner executes these stages once; no matrix:

1. Read-only full-history checkout without persisted credentials; Temurin Java 21
   and Node 24 setup. Install actionlint 1.7.11, Gitleaks 8.30.0 and Trivy 0.69.3
   from reviewed platform-specific URLs with checked-in SHA-256 verification.
2. actionlint YAML/expression validation plus repository workflow security/resource
   policy checks. All external actions use 40-character immutable commit references.
3. Default Gitleaks rules on full reachable Git history and the current source tree,
   with complete redaction and no inline allow-comment bypass. Generated logs,
   dependencies and build outputs are excluded from the current-source export;
   history is independently scanned without those path exclusions.
4. A single Maven wrapper `verify` run compiles/packages the application and runs
   the complete regression suite, including PostgreSQL16 Testcontainers, migrations,
   authentication, permissions and transactional integration. Docker availability
   is mandatory; zero/missing/skipped/failed tests are rejected. No external database
   URLs or owner credentials are provided. JDK/test heap usage is bounded.
5. A single pinned `pnpm install --frozen-lockfile`, TypeScript check, ESLint, Vitest, Vite production build and
   selected Chromium tests. Chromium OS dependencies are installed on the runner.
   The seven selected cases cover sessions, workspace permissions, four economic
   posting recovery flows and stale-term recovery. The existing forced Edge restart
   case hardcodes Windows/HTTPS and remains in its accepted Edge suite, outside
   this Linux selection. Browser traces, video and screenshots are disabled.
6. Build backend, static frontend and migrator production images under unique local
   candidate tags, using the accepted Dockerfiles/digests; never log in or push.
   Application compilation inside image builds is required image verification;
   it does not repeat the regression/unit suites.
7. Production Compose model/preflight and fresh synthetic database smoke with
   independent file secrets, migration/runtime role separation, trusted HTTPS
   chain/hostname validation, login, authenticated/anonymous API access, cookie and
   CSRF checks, private database/backend ports and ordinary non-bootstrap restart.
   Only uniquely labelled project resources are eligible for cleanup; cleanup also
   runs on failure. A hosted runner is disposable if forcibly cancelled before cleanup.
8. npm dependency audit, Trivy OS/application/JAR dependency vulnerability analysis
   of backend/frontend/migrator and pinned PostgreSQL image. The proxy reuses the
   frontend image. Any High/Critical finding, including unfixed findings, fails the
   gate; scanner/network/empty-result failures also fail. No automatic fixes,
   broad ignores or speculative vulnerability waivers are applied.
9. After every gate passes, assemble a versioned JAR, static frontend tarball,
   sanitized validation metadata and SHA-256 checksums, keyed to the tested commit.
   Release assembly also requires the full backend scope and at least the accepted
   441 tests; representative local subsets cannot generate an eligible release.
   Validate the resource allowlist and a 100 MiB total payload ceiling before upload.

Raw subprocess logs, Surefire XML, scanner payloads, credentials, private keys,
database archives, browser profiles and source trees are never uploaded. Logs are
captured in ignored local directories and only safe counts reach the job summary.
The release JAR rejects prohibited application resource filenames; frontend output
has an explicit resource-extension allowlist. Source secret scans remain necessary:
filename checks alone cannot identify arbitrary credentials embedded in code.

## Security boundaries and manual release review

The CI token has only `contents: read`; fork PRs receive no repository secrets.
There is no `pull_request_target`, privileged self-hosted runner, OIDC, registry
write token, production secret, deployment connection or remote database access.
Untrusted PR code still executes arbitrary build logic inside its disposable
GitHub-hosted runner with Docker; it must never run on the owner's development host.
Review workflow/tool-lock/security-policy changes as privileged supply-chain changes.
Validate upstream commits/releases and checksums before updating pins.

`release-review.yml` is **workflow_dispatch only**, main branch/public repository
only, and calls the same CI once. Its review job is disabled unless
`LOCAL_DELIVERY_GATE_ENABLED=true` is explicitly configured. Before enabling it,
the owner must configure the `local-delivery-review` GitHub Environment with required
reviewers, prevention of self-review, main-only deployment restrictions and disabled
administrator bypass. GitHub pauses the job for that environment approval. The
read-only gate then verifies reviewer/self-review/bypass rules through the API;
absent/unreadable protection fails closed. No protection settings were changed here.
Only that job adds `actions: read`; it receives no production credentials.

Even an approved job **records a reviewed candidate only**. There is no SSH, cloud,
registry publication or deployment command. Owner-reviewed local delivery remains
the documented production procedure: verify checksums/commit, reproduce the images,
review migrations/security/recovery blockers, back up the isolated production DB,
then use guarded startup. Keep prior image/configuration references; rollback only
to a schema-compatible image. Incompatible rollback requires the dedicated
[disaster recovery runbook](../operations/DISASTER_RECOVERY_RUNBOOK.md). Never replace posting
UUIDs to work around uncertainty, and never restore into owner persistent data.

## Cost, caching and bounds

Checked 2026-12-10 against [GitHub Actions billing](https://docs.github.com/en/billing/concepts/product-billing/github-actions)
and [billing/usage](https://docs.github.com/en/actions/concepts/billing-and-usage):
standard GitHub-hosted runners for public repositories are free. Private usage,
artifact and cache storage have account-specific included allowances and possible
charges. No paid service/runner is required or authorized. Private-repository jobs
are deliberately skipped; this is **not** a successful validation for private use.

To preserve strict 0 VND, cross-run Maven/npm caching and artifact uploads default
to **off** until `CI_ZERO_SPEND_CONFIRMED=true` is set by the owner after reviewing
the account's current storage allowance, cache cap, retention and stop-spend budget
controls. Do not enable paid overage. No account/billing/repository settings were
changed here. Confirm actual visibility and allowances before first publication.
Fresh public Linux execution remains available without these optional storage features.

When enabled, setup-java/setup-node cache only dependency downloads keyed by
`backend/pom.xml` and `frontend/package-lock.json`; never cache target/dist, secrets,
Docker volumes, scanner findings or owner configuration. No Docker registry cache
or large image artifact is exported. Uploaded artifacts have unique commit/attempt
names, maximum 100 MiB before compression, three-day retention and no hidden files.
Delete unneeded artifacts/manage existing account storage before exhausting free
allowances. Do not store backups as Actions artifacts.

The pipeline timeout is 45 minutes with bounded stage timeouts; newer same-PR/ref
runs cancel stale CI work. Release review is serialized without cancellation.
Estimated first hosted run: **15–30 minutes**; warm dependency caches: **8–18 minutes**.
These are planning estimates, not measurements or GitHub guarantees. Measure actual
runner time after owner-approved publication. No scheduled or billable workflow was run.

## Local verification and remaining gates

Use the existing tools from the repository root:

```text
python ci/install-tools.py --dest .temp/ci-tools actionlint gitleaks trivy
.temp/ci-tools/actionlint -shellcheck=
python ci/validate-policy.py
python ci/local-verify.py
```

On Windows, use `.exe` for actionlint. The local helper can select an existing
Node24 binary directory with `CI_NODE_BIN`;
otherwise it uses the existing per-user runtime when available, then PATH. These
local helpers do not install or replace the owner's Node installation. The helper
copies required public inputs into a new ignored `.temp/phase137-work-*` directory, including the persistence
test's authorization-matrix document. It never copies owner environment files,
keys, accepted target/dist artifacts or volumes. Run build/test stages there, not
against accepted owner artifacts. `local-followup.py` resumes corrected browser/
secret stages in that exact guarded disposable copy; initial failure evidence stays.
The owner preservation script is **local only**, never invoked in Actions.

Executed local evidence is in ignored `backend/logs/phase137/`. The initial missing
document fixture and browser harness assumptions were corrected without changing
application/test source. The Gitleaks generic-key match is one deterministic public
idempotency UUID in `session.test.ts`; `ci/gitleaks.toml` permits **only that exact
value AND exact file suffix**, retaining all default rules. This is not a waiver of
credentials or the original unavailable historical secret-scan report/blocked commit.
The complete publication-eligible working-tree export additionally flags the
Phase13.1 image verifier's four header-only PEM marker literals. Classification
requires its exact LF-normalized source SHA-256, exact path/rule and line39; any
other source change is not waived. It contains no key body. This is separate from
the inherited seven public GnuTLS library self-test fixtures and from historical
unavailable findings. Sixteen focused guard checks include refusal of a changed
marker source. The local-only `scan-working-tree.py` covers all Git-listed current
publication inputs while excluding ignored owner secrets/artifacts.

Current container vulnerability findings block release/CI success. Preserve them
and assess/remediate separately with reviewed image updates; accepted image tags
and artifacts were not replaced. Phase13.6 encryption/offline recovery/host-loss/
schedule gates remain unresolved. Actual remote workflow execution, Linux hosted
behavior, environment approvals and owner account storage controls remain unverified.
No publication, image push, public deployment or Phase13.8 work is authorized here.
