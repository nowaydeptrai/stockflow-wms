# StockFlow WMS documentation

Start with the [project introduction](../README.md), [local setup](guides/LOCAL_SETUP.md), [attended demo procedure](operations/ATTENDED_DEMO_RUNBOOK.md) and [current acceptance register](release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md).

| Area | Contents and starting points |
| --- | --- |
| [Architecture](architecture/) | [Deployment architecture](architecture/PRODUCTION_ARCHITECTURE.md); [backend design](../backend/docs/ARCHITECTURE.md); [frontend design](../frontend/docs/FRONTEND_ARCHITECTURE.md) |
| [Guides](guides/) | [Local setup](guides/LOCAL_SETUP.md), [deployment](guides/PRODUCTION_DEPLOYMENT_GUIDE.md), [CI/CD](guides/CI_CD_GUIDE.md), [zero-cost plan](guides/ZERO_COST_DEPLOYMENT_PLAN.md) |
| [Operations](operations/) | [Attended demo](operations/ATTENDED_DEMO_RUNBOOK.md), [backup/recovery](operations/BACKUP_AND_RECOVERY_GUIDE.md), [disaster recovery](operations/DISASTER_RECOVERY_RUNBOOK.md), [monitoring](operations/OPERATIONS_AND_MONITORING_GUIDE.md), [CA trust](operations/DEMO_CA_TRUST_PROCEDURE.md), [windowless jobs](operations/WINDOWLESS_DEMO_JOBS.md) |
| [Security](security/) | [Owner decisions](security/TASK13_OWNER_SECURITY_DECISIONS.md), [D09 mitigation/residual findings](security/D09_DEMO_REMEDIATION_REPORT.md), [Node patch verification](security/NODE24_SECURITY_REMEDIATION.md), [deployment security](security/PRODUCTION_SECURITY_DESIGN.md), retained assessments |
| [Testing](testing/) | [Accessibility verification](testing/MANUAL_ACCESSIBILITY_VERIFICATION.md), [dated CI verification record](testing/CI_ACCEPTANCE_VERIFICATION_2026-12-11.txt), [current test commands](guides/LOCAL_SETUP.md#testing) |
| [Reports](reports/) | [Recovery report](reports/DEVELOPMENT_RECOVERY_REPORT.md), [CI investigation](reports/CI_AUDIT_INVESTIGATION.md), [production readiness assessment](reports/PRODUCTION_READINESS_AUDIT.md), [frontend reports](reports/frontend/), [organization move register](reports/REPOSITORY_ORGANIZATION.md) |
| [Release](release/) | [Acceptance register](release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md), [release decisions](release/V1_RELEASE_DECISION_REGISTER.md), [remaining blockers](release/TASK13_REMAINING_BLOCKERS.md), [unpublished v1.0.0 notes](release/RELEASE_NOTES_v1.0.0.md), [roadmap](release/V1_LOCAL_DEMO_ROADMAP.md), [production backlog](release/PRODUCTION_READINESS_BACKLOG.md) |
| [Archive](archive/) | Historical v0.11/v0.12/v0.13 release records and the prior pre-push audit; dated evidence is not current acceptance |

The [backend documentation](../backend/docs/) and [frontend documentation](../frontend/docs/) remain beside their modules; [Postman assets](../backend/postman/) remain with the backend. Repository-root commands in guides still run from the repository root. The [Maven CI bootstrap guide](guides/MAVEN_CI_BOOTSTRAP.md) documents download diagnostics, strict verification, retry boundaries and zero-spend cache controls.

Historical reports preserve their original results, approvals and limitations. Private evidence references are displayed as code paths: ignored logs, credentials, backups and host-local tool instructions are not published or copied into documentation. A historical PASS does not verify a changed candidate. L04, L09, L14 and D06 applicability remain unresolved; green CI alone does not authorize publication or establish Production Ready / fully accepted Local/Demo Ready status.
