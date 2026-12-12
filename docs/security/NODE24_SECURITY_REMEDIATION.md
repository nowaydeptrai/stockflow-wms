# Node 24 security remediation and release boundary

Prepared 2026-12-12, Asia/Saigon. The owner explicitly authorized a targeted Node 24 patch upgrade, necessary commits and normal pushes, full hosted validation and minimal fixes for confirmed technical blockers. No release, pre-release, D09 risk acceptance, manual browser verification or Task 13 acceptance is inferred. Additional spending: **0 VND**.

## Official sources and exact inputs

[Node.js 24.24.0 security release](https://nodejs.org/en/blog/release/v24.24.0/) lists fixes for CVE-2026-143941, CVE-2026-143942, CVE-2026-143943 and CVE-2026-143948. The [Alpine v3.24 main security database](https://secdb.alpinelinux.org/v3.24/main.json), `nodejs.secfixes[24.24.0-r0]`, lists all four fixes. The [Alpine tracker](https://security.alpinelinux.org/vuln/CVE-2026-143942) identifies 24.24.0-r0 as fixed on 3.24-main. These sources were read for this update; scanner absence alone is not the version-selection rationale.

The shared installer retains exact HTTPS package URLs, SHA-256 verification before installation, normal Alpine package signatures, bounded download attempts, architecture refusal and an exact runtime-version check. No signature/checksum bypass, floating version, npm installation or vulnerability suppression is added.

| Input | Exact value |
| --- | --- |
| Hosted Node | 24.24.0 |
| Alpine Node | 24.24.0-r0 |
| x86-64 URL | https://dl-cdn.alpinelinux.org/alpine/v3.24/main/x86_64/nodejs-24.24.0-r0.apk |
| x86-64 SHA-256 | 00cc8198fdae4ca549f3e88cc70f9154426d0d21c13c9538521915df2751a224 |
| aarch64 URL | https://dl-cdn.alpinelinux.org/alpine/v3.24/main/aarch64/nodejs-24.24.0-r0.apk |
| aarch64 SHA-256 | dc989867a4d24600338e787f528768e63e8ea0fce2fe22c7635c261b7f20f417 |

The verification-only Windows Node executable is checked against official [SHASUMS256.txt](https://nodejs.org/dist/v24.24.0/SHASUMS256.txt), SHA-256 `48d1892809ac34d21aed7b21b3fbf6d6a4273b34a6637215e02f2d8fcefcb38e`. It remains in ignored temporary storage; no host-wide runtime upgrade or credential-store change is performed. ARM package bytes are pinned, but ARM execution is not claimed. Historical assessments retain their original versions and evidence.

## Validation contract

A cold frontend builder must execute the signed 24.24.0-r0 installation and frozen pnpm graph. Affected verification includes checksum-tamper rejection, frontend type/lint/unit/production build/browser stages on Node 24.24.0, policy/actionlint/guards and all seven image scans. The four named High findings must be absent, and all applicable High/Critical findings continue to block, including build-only and unfixed findings. Complete exact-commit hosted backend/frontend/image/smoke/audit/packaging gates remain required. Local results are supporting evidence only.

CI explicitly labels its candidate artifact manifest `v1.0.0` instead of inheriting the historical `v0.13.0-rc` fallback. This identifies intended project release payloads; it creates no Git tag, publication or readiness acceptance. Application package versions remain unchanged.

The pinned pnpm 12.28.0 distribution and source inventory remain unchanged. D06A (CVE-2023-49092, rsa 0.9.10) and D06B (CVE-2025-47736, parser 0.13.0) are not suppressed or newly accepted. Their Local/Demo controls, review 2026-12-19, expiry 2027-01-11 and reopening conditions remain explicit. Recheck applicability to this changed toolchain during final security review; do not automatically extend an acceptance or claim these findings disappeared. Builders receive no owner/production secrets; inputs remain frozen/integrity pinned and complete scanning is required.

## Shortest legitimate path after technical CI passes

Local verification for this update passed: a no-cache frontend builder build (51.483 seconds), signed x86-64 installation, checksum-tamper refusal, Node 24.24.0 type/lint/unit/production build/browser stages, all seven image builds, workflow policy/actionlint, 20 guards and 47 affected CI unit tests. The complete local package audit has zero findings. All seven local image scans completed with zero High/Critical findings, and all four named High CVEs are absent. One Medium and one Low finding remain in the frontend build-source inventory: the existing D06A/D06B findings, not a clean-all-severities claim. Hosted verification for the exact future commit remains required; these local results do not close acceptance gates.

1. **L04:** the owner completes the existing [ordinary Edge procedure](../operations/ATTENDED_DEMO_RUNBOOK.md) against the intended synthetic localhost demo: a fresh ordinary session with normal certificate validation, login using an existing least-privilege account, authorized read, refresh, logout and protected-route denial. Record time, origin, actual observations and any failures. No warning bypass; hosted Chromium/API smoke is not substitute evidence. Do not publish credentials or tokens.
2. **L09:** the owner/security decision-maker reviews the existing [completed D09 mitigation and residual findings](D09_DEMO_REMEDIATION_REPORT.md), then records an explicit scoped disposition or retains the hold. Missing historical evidence remains unavailable; retained application-password/development/dormant/recovery uncertainty needs an accountable owner, scope, controls, review/expiry where acceptance is permitted, and rationale. Node approval does not accept this risk. If policy requires further targeted response, obtain its exact authorization first; no additional D09 operation is part of this work.
3. **L14:** after L04/L09 and all other mandatory local criteria are actually satisfied, review the exact SHA, complete hosted result and final artifact manifest/checksums, recheck D06 applicability, record remaining product/usability/accessibility limits, and obtain explicit final scoped Task 13 acceptance under the [acceptance rule](../release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md#acceptance-rule). Release-workflow authorization and green CI do not supply acceptance. Dated/perishable operations remain excluded; proposed returns/reversal work does not start here.

These steps use existing hardware and procedures at 0 VND. Production capacity, independent-host recovery, offline media, disk encryption and production RPO/RTO remain deferred/unqualified. No Production Ready or fully accepted Local/Demo Ready claim is made. Existing policy supplies no automatic pre-release exception for unresolved security or acceptance gates. Do not publish either release type while required dispositions/acceptance remain open.
