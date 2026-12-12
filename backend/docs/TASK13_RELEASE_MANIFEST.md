# Current candidate boundary — 2026-12-12

The owner approved separate [Local/Demo](../../docs/release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md) and [Production](../../docs/release/PRODUCTION_READINESS_BACKLOG.md) milestones. Current HEAD is `0674a00463bc68a52055360f1da27d372c3b897c`; the uncommitted closure candidate is identified separately by its exact current source/proposed Git-tree inventory in ignored `backend/logs/task13-owner-approved-decisions-20261212/candidate-manifest.json` (the byte-matching preceding verified candidate remains in `backend/logs/local-demo-ready-20261212/candidate-manifest.json`). It has not been committed, tagged, published, externally deployed or given new hosted CI acceptance. Existing runtime identities and historical archive/attestation gaps are preserved. v1.0.0 Local/Demo Ready is the target, not a released version or production-readiness claim. The manifest below remains historical.

# Task 13 local release manifest - v0.13.0

Prepared 2026-12-10 (Asia/Saigon). **UNPUBLISHED / RELEASE BLOCKED.** This is an
allowlisted documentation review inventory, not deployable release authorization.
Baseline HEAD/v0.12.0: `1f2aadee39918a4ca1543678ef86a7e23ce528ef`. No new release
commit/tag exists. The candidate includes uncommitted/untracked Task13 work; no
remote identity/CI result is implied. Application versions remain backend
`0.0.1-SNAPSHOT` / frontend `0.12.0-rc.1`; v0.13.0 denotes the proposed infrastructure
release. Cost0 VND.

## Acceptance and packaging boundary

Local synthetic deployment PASS; security/supply-chain BLOCKED; remote CI NOT
VERIFIED; public production NOT DEPLOYED/BLOCKED. See [final acceptance](TASK13_FINAL_ACCEPTANCE_REPORT.md).
No build-stage finding is waived. `ci/pipeline.py package` still rejects applicable
High/Critical findings; it was not invoked to assemble a deployable candidate.
Only review documents and sanitized existing metadata are copied into this bundle.

Local ignored outputs: `backend/logs/phase1311/release-docs/` and
`stockflow-v0.13.0-local-review.zip` alongside it. ZIP has15 payload files and
`SHA256SUMS` (16 members), using repository-relative paths. SHA256SUMS covers every
payload, including this manifest; it deliberately does not hash itself. This
manifest's table excludes its own self-hash to avoid circularity. Independent
package/checksum verification and ZIP SHA256 are in private13.11 evidence; no
signature, remote attestation or published download is claimed.

## Allowlisted document/metadata payload

| Repository-relative file | Bytes | SHA256 |
|---|---:|---|
| `README.md` | 10037 | `af10ca95194ad6b2aadd9787b6f86983a301a6a0ff703f178a9f61813fda458e` |
| `docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md` | 65881 | `dc2dbea4d0e81555f89315cfd512316bcd107a918cd08a87b959f97774815a80` |
| `docs/guides/ZERO_COST_DEPLOYMENT_PLAN.md` | 39229 | `a63c533e076f7a1e4b6a6b4550381e8be0994be7ce1fa9cb63b98ce9133c6d62` |
| `docs/security/SECURITY_HARDENING_REPORT.md` | 18384 | `6f28119029c9eda5605689611f40e98dd8a1d99de4734c12fec0859cea1b2fa5` |
| `docs/operations/BACKUP_AND_RECOVERY_GUIDE.md` | 8917 | `2239fb792d97eb86ec0947d719df4d07d38dc26707ecf94c2dc3accda27e5556` |
| `docs/operations/DISASTER_RECOVERY_RUNBOOK.md` | 8747 | `2263579687b844283d630f52f8da9b5f438b6d64573c8a1324b2df76e382345f` |
| `docs/guides/CI_CD_GUIDE.md` | 11963 | `5a149ebcdbc97523d85d8e36ae670d0e6732603204b627ad0d082e6fe13181ca` |
| `docs/operations/OPERATIONS_AND_MONITORING_GUIDE.md` | 13738 | `e45b55583558f18783f3cd3b059bb3cab7ebffd050b4c39012d0ac068507f680` |
| `docs/archive/RELEASE_NOTES_v0.13.0.md` | 3052 | `f4888e017c6093ab3cfb206df207745c348e039c70e5a467360e22d6122238c3` |
| `backend/docs/TASK13_FINAL_ACCEPTANCE_REPORT.md` | 15816 | `31d53a3471d81151a36b215f6ede5f6f4042d05bc973fc58d8c5bc40215b4e25` |
| `backend/docs/TASK13_IMPLEMENTATION_REPORT.md` | 107124 | `59df52e1d64e240194723317a0e1180be304c4385473682ef3361296a3306d20` |
| `deployment/images.lock.json` | 798 | `8406d6c6174ce403c8dd072e94d6ee35d7456ce78840172d91c6798551ec9146` |
| `deployment/phase1310a-security-review.csv` | 5926 | `66bee79d666ca1efb50fb88133665828c490fe47c8755795c3560944593810d5` |
| `deployment/security-findings-before-after.csv` | 439256 | `611213b165efc43ce555c28ead758eb17fea9514bc8e182e92b5811b27e5b979` |

The fifteenth payload is `backend/docs/TASK13_RELEASE_MANIFEST.md` itself, whose
length/hash are recorded only in SHA256SUMS. Files referenced by documentation but
not in this allowlist remain source-only; this ZIP is not a standalone application
or complete offline repository. The assembled bundle's exact membership/lengths/
hashes and no-secret checks are recorded in `release-bundle-result.json` privately.

## Exact runtime identity

IDs below are local Docker image/configuration identities, **not published OCI
registry manifest digests**. Candidate built images have no RepoDigests; the
frontend image is also the ingress/proxy runtime. Existing accepted tags remain.

| Component | Local reference | Image ID | Logical bytes |
|---|---|---|---:|
| backend | `stockflow-security-e98910f52fdf:backend` | `sha256:cdd2a2d804544f72c81460aac36408a9a2c859de4c5fa3bda87560938dab1274` | 440437696 |
| frontend | `stockflow-security-e98910f52fdf:frontend` | `sha256:45f19e2ffbd35dba5e160ab2d81002c78458827c76abb45cfd235b3b15611d69` | 105336652 |
| migrator | `stockflow-security-e98910f52fdf:migrator` | `sha256:288d9ad9c9ceb683816aeb2b43ce9b4ae5557624581b2bb6af5a35fd2dd9be9e` | 440475771 |
| postgres | `stockflow-security-e98910f52fdf:postgres` | `sha256:7ef94893bda74ba3b790dd96554fd47c469a68731e3c1ab9d2d3bec6cc6af88d` | 434850325 |

Source lock: `deployment/images.lock.json`. Running IDs, raw runtime scan IDs,
CycloneDX root identities, RootFS layer digests and build-stage scan IDs reconcile.
Pinned upstream FROM references are recorded in the Dockerfiles; their registry
digests are separate from these locally built IDs. Future signed APK/dependency
metadata updates can change rebuilt bytes; capture new immutable IDs and reverify.
No image rebuild, tag overwrite or registry publication occurred in13.11.

## SBOM/security evidence inventory (private; not payload)

| Accepted runtime SBOM | Components | SHA256 |
|---|---:|---|
| `after-backend.cdx.json` | 172 | `4a24a696a758f931e8fc4222298fb2dc24cdf2a1ebb6ba71f455120cc47c8b35` |
| `after-frontend.cdx.json` | 72 | `d4a0aa0b3e86184d0e895cf38abe2ebb3fe5473719c2c2aeb95c0939365ac02a` |
| `after-migrator.cdx.json` | 172 | `8cab7de1961d589e50af2f5c3207eb13916623f2f42290e5926c4f3e1dc28b20` |
| `after-postgres.cdx.json` | 47 | `1c2aa7c0ad3c6e9055e199a6be38562fcf0c739f8f316d47392b2a34939829c9` |

SBOM/raw scanner records remain under ignored `backend/logs/phase139/`, with
`scan-checksums.json`, runtime/build inventories and DB timestamps. All recorded
hashes were rechecked. Runtime counts are inherited0 at all severities for exact
IDs; compiler stages remain21 High/five Medium. SBOMs do not certify a clean gate.
The sanitized per-finding ledgers in this bundle preserve every open finding.
No new vulnerability scan or latest-advisory guarantee is claimed.

## Withheld/private artifacts

- Exact runtime inspection JAR: 68,170,854 bytes, SHA256
  `0cb5129718804591f7555144e425dcd5b4febb48bc881b6073e443e7b7403fef`. Contains42 migrations; prohibited application paths absent.
  Private inspection only; **not included** in the documentation bundle.
- Historical frontend ZIP: 187,031 bytes, SHA256
  `38eb4e27437e1c595fec7dacbbc8ce9d1d5ecf0b8285b5216e4e806dd33aba68`. Static assets only; preserved, not repackaged.
- Existing111 artifact entries: all hashes valid. The inherited regression log
  referenced by that historical manifest is private evidence, never a release
  payload. Preservation does not imply every old manifest entry is publishable.
- Private portable image archive: 287,596,032 bytes, SHA256
  `1c5092c22e03d9ed24ef55777e81fcf3f64d3b269ab89c2322a777799e091b15`. Same-engine save/load and checksum accepted; not shipped.
- All local DB dumps/encrypted envelopes, authentication files, RSA/TLS/recovery
  keys/passphrases, owner env/configuration, raw logs/scans/browser evidence,
  inspection outputs and private task specifications are excluded.

No whole-workspace/source ZIP is made. New credentials/private-key bodies and
known owner/demo secret bytes are checked in the explicit bundle, with redacted
Gitleaks and safe-path/extension/database-magic/checksum checks. Known public
self-test fixtures in runtime layers remain an exact inherited classification,
not permission to package application keys. Historical secret provenance remains
unresolved even if this documentation bundle has no current findings.

## Source/configuration integrity and reproduction

New verification confirms314 backend and70 frontend source files match accepted
regression snapshots plus checked descriptors/locks. All469 anchored current
runtime/build/test inputs remain unchanged in13.11. The one intentional hygiene
change is `.gitignore`: exact exceptions for the two public shell helpers only;
helper bytes/mounts unchanged, other secret paths remain ignored. README, deployment
and implementation documentation plus the three new release documents changed.
No POM/package-lock/source/version bump was needed.

Initialized local deployment:

```powershell
python deployment/demo.py start
python deployment/demo.py status
python deployment/demo.py stop
```

See [deployment/renewal](../../docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md) and
[portable procedure](../../docs/guides/ZERO_COST_DEPLOYMENT_PLAN.md). New hosts require reviewed
compatible images, fresh external identities, a new project/volume and quarantine-
validated logical restore; no owner development dump/volume belongs in a kit.
Same-engine portable deployment is verified, separate-host recovery is not.

## Future release commands - NOT authorized or executed

Only after every required gate is resolved and the owner explicitly authorizes
staging/commit/tag, prepare an exact reviewed public path list excluding ignored
credentials/evidence. Proposed commands, **do not run while blocked**:

```powershell
# Future explicit owner authorization and clean gates required first.
git add --pathspec-from-file=.temp/owner-reviewed-v0.13.0-paths.txt
git diff --cached --check
git commit -m "Prepare StockFlow WMS v0.13.0 deployment infrastructure"
git tag -a v0.13.0 -m "StockFlow WMS v0.13.0"
```

No path list is generated as implicit staging approval. Never use `git add .`,
force-add env/log/key/backup files or mistake this working-tree manifest for a
committed release. Push/remote Actions/image publication/public deployment need
separate explicit authorization and zero-spend controls.

**Open:**21 High/five Medium build findings, historical-secret provenance,
independent-host recovery, physical offline media, disk encryption, operational
scheduling, remote CI and owner release approval. Stop after13.11; no Task14.
