# Repository organization register

This documentation-only organization starts from verified commit `4902e2e1f733feb453ae06a70aad321df3e3fb7e`. Its [hosted CI](https://github.com/nguyentandung-dev/stockflow-wms/actions/runs/48952939094) passed 447 backend tests, frontend verification, seven image targets/scans, trusted HTTPS smoke and packaging. Historical results do not verify the organization commit; its own hosted CI remains required.

## Root inventory and scope

The tracked GitHub root changes from **38 files to 5**. All **33 root documentation/report files** move into `docs/`; **nine existing flat docs** move into the same categories, for **42 Git-aware file moves**. The remaining root files are `.env.example`, `.gitignore`, `README.md`, `docker-compose.yml` and `docker-compose.production.yml`. Root source/tool directories stay `.github/`, `backend/`, `ci/`, `deployment/`, `docs/`, `frontend/` and `scripts/`. No license is added or changed.

Ignored local task specifications, environment files, credentials, backups and private evidence are outside the GitHub file count and remain untouched. Module-specific backend/frontend documentation stays beside its code, preserving required build/test paths such as `backend/docs/AUTHORIZATION_MATRIX.md`.

## Move register

Old paths are historical identifiers; new destinations are navigable below. Git history records the renames; reports are preserved rather than replaced with acceptance claims.

| Previous repository path | Current document |
| --- | --- |
| `PRODUCTION_ARCHITECTURE.md` | [docs/architecture/PRODUCTION_ARCHITECTURE.md](../architecture/PRODUCTION_ARCHITECTURE.md) |
| `CI_CD_GUIDE.md` | [docs/guides/CI_CD_GUIDE.md](../guides/CI_CD_GUIDE.md) |
| `PRODUCTION_DEPLOYMENT_GUIDE.md` | [docs/guides/PRODUCTION_DEPLOYMENT_GUIDE.md](../guides/PRODUCTION_DEPLOYMENT_GUIDE.md) |
| `ZERO_COST_DEPLOYMENT_PLAN.md` | [docs/guides/ZERO_COST_DEPLOYMENT_PLAN.md](../guides/ZERO_COST_DEPLOYMENT_PLAN.md) |
| `BACKUP_AND_RECOVERY_GUIDE.md` | [docs/operations/BACKUP_AND_RECOVERY_GUIDE.md](../operations/BACKUP_AND_RECOVERY_GUIDE.md) |
| `DISASTER_RECOVERY_RUNBOOK.md` | [docs/operations/DISASTER_RECOVERY_RUNBOOK.md](../operations/DISASTER_RECOVERY_RUNBOOK.md) |
| `OPERATIONS_AND_MONITORING_GUIDE.md` | [docs/operations/OPERATIONS_AND_MONITORING_GUIDE.md](../operations/OPERATIONS_AND_MONITORING_GUIDE.md) |
| `docs/ATTENDED_DEMO_RUNBOOK.md` | [docs/operations/ATTENDED_DEMO_RUNBOOK.md](../operations/ATTENDED_DEMO_RUNBOOK.md) |
| `docs/DEMO_CA_TRUST_PROCEDURE.md` | [docs/operations/DEMO_CA_TRUST_PROCEDURE.md](../operations/DEMO_CA_TRUST_PROCEDURE.md) |
| `docs/WINDOWLESS_DEMO_JOBS.md` | [docs/operations/WINDOWLESS_DEMO_JOBS.md](../operations/WINDOWLESS_DEMO_JOBS.md) |
| `FINAL_SECURITY_ASSESSMENT.txt` | [docs/security/FINAL_SECURITY_ASSESSMENT.txt](../security/FINAL_SECURITY_ASSESSMENT.txt) |
| `TARGETED_SECURITY_ASSESSMENT_2026-12-11.txt` | [docs/security/TARGETED_SECURITY_ASSESSMENT_2026-12-11.txt](../security/TARGETED_SECURITY_ASSESSMENT_2026-12-11.txt) |
| `FRONTEND_TOOLCHAIN_REMEDIATION.txt` | [docs/security/FRONTEND_TOOLCHAIN_REMEDIATION.txt](../security/FRONTEND_TOOLCHAIN_REMEDIATION.txt) |
| `PRODUCTION_SECURITY_DESIGN.md` | [docs/security/PRODUCTION_SECURITY_DESIGN.md](../security/PRODUCTION_SECURITY_DESIGN.md) |
| `SECURITY_HARDENING_REPORT.md` | [docs/security/SECURITY_HARDENING_REPORT.md](../security/SECURITY_HARDENING_REPORT.md) |
| `docs/D09_DEMO_REMEDIATION_REPORT.md` | [docs/security/D09_DEMO_REMEDIATION_REPORT.md](../security/D09_DEMO_REMEDIATION_REPORT.md) |
| `docs/TASK13_OWNER_SECURITY_DECISIONS.md` | [docs/security/TASK13_OWNER_SECURITY_DECISIONS.md](../security/TASK13_OWNER_SECURITY_DECISIONS.md) |
| `docs/NODE24_SECURITY_REMEDIATION.md` | [docs/security/NODE24_SECURITY_REMEDIATION.md](../security/NODE24_SECURITY_REMEDIATION.md) |
| `CI_ACCEPTANCE_VERIFICATION_2026-12-11.txt` | [docs/testing/CI_ACCEPTANCE_VERIFICATION_2026-12-11.txt](../testing/CI_ACCEPTANCE_VERIFICATION_2026-12-11.txt) |
| `docs/MANUAL_ACCESSIBILITY_VERIFICATION.md` | [docs/testing/MANUAL_ACCESSIBILITY_VERIFICATION.md](../testing/MANUAL_ACCESSIBILITY_VERIFICATION.md) |
| `CI_AUDIT_INVESTIGATION.md` | [docs/reports/CI_AUDIT_INVESTIGATION.md](CI_AUDIT_INVESTIGATION.md) |
| `DEVELOPMENT_RECOVERY_REPORT.md` | [docs/reports/DEVELOPMENT_RECOVERY_REPORT.md](DEVELOPMENT_RECOVERY_REPORT.md) |
| `PRODUCTION_READINESS_AUDIT.md` | [docs/reports/PRODUCTION_READINESS_AUDIT.md](PRODUCTION_READINESS_AUDIT.md) |
| `FRONTEND_UI_UX_AUDIT.md` | [docs/reports/frontend/FRONTEND_UI_UX_AUDIT.md](frontend/FRONTEND_UI_UX_AUDIT.md) |
| `FRONTEND_UI_UX_FINAL_ACCEPTANCE_REPORT.md` | [docs/reports/frontend/FRONTEND_UI_UX_FINAL_ACCEPTANCE_REPORT.md](frontend/FRONTEND_UI_UX_FINAL_ACCEPTANCE_REPORT.md) |
| `FRONTEND_UI_UX_IMPLEMENTATION_REPORT.md` | [docs/reports/frontend/FRONTEND_UI_UX_IMPLEMENTATION_REPORT.md](frontend/FRONTEND_UI_UX_IMPLEMENTATION_REPORT.md) |
| `FRONTEND_UI_UX_IMPROVEMENT_PLAN.md` | [docs/reports/frontend/FRONTEND_UI_UX_IMPROVEMENT_PLAN.md](frontend/FRONTEND_UI_UX_IMPROVEMENT_PLAN.md) |
| `UI5R_FINAL_REPORT.md` | [docs/reports/frontend/UI5R_FINAL_REPORT.md](frontend/UI5R_FINAL_REPORT.md) |
| `CHECKPOINT_STATUS.md` | [docs/release/CHECKPOINT_STATUS.md](../release/CHECKPOINT_STATUS.md) |
| `LOCAL_DEMO_ACCEPTANCE_REGISTER.md` | [docs/release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md](../release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md) |
| `PRODUCTION_READINESS_BACKLOG.md` | [docs/release/PRODUCTION_READINESS_BACKLOG.md](../release/PRODUCTION_READINESS_BACKLOG.md) |
| `TASK13_CLOSURE_PLAN.md` | [docs/release/TASK13_CLOSURE_PLAN.md](../release/TASK13_CLOSURE_PLAN.md) |
| `TASK13_CLOSURE_REPORT.md` | [docs/release/TASK13_CLOSURE_REPORT.md](../release/TASK13_CLOSURE_REPORT.md) |
| `TASK13_REMAINING_BLOCKERS.md` | [docs/release/TASK13_REMAINING_BLOCKERS.md](../release/TASK13_REMAINING_BLOCKERS.md) |
| `V1_RELEASE_DECISION_REGISTER.md` | [docs/release/V1_RELEASE_DECISION_REGISTER.md](../release/V1_RELEASE_DECISION_REGISTER.md) |
| `RELEASE_NOTES_v1.0.0.md` | [docs/release/RELEASE_NOTES_v1.0.0.md](../release/RELEASE_NOTES_v1.0.0.md) |
| `docs/TASK13_FINAL_CANDIDATE_REVIEW.md` | [docs/release/TASK13_FINAL_CANDIDATE_REVIEW.md](../release/TASK13_FINAL_CANDIDATE_REVIEW.md) |
| `docs/V1_LOCAL_DEMO_ROADMAP.md` | [docs/release/V1_LOCAL_DEMO_ROADMAP.md](../release/V1_LOCAL_DEMO_ROADMAP.md) |
| `PRE_PUSH_AUDIT.md` | [docs/archive/PRE_PUSH_AUDIT.md](../archive/PRE_PUSH_AUDIT.md) |
| `RELEASE_NOTES_v0.11.0.md` | [docs/archive/RELEASE_NOTES_v0.11.0.md](../archive/RELEASE_NOTES_v0.11.0.md) |
| `RELEASE_NOTES_v0.12.0.md` | [docs/archive/RELEASE_NOTES_v0.12.0.md](../archive/RELEASE_NOTES_v0.12.0.md) |
| `RELEASE_NOTES_v0.13.0.md` | [docs/archive/RELEASE_NOTES_v0.13.0.md](../archive/RELEASE_NOTES_v0.13.0.md) |

## Reference and navigation integrity

Before moving files, an inventory identified root-path mentions in 38 tracked files, direct script consumers and all Markdown file-link targets. The initial move pass updated references in 41 files. The recovery utility `scripts/recovery/investigate-copies.py` now reads the same report at `docs/reports/DEVELOPMENT_RECOVERY_REPORT.md`; its execution guard and recovery operations are unchanged. It was inspected and parsed, not executed against preserved data. Root-only Task 13 ignore exceptions are removed because those public documents now live below `docs/release/`; private root task specifications remain ignored.

The link audit also found 458 hyperlinks to ignored private evidence plus two historical host-local instruction hyperlinks. Their labels and exact evidence identifiers are preserved as non-clickable code paths, not copied, deleted or published. This repairs GitHub navigation while retaining the distinction between public reports and private evidence. Current branch links are updated; immutable commit URLs retain their historical targets.

The concise root README links to the new documentation index. Full key/configuration/bootstrap instructions and verification prerequisites are retained in `docs/guides/LOCAL_SETUP.md`. No verified publication-approved screenshots are available, so decorative assets are not presented as UI evidence.

The new offline documentation check resolves public file/directory links and heading anchors against Git-visible paths. Existing ignored local evidence cannot make a broken public link pass. Regression cases cover relative/image/reference links, private evidence, missing targets/anchors, repository traversal, code examples and external URLs. CI requires the checker and its tests; policy/omission guards protect both additions. Existing vulnerability, secret, build, smoke, release and zero-spend controls are retained.

## Acceptance and verification boundary

L04 ordinary Edge verification, L09 historical-secret disposition, L14 final scoped Task 13 owner acceptance and D06 applicability remain unresolved. The Medium RSA and Low parser native build-source findings remain reported under their original conditional controls/dates; no silent acceptance or extension is recorded. Production limitations and historical data/provenance losses remain disclosed. No release/pre-release, Task 14 work, credential action, infrastructure expansion or cleanup is part of this change. Additional spending: **0 VND**.

Affected local tests, policy/guard/actionlint checks, source/history secret scans, documentation links and exact-commit hosted CI must validate the final candidate. No historical report PASS substitutes for a current result. Private scan output and the pre-move reference inventory remain in ignored verification storage.
