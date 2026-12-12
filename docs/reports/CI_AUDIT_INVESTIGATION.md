# CI audit failure — b6ba1b3

Date: 2026-12-10, Asia/Saigon. Budget: **0 VND**.

This investigation records the pre-publication evidence and its original checks.
The final publication review reran **28 audit tests**, all **16 guard checks**,
workflow policy, actionlint and whitespace validation successfully. Two additional
tests cover incomplete prior inventories and invalid retained severities during
database-only follow-ups. See [the final assessment](../security/FINAL_SECURITY_ASSESSMENT.txt)
and [26-finding ledger](../../deployment/final-security-assessment.csv).
Publication of these diagnostics does not resolve the **21 High/five Medium**
findings and does not establish a new hosted CI PASS. Preservation and no-push
statements below describe the earlier investigation, before authorized publication.

**Cause: the vulnerability gate correctly blocked known security findings.**
The generic RuntimeError hid that cause. The proposed fix improves sanitized
diagnostics and failure validation; it does **not** clear the security gate.
The reproduced result remains **BLOCKED: 21 High and five Medium findings**.

## Hosted evidence

[Run 48569160849, attempt 1](https://github.com/nowaydeptrai/stockflow-wms/actions/runs/48569160849)
ran commit `b6ba1b35b8b60580d63f91afc355429e1c8b743b`. Its `validate` job
`149232107804` passed workflow policy, secret scan, all **447 backend tests**
(zero failures/errors/skips), frontend validation, production image builds and
**10 trusted HTTPS smoke checks**. The audit step failed at 21:45:00 Asia/Saigon.
Release packaging and upload were skipped; exact smoke cleanup completed.

Authenticated read-only GitHub API access retrieved the existing logs. Raw logs
were retained only in a new protected local directory, not committed or uploaded.
The original audit step exposes only `audit: FAIL (RuntimeError)`, while its
always-run sanitized summary records:

| Audit | Findings |
|---|---|
| Application npm lockfile | All severity counts zero |
| Container/build audit | 21 High, five Medium; zero Critical/Low/Unknown |

In the exact committed implementation, `container-audit.json` is written only
after all image scans and the backend Java-analysis check complete. These summary
counts therefore identify the final vulnerability-policy rejection, not a
scanner-execution, network, empty-scan, Java-analysis or workflow-wiring failure.
The completed builds and smoke checks do not override that gate.

The original workflow does not publish raw scan JSON on a failed run. Its hosted
summary lacks per-image/CVE attribution, so the exact hosted advisory identities
cannot be independently read from those logs. Counts match Task 13.9; local
reproduction below establishes the preserved reference identities and scope.

## Isolated reproduction and Task 13.9 comparison

The original committed pipeline was copied to a new ignored workspace. A real
Node 24.14.0 / npm 11.6.0 audit used copied `package.json` and `package-lock.json` files; it
returned zero findings without installing packages or rewriting the lockfile.
Seven checksum-verified Task 13.9 runtime/build Trivy reports were replayed through
the original audit function. It raises the original
`Dependency/container security gate failed` RuntimeError with 21 High/five Medium.
This is a deterministic pipeline replay, not a fresh scan of unavailable hosted
images.

A separate **real Trivy 0.69.3 SBOM scan** of the preserved frontend-build
CycloneDX file, using a copy of the preserved vulnerability database, independently
reproduced the same 26 findings. The original cache/reports were not modified.
This is historical-database/SBOM reproduction, not a fresh hosted-image or current
runtime rescan. Its advisory identities match the retained Task 13.9 evidence:

- **21 High:** build-tool `tar` 7.5.24. Recorded fixed versions require tar 8,
  with one finding requiring at least 8.0.2.
- **Five Medium:** two `glob` 13.0.7 findings, two `minimatch` 10.2.5 findings,
  and one additional `tar` finding. Recorded fixes require newer major lines.
- Preserved Task 13.9 runtime scans and the replay have zero runtime findings;
  the blocking reference findings are in `build_frontend` only. This does not
  independently certify the hosted runtime scans or present-day runtime safety.

The patched pipeline was then exercised against the same isolated inputs. It
still fails, now with `BLOCKED / vulnerability_findings`, seven complete component
scans, `build_frontend` identified, and all 21 blocking advisories in its sanitized
preview. Neither a clean result nor a new hosted acceptance is claimed.

Private local evidence is retained under ignored
`backend/logs/ci-audit-investigation`: hosted step/summary metadata, original and
patched pipeline reproductions, the real SBOM result and registry checks.

## Supported remediation assessment

Read-only npm registry checks found the latest compatible minor versions are
tar **7.5.24**, glob **13.0.7**, and minimatch **10.2.6**. The current
[npm 12.2.3 manifest](https://registry.npmjs.org/npm/12.2.3) still declares
`tar ^7.5.22`, `glob ^13.0.6` and `minimatch ^10.2.5`. Merely updating npm does
not provide a vendor-supported tar-8 dependency chain.

An isolated **version-only counterfactual SBOM assessment** of minimatch 10.2.6
still reports both Medium findings and leaves total counts unchanged. It is not
an installed-package compatibility test and was not promoted as a fix.

No supported minimal change established removal of the 21 High findings. The
same-minor/integrity/compatible-dependency checks in the npm build patcher remain
unchanged. No forced major replacement, scanner exception, severity change,
`ignore-unfixed`, build-stage omission or regenerated provenance was applied.
An upstream-compatible fixed npm toolchain, or a separately reviewed/tested
toolchain migration, is still required. Its actual resulting build stages must
be rescanned before this blocker can close. Reference findings remain listed in
[Task 13.9 security evidence](../security/SECURITY_HARDENING_REPORT.md) and the
[component ledger](../../deployment/security-findings-before-after.csv).

## Proposed code changes

- `ci/audit_security.py`: fail-closed report validation; distinct finding/network/
  scanner/timeout/missing-tool failures; complete runtime and build inventories;
  safe per-component counts and bounded package/CVE/version metadata. No raw
  stderr, scanner paths, titles, credentials or tokens enter public diagnostics.
- `ci/pipeline.py`: delegates the audit, prints the fixed safe failure reason and
  requires `PASS` plus a complete audit before release assembly.
- `ci/summary.py`: displays sanitized audit status on failure as well as success.
- `ci/test_audit_security.py` and `ci/verify-guards.py`: targeted privacy, failure,
  packaging and gate tests. The workflow runs the new tests with its policy checks.
- `docs/guides/CI_CD_GUIDE.md`: documents diagnostics and the unchanged blocking policy.

Existing scanner JSON is preserved under unique filenames. A failed scan cannot
consume stale successful output. A database-only follow-up cannot discard build
or npm blockers and requires complete prior evidence. The preview has a 100-row
bound with an explicit truncation flag; the complete finding list still feeds the
gate, so truncation is not suppression.

## Verification and verdict

Targeted audit tests cover clean scans, runtime Critical, build-only/unfixed High,
retained Medium findings, npm High, contradictory npm counts, sanitized network/
scanner errors, timeout, missing tool, malformed/empty reports, missing Java
analysis/build inventory, stale-output avoidance, interrupted/stale PASS refusal, database-only retention and
release-package refusal. Existing CI guard checks run in a new isolated workspace.
**26 targeted audit tests and all 16 existing guard checks pass.** Workflow
policy, actionlint and whitespace checks pass. The always-run summary was verified
against the isolated blocked audit. Application,
browser and image-build regressions that already passed hosted CI were not rerun.

**Verdict: root cause reproduced; diagnostic fix ready for review. Security audit
remains BLOCKED, not PASS.** The 21 High and five Medium reference findings remain
open, along with historical-secret provenance, independent-host recovery,
physical offline media, disk encryption, operational scheduling and other release
acceptance requirements. Original data-loss, image-provenance and accessibility
limitations are unchanged. Full production readiness is not established.

No containers, volumes, images, databases, backups, secrets or historical scan
evidence were replaced or deleted. No prune, commit, push, workflow rerun, release
tag, deployment or Task 14 action. Cost: **0 VND**.

Preservation checks retain nine containers, 49 volumes and nine exact registered
image references; demo business fingerprints, development backup and Task 13.9
scan/SBOM hashes match. Development health remains UP and the frontend returns
HTTP 200. HEAD remains the investigated commit and the staging area is empty.
