# Local recovery utilities

These are publication copies of the reviewed local investigation, launcher and
recovery checks. They contain code and synthetic fixture definitions, not saved
databases, credentials, private instance manifests or recovery results. Original
scripts and evidence remain under ignored `backend/logs` directories.

Run from the repository root. Entry points require `--execute`; `--help` is safe.
They are manual operator tools, not CI jobs or permission to recover a different
database. Read [the recovery report](../../docs/reports/DEVELOPMENT_RECOVERY_REPORT.md) first.

| Utility | Scope and required private inputs |
|---|---|
| `assess.py` | Docker/filesystem inventory into ignored REC.1 evidence. Reads backup locations without restoring or initializing a database. |
| `investigate-copies.py` | Uses REC.1 inventory and historical fingerprints; copies only unattached anonymous PG16 sources read-only into labeled disposable volumes. PostgreSQL runs only against those copies. |
| `inspect-copy-markers.py` | Reads already-created REC.2 copies with no network/published ports, then stops them. |
| `verify-investigation-preservation.py` | Compares private REC.2 baselines, original resources, source and demo data. |
| `owner-review.py` | Starts only a dedicated `stockflow-prod-ui5r-<instance>` review project from ignored `backend/logs/ui5r/instance.json`, runs the internal synthetic fixture reset, serves the candidate preview, and stops the review stack on exit. |
| `start-development-backend.py` | Requires an existing initialized development DB, private REC.3 instance manifest, current JAR and local Java 21. Uses recorded private configuration and disabled bootstrap after initialization. Refuses invalid project/volume identity. Do not run beside an existing listener on port 8080. |
| `start-development-frontend.py` | Prepares a separate candidate from accepted local assets and starts loopback preview. It deliberately refuses an existing candidate directory; ordinary later preview restart uses Vite directly as documented in the recovery report. |
| `verify-development-api.py` | Creates explicitly synthetic REC.3 verification facts through existing APIs, checkpoints operation identities and logs out test tokens. `--verify-current` reuses the original posting identities. |
| `verify-development-backup.py` | Creates a protected native PG16 backup of the explicitly checked development target, verifies a separate temporary restore, compares 49 fingerprints, and removes only that new verification database. Refuses an existing backup directory. |
| `verify-development-preservation.py` | Reads private baselines, hashes original candidate volumes through read-only helpers and checks production/review preservation. |

`review-reset.py` is an internal helper, not a standalone entry point. It requires
the launcher's explicit synthetic-reset marker, validates the exact project before
stopping its backend, and retains the shared database image/service/private-port
guards. It requires a locally retained synthetic root SQL snapshot. Never supply
an owner-data backup as that fixture. No guard was weakened for publication.

The launcher passes the original process environment to its reset child. Derived
Compose `PROD_*` values stay with Compose so nested preflight continues rejecting
undeclared overrides. Its preview explicitly targets isolated API port 18083 and
uses strict port 5175. This preserves the UI.5.R launcher correction.

Some tools depend on historical private evidence and accepted local artifacts;
a fresh clone does not contain those inputs. Do not fabricate them to make a check
pass. Never change old fingerprint anchors to conceal the clean development reset.
Sensitive subprocess output is withheld. Backup archives and private manifests
remain outside Git, even when a tool reports success.

Do not recreate development, restore over owner data, delete original volumes,
rebuild historical images, modify production, or install certificate trust without
the authorization appropriate to that action. Preserve the 0 VND constraint.

Publication validation covers syntax, explicit execution gating and review of the
copies. It does not claim a new runtime execution of these publication wrappers;
the original local evidence documents the earlier approved executions.
