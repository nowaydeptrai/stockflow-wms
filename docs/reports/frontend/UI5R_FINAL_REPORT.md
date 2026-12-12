# UI.5.R final review

Date: 2026-12-10 (Asia/Saigon). Cost: **0 VND**.

**Verdict: CONDITIONAL local engineering acceptance. Accessibility acceptance remains incomplete; full WCAG 2.2 AA conformance is not established. Task 14: NOT READY, not started. Public release: BLOCKED.**

This closes the interrupted engineering review, with the manual checks and timing finding explicitly open. It supersedes the historical UI.5 statement that ten legacy cases had no isolated passing evidence, and its obsolete cleanup inventory. It does not replace or rewrite prior evidence.

## Reused regression evidence

The ten original cases all have saved zero-exit isolated results and Playwright JSON/logs under `backend/logs/ui5r`: catalog, inventory, purchasing, sales, operations, stocktaking, reports, administration, release security and session. Each corresponding `*-result.json` and `*-browser.json` was inspected. None was rerun during this resume. These are separate invocations with fresh synthetic fixtures, not a claim of a single 30-test invocation. Original UI.5 unit/build/route/role/workflow/volume evidence is retained and reused.

Checkpoint changes adapt labels, disclosures and status locations to the accepted interface. They retain authorization, quantities, posting/recovery and replay checks. The stocktaking prepared-detail assertion uses visibility rather than OPEN because the prepared workflow has progressed; this is narrower status coverage, not evidence that every intermediate status was checked. No business source, API, timing, schema or dependency changed in UI.5.R. Existing lint/typecheck exit-zero evidence is reused.

## Outstanding accessibility check completed

One supplementary real-backend browser test now passes: credential input-purpose attributes, aborted mouse press, emulated touch activation/cancellation, dialog focus return, forced-colors keyboard focus outline and sign-out. See result (private evidence: `backend/logs/ui5r/a11y-result.json`), raw Playwright result (private evidence: `backend/logs/ui5r/a11y-browser.json`) and capture (private evidence: `backend/logs/ui5r/forced-colors-products.png`). The capture was visually inspected: the Create product command has a visible outline.

The interrupted test expected an outline after programmatic focus in pointer modality. The resumed harness explicitly moves Tab then Shift+Tab and asserts focus before measuring it; no application CSS or assertion threshold was changed. The old failure was observed as `outlineStyle: none`; it does not establish a missing keyboard focus indicator. Browser emulation does not establish native OS contrast, physical touch, native zoom or actual speech. Those remain UNVERIFIED. The test source remains in the isolated candidate at `.temp/ui5r-work/frontend/e2e/ui5r-accessibility.spec.ts`; a preserved copy is included with this review's evidence.

Native screen-reader execution was unavailable at the checkpoint (Narrator binary present, native helper unavailable, no live speech evidence). No new speech claim is made. [Manual verification guide](../../testing/MANUAL_ACCESSIBILITY_VERIFICATION.md) provides the isolated launcher, certificate fingerprint, protected credentials path, eight speech scenarios, expected focus/announcements, zoom/contrast/pointer steps, evidence fields and restoration instructions. All manual rows remain pending until actual observations are supplied. SC 3.1.2 language-of-parts and the earlier partially verified criteria remain open.

## SC 2.2.1 timing assessment

Source inspection: `StocktakingService.open` snapshots balance/movement state and opens a coordinate once. `observe` requires the same actor, an unreplaced attempt, unchanged snapshot and submission within five minutes; otherwise it returns conflict. `recount` requires review permission and a reason, retains the prior attempt and creates another coordinate. The UI explains opening immediately before counting and the five-minute window.

**The essential/real-time exception is NOT established.** Freshness and physical custody give a plausible integrity rationale, but source and passing workflow tests do not prove that extending the fixed five-minute cutoff would fundamentally invalidate counting, especially when unchanged movements are independently checked. Recount restarts a timed activity through a reviewer; it is not the user's warning-and-extension mechanism. No demonstrated off/10-times adjustment/20-second warning with ten extensions exists. Treat this as an unresolved SC 2.2.1 accessibility gap requiring a supported exception rationale or a separately authorized accessible design. Do not relax the rule in this review.

The 15-minute recipient-bound handoff also has no demonstrated exception: binding, expiry and secure reissue support security, but do not by themselves prove essential timing or accessible completion after interruption. Automatic access-token refresh reduces interruption but is not evidence about every expired draft. The seven-day session maximum exceeds 20 hours and fits that timing exception for that maximum alone; it does not exempt shorter limits, reauthentication accessibility or draft loss. No expiry waiting experiment was performed or claimed.

The assessment applies the [W3C SC 2.2.1 guidance](https://www.w3.org/WAI/WCAG22/Understanding/timing-adjustable.html): security-related content limits still require assessment; essential timing requires that extending the limit invalidate the activity. This is an engineering assessment, not independent accessibility certification.

## Failed commands and retained diagnostics

The isolated initial backend start failed because the dedicated bootstrap password file was required. The saved recovery setup and successful isolated tests demonstrate recovery within the clone; production validation was not weakened. Iteration logs preserve selector/disclosure/fixture corrections. The supplementary outline assertion failure and correction are described above. During resume, a PowerShell-quoted Python replacement failed parsing before execution; a literal PowerShell replacement succeeded. An initial `rg` wildcard path was invalid on Windows; explicit paths located the records. None of these command failures is reported as a successful check.

## Preservation and cleanup

Final preservation (private evidence: `backend/logs/ui5r/preservation-final.json`) compares 2,244 baseline files and verifies 47 owner fingerprints, 47 demo business table fingerprints, accepted image identities and protected container running states/start times. Only authorized browser-test/report changes differ. Secrets, release artifacts, backend rules and prior evidence remain unchanged. The active production demo was not restarted, rebuilt or mutated by this review.

Old UI.1â€“UI.5 directories and obsolete test CA absence were already confirmed in read-only cleanup inventory (private evidence: `backend/logs/ui5r/owner-cleanup-readonly.json`); no repeat deletion was attempted. Production CA remains protected. UI.5.R never installed its CA. The isolated UI.5.R stack is stopped at closure; its containers, network, volume, private directory and candidate build remain for manual review. Final cleanup record (private evidence: `backend/logs/ui5r/cleanup-final.json`) distinguishes retained resources from removed resources. Evidence and manual-review fixtures are intentionally retained; this is not a claim that all resources were deleted. The guide's launcher starts only the named isolated stack, then stops it on exit.

## Release decision

Task 13 blockers remain unchanged: **21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance**. Manual accessibility evidence and the unresolved timing assessment additionally prevent an unqualified UI accessibility acceptance. **Task 14 is NOT READY.** No commit, tag, push, deployment, paid resource or Task 14 activity was performed.
