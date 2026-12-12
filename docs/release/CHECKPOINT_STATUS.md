# Targeted D09 status - 2026-12-12

The approved local commit is `d99b34a2de82b8f406341904cfac8dde1897c648`. Individual demo DB credentials and demo JWT/session remediation now pass; see [D09 report](../security/D09_DEMO_REMEDIATION_REPORT.md). Old demo passwords/signatures/pre-cutover refreshes are rejected. Development remains stopped/read-only. Current TLS/backup identities and historical assets remain preserved; exact superseded CurrentUser root removal was separately approved and verified after manual Windows confirmation; current/unrelated roots are preserved. Unchanged application passwords and retained development/dormant/recovery identities remain in the D09 residual disposition. D09 residual disposition, owner manual Edge, hosted CI and final acceptance remain open: scoped Task 13 is NO-GO. New documentation is an uncommitted follow-up only; no push, commit/amend, production readiness or Task 14 is authorized. Earlier checkpoints are historical.

# Current approved scope — 2026-12-12

Separate [Local/Demo](LOCAL_DEMO_ACCEPTANCE_REGISTER.md) and [Production](PRODUCTION_READINESS_BACKLOG.md) registers now control acceptance. Production-only resource/scale/SLA gates are explicitly deferred, not verified. CurrentUser public CA installation, fresh encrypted backup and same-host restore passed; ordinary Edge acceptance, D09 disposition, updated candidate approval, hosted CI and final owner acceptance remain open. D09 inventory/planning is approved and prepared; D06A/D06B are individually conditionally accepted for Local/Demo only (review 2026-12-19, expiry 2027-01-11, no production acceptance or automatic extension). The owner is the designated attended operator and acknowledged the runbook. Task 14 is not authorized. D04 dated/perishable operations are explicitly excluded from v1.0.0 Local/Demo, not completed; D01-D03 remain proposed Task 14 priorities. Final [candidate review](TASK13_FINAL_CANDIDATE_REVIEW.md) is prepared; D09/manual Edge, updated-tree approval, hosted CI and final acceptance remain pending. No push is authorized. Older statuses below are historical.

# Current closure status

See [Task 13 closure](TASK13_CLOSURE_REPORT.md). Hosted CI for `0674a00` passed;
the original 26 findings are remediated in the pnpm candidate. The older checkpoint
below is historical and its CVE/remote-CI statements are superseded. Physical
recovery/custody, owner decisions and observed operations remain gates.

# Published development checkpoint

This checkpoint includes Task 13 infrastructure and CI, frontend UI improvements,
the isolated owner-review launcher correction, and clean development recovery.
It is a development checkpoint, not a release or production-readiness approval.

- Clean development acceptance: 42 Flyway migrations, 49 tables, 6 roles and 76
  permissions; targeted authentication, authorization, receipt/replay, independent
  adjustment approval, exact stock/value and browser checks passed. A protected
  development backup passed a separate 49-table restore comparison.
- Original development data was not recovered. The recreated database has a new
  lineage and explicitly synthetic verification records. Historical owner
  fingerprints remain comparison evidence and cannot reconstruct missing rows.
- Nine of nineteen historical image references were available exactly at REC.3
  closure. Ten local artifacts retain runnable content but lack one referenced
  provenance-attestation blob each. No replacement historical provenance is claimed.
- UI acceptance remains conditional. Live screen-reader speech, native zoom/OS
  contrast/physical touch coverage and the stocktaking timing exception remain
  unresolved. Full WCAG 2.2 AA conformance is not established.
- Task 13 blockers remain: 21 High build-tool CVEs, five Medium findings,
  historical-secret provenance, independent-host recovery, physical offline media,
  disk encryption, operational scheduling and remote CI acceptance.

Task 14 is **NOT READY** and has not started. Public release remains **BLOCKED**.
Cost remains **0 VND**. No release tag or deployment is part of this publication.

Detailed results: [development recovery](../reports/DEVELOPMENT_RECOVERY_REPORT.md),
[UI.5.R](../reports/frontend/UI5R_FINAL_REPORT.md), [Task 13 acceptance](../../backend/docs/TASK13_FINAL_ACCEPTANCE_REPORT.md).
Links into ignored `backend/logs` refer to private local evidence, deliberately
excluded from Git; their absence from GitHub is not evidence that those checks ran
in a fresh clone. Credentials, backups, raw logs, instance manifests and original
recovery artifacts remain private. Public utilities are under `scripts/recovery`.
