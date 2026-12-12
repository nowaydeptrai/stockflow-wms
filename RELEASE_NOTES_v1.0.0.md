# StockFlow WMS v1.0.0 — Local/Demo Release

**Unpublished release candidate. Publication BLOCKED by existing release/security gates; no pre-release exception is established.** Prepared 2026-12-12, Asia/Saigon. Not Production Ready or fully accepted Local/Demo Ready.

## Candidate changes

- Verified Windows scheduled jobs invoke pythonw synchronously and suppress console descendants while retaining status, exit-code, schedule, identity and security controls; eight offline regressions are required in CI.
- Completed approved D09 demo remediation is documented, including affected verification and preserved resources. No new remediation or credential changes are included.
- README replaces historical checkpoint prose with project introduction, setup, architecture, features, security, testing, screenshot availability, limitations and proposed roadmap.
- Historical commit/push restrictions are annotated with the owner's current bounded release-workflow authorization.

## Required disclosures

D09 remains OPEN: missing historical secret evidence cannot establish identity, exposure or historical safety. Approved demo DB/JWT/session mitigation and superseded-root removal do not close retained application-password, development/dormant/recovery uncertainty. No historical safety waiver is approved.

D06A (Medium CVE-2023-49092, rsa 0.9.10) and D06B (Low CVE-2025-47736, libsql-sqlite3-parser 0.13.0) remain reported pnpm native build-source inventory findings with unproven executable reachability. Separate Local/Demo-only conditional acceptances require pinned/frozen inputs, isolated builders without owner/production secrets and complete scanning. Review 2026-12-19; expiry 2027-01-11. Reopening conditions and applicable High/Critical gates remain unchanged. See [owner decisions](docs/TASK13_OWNER_SECURITY_DECISIONS.md).

Task 13 remains NO-GO; ordinary Edge manual verification and final owner acceptance are incomplete. Current synthetic REC.3 data does not recover lost original owner data; ten historical image attestations remain missing. Localhost attended synthetic/non-sensitive demonstrations only, no real warehouse reliance or production SLA. Dated-batch/perishable operations are excluded. Returns/reversal remain proposals. Independent-host recovery, offline media, disk encryption, capacity and RPO/RTO remain deferred/unqualified. Accessibility conformance is not established.

## Validation and publication

The release workflow must verify the exact commit through the normal push-triggered hosted CI, including full backend/frontend checks, seven image targets, trusted HTTPS smoke, secret/vulnerability gates and allowlisted packaging. Historical results are not exact-candidate CI results. No tag or GitHub release may imply those gates or final acceptance passed when they have not. Candidate package component versions remain unchanged; v1.0.0 is the intended project release label.

No generated binaries, backups, credentials, private keys, private evidence or raw scanner logs are included. No external deployment, infrastructure expansion, Task 14 work or additional spending is authorized. Additional spending: **0 VND**.
