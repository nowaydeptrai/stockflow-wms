# Task 12 local release candidate manifest

Version **0.12.0-rc.1**, private frontend package; intended release v0.12.0. Prepared 2026-12-09. **Unpublished: no commit, tag, push, deployment or release operation authorized.** See [final acceptance](TASK12_FINAL_ACCEPTANCE_REPORT.md) and [draft notes](../../docs/archive/RELEASE_NOTES_v0.12.0.md).

## Artifacts and integrity

Local ignored output directory: `backend/logs/phase1212/release/`.

| Artifact | Bytes | SHA-256 |
| --- | ---: | --- |
| stockflow-frontend-v0.12.0-rc.1.zip | 187031 | `38eb4e27437e1c595fec7dacbbc8ce9d1d5ecf0b8285b5216e4e806dd33aba68` |
| frontend/package-lock.json | 120365 | `5352cdb2a2f565ec1adfdb5d28725fbd8666646cdb02d9d33ac1ce4775dabd72` |
| Inherited backend/logs/task12-security-regression.log | 1015530 | `728f2099266efb13f40cbd21e9fcd0afc7e54d81185628d246b405250574257f` |

`checksums.json` records all 29 dist files, frontend source and explicit build configuration hashes, artifact lengths and Node version. `SHA256SUMS.txt` records dist and artifact hashes. The ZIP contains only the production dist root (index.html/assets/public files), without source briefs, credentials, environments, logs, certificates, recovery profiles or a backend executable. It is a frontend deployment input, not a complete production deployment. ZIP timestamps may change upon repackaging; these hashes identify this exact local candidate. No source archive containing ignored files was made.

Rebuild with Node 24 from frontend: `npm ci`, `npm run typecheck`, `npm run lint`, `npm test`, `npm run build`. Package from the repository root:

```powershell
Compress-Archive -Path frontend/dist/* -DestinationPath backend/logs/phase1212/release/stockflow-frontend-v0.12.0-rc.1.zip -Force
node frontend/scripts/manifest-release.mjs
Get-FileHash backend/logs/phase1212/release/stockflow-frontend-v0.12.0-rc.1.zip -Algorithm SHA256
```

Rebuilding/repackaging creates a new local artifact; review regenerated hashes. Existing ignored environments/keys must be retained. Versions and source provenance come from the working tree; no clean Git release commit exists yet.

## Verification records

- Mapping audit: `backend/logs/phase1212/handler-inventory.json`; 160 unique mappings, no omissions.
- Unchanged backend: `backend-source-before.json` and `backend-source-after.json` under the same directory. The accepted 441-test log above is inherited.
- New frontend: `backend/logs/task12-phase1212-unit.json`, `task12-phase1212-edge.json`, `task12-phase1212-dependency-audit.json`.
- New live production journeys: `backend/logs/task12-phase1212-{catalog,inventory,purchasing,sales,operations,stocktaking,reports,administration,security}-live.json`.
- Controlled performance, raw/gzip file sizes and screenshots: `backend/logs/phase1212/after-performance.json` and sanitized PNGs alongside it.
- Persistent read-only preservation: `backend/logs/task12-phase1212-preservation-before.txt` and `task12-phase1212-preservation-after.txt`; metadata and final cleanup summary under `backend/logs/phase1212/`.

Evidence paths are local and ignored, not published downloads. Historical Phase 12.11 evidence remains intact. The owner's Phase 12.9 persistent report-read evidence is inherited and was not repeated.

## Acceptance gates

Frontend release acceptance requires all final checks to pass, exact financial/identifier preservation, no unresolved Critical/High security or integrity defect, all 47 business fingerprints preserved and verification resources cleaned. Medium operational restrictions require owner acceptance. Publishing/tagging requires explicit owner approval. Production additionally requires Task 13 infrastructure/system acceptance and the applicable v1.0 product gates listed in the final report. This manifest makes no production capacity claim.
