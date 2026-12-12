# StockFlow WMS v1.0.0 — Local/Demo Release

**Unpublished release candidate. Publication BLOCKED by existing release/security gates; no pre-release exception is established.** Prepared 2026-12-12, Asia/Saigon. Not Production Ready or fully accepted Local/Demo Ready.

## Candidate changes

- Verified Windows scheduled jobs invoke pythonw synchronously and suppress console descendants while retaining status, exit-code, schedule, identity and security controls; eight offline regressions are required in CI.
- Completed approved D09 demo remediation is documented, including affected verification and preserved resources. No new remediation or credential changes are included.
- README replaces historical checkpoint prose with project introduction, setup, architecture, features, security, testing, screenshot availability, limitations and proposed roadmap.
- Historical commit/push restrictions are annotated with the owner's current bounded release-workflow authorization.

## CI repair and verification boundary

The unchanged retry of candidate `93e2667adaae0ccadb132eeb4b8cf901ed83ad37` (run 48948586309, attempt 2) passed all 447 backend tests, all frontend stages and secret scans. It then failed during image builds; smoke, vulnerability gates and packaging did not execute. The original Maven bootstrap fetch incident cleared without a Maven version change. Its precise HTTP/TLS cause is unavailable because raw Maven output was not published; a valid URL, official SHA-512 match and successful cold Linux bootstrap rule out a persistently invalid distribution or reproduced Linux incompatibility.

Cold-image investigation reproduced Alpine's moving-index failure: `apk add nodejs=24.22.3-r0` cannot select the pinned package after the index advances to 24.24.0-r0. The repair installs the same original Alpine-signed 24.22.3-r0 APK through an exact HTTPS URL and architecture-specific SHA-256 pins, retaining normal APK signature verification. Both frontend Dockerfiles share the installer. x86-64 installation and tamper refusal were executed; aarch64 package bytes are pinned but ARM execution is not claimed. The Maven distribution now also enforces its verified SHA-256 without changing version 3.10.1. No dependencies, base-image pins, pnpm inputs or vulnerability gates are relaxed. Complete hosted verification remains required for the commit containing this repair; earlier passes do not certify later bytes.

Publication remains blocked independently of technical CI by the [Local/Demo acceptance rule](LOCAL_DEMO_ACCEPTANCE_REGISTER.md#acceptance-rule): L04 requires actual ordinary Edge HTTPS login/refresh/read/logout/protected-route denial, L09 requires D09 residual security disposition, and L14 requires final scoped Task 13 owner acceptance. The additional v1 scope/usability/accessibility/artifact-manifest criteria also remain unaccepted. Existing policy provides no pre-release exception to those security and acceptance gates. The conditional instruction to publish does not supply their missing acceptance. This note is prepared for review and remains unpublished; no tag is created while these requirements are unmet.

## Authorized Node 24 security update

The owner explicitly authorized the Node patch upgrade on 2026-12-12 after candidate `bac1d4e983a4b07cf0f1a145b472fd5e6aad2180` passed 447 hosted backend tests, frontend checks, seven image builds and 10 trusted HTTPS smoke checks but was correctly blocked by four High Node findings. Node is now pinned to **24.24.0** in CI and **24.24.0-r0** in the shared signed-APK installer. Earlier text preserving Node 24.22.3 describes the prior repair boundary and is superseded only for this authorized patch upgrade. Maven, pnpm, application lockfiles, base-image digests and all security gates remain unchanged. See [official sources, checksums and acceptance path](../security/NODE24_SECURITY_REMEDIATION.md). This update requires its own complete exact-commit hosted verification; no prior run is reused as an exact-commit pass.

## Required disclosures

D09 remains OPEN: missing historical secret evidence cannot establish identity, exposure or historical safety. Approved demo DB/JWT/session mitigation and superseded-root removal do not close retained application-password, development/dormant/recovery uncertainty. No historical safety waiver is approved.

D06A (Medium CVE-2023-49092, rsa 0.9.10) and D06B (Low CVE-2025-47736, libsql-sqlite3-parser 0.13.0) remain reported pnpm native build-source inventory findings with unproven executable reachability. Separate Local/Demo-only conditional acceptances require pinned/frozen inputs, isolated builders without owner/production secrets and complete scanning. Review 2026-12-19; expiry 2027-01-11. Reopening conditions and applicable High/Critical gates remain unchanged. See [owner decisions](../security/TASK13_OWNER_SECURITY_DECISIONS.md).

Task 13 remains NO-GO; ordinary Edge manual verification and final owner acceptance are incomplete. Current synthetic REC.3 data does not recover lost original owner data; ten historical image attestations remain missing. Localhost attended synthetic/non-sensitive demonstrations only, no real warehouse reliance or production SLA. Dated-batch/perishable operations are excluded. Returns/reversal remain proposals. Independent-host recovery, offline media, disk encryption, capacity and RPO/RTO remain deferred/unqualified. Accessibility conformance is not established.

## Validation and publication

The release workflow must verify the exact commit through the normal push-triggered hosted CI, including full backend/frontend checks, seven image targets, trusted HTTPS smoke, secret/vulnerability gates and allowlisted packaging. Historical results are not exact-candidate CI results. No tag or GitHub release may imply those gates or final acceptance passed when they have not. Candidate package component versions remain unchanged; v1.0.0 is the intended project release label.

No generated binaries, backups, credentials, private keys, private evidence or raw scanner logs are included. No external deployment, infrastructure expansion, Task 14 work or additional spending is authorized. Additional spending: **0 VND**.
