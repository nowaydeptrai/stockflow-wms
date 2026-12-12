# Verified Maven CI bootstrap and cache policy

This change keeps Maven **3.10.1**, the official Maven Central ZIP URL and the reviewed SHA-256 in `backend/.mvn/wrapper/maven-wrapper.properties`. Application source, dependency versions, D09 and Task 13 scope are unchanged. Additional spending: **0 VND**.

## Failure evidence and reporting

The previous hosted failures happened before any Maven build phase or test ran. The wrapper was executable, Java 21 was valid and the pinned source was unchanged. The shell wrapper selected quiet `wget`; its raw output was retained only on the disposable runner, so the old reports cannot retrospectively establish the HTTP/TLS error. A successful local download is not proof of the old runner's exact error.

On a cold cache, `install --diagnose-wrapper` makes one bounded reproduction of the original wrapper's version-only startup with verbose downloader output captured privately. The report emits only fixed classifications, downloader name, HTTP status numbers, exit code and version facts. It never prints response bodies, headers, exception messages, credentials or home paths. Integrity, TLS and extraction failures stop; permanent HTTP failures are not retried. The independent bootstrap reports each actual request's status, byte count, failure class and backoff.

`ci/summary.py` includes separate configuration, cold-install, warm-cache, cache-size and pipeline-stage records. Failures identify configuration, download, checksum, extraction, launcher, backend/test, frontend phase, image target or packaging gate instead of only `RuntimeError`. Existing source-validated backend test diagnostics remain intact.

## Bootstrap trust and retry boundaries

1. Validate the exact official HTTPS Maven Central URL and mandatory 64-digit SHA-256 pin from the existing wrapper configuration.
2. Rehash an existing cached ZIP before use. A corrupt or symlinked archive fails immediately; it is not deleted, redownloaded or accepted as a cache miss.
3. On a miss, use normal system TLS validation with no alternate mirror or insecure redirect. Retry at most four requests for HTTP 408/425/429/500/502/503/504, temporary DNS errors, connection resets/refusals, interrupted transfers or timeouts. Backoff is 1, 2 and 4 seconds, respecting a longer server Retry-After up to 60 seconds. A larger Retry-After stops with an explicit budget reason rather than ignoring the server or sleeping indefinitely. Permanent HTTP/DNS errors, TLS errors and unknown errors do not retry. Each request has a 15-second socket timeout and bounded total transfer time; the workflow step has a ten-minute ceiling.
4. Verify SHA-256 before extraction. Checksum mismatch is a security failure, never a retry. Reject unsafe ZIP paths, symlinks, duplicate entries and oversized archives.
5. Extract into a new job-local directory, verify the exact Maven version and export only the verified launcher/archive and isolated repository paths. Restored extracted executables are never trusted or cached.
6. Before backend execution, recheck the pinned ZIP and every extracted file, reject extra libraries, then run exactly one full `verify` with strict dependency checksum handling. GitHub CI cannot fall back to an unverified wrapper download. Test failures, security failures and stale/skipped test evidence remain failures and are never retried by this bootstrap.

`warm` requires the existing ZIP, performs no download or wrapper probe, rehashes it, extracts afresh and verifies the launcher. Missing or corrupt warm cache fails rather than silently becoming a cold fetch.

## Cache scope and zero-spend controls

The old generic setup-java cache is replaced with commit-pinned `actions/cache` restore/save subactions. Distribution keys include runner OS/architecture, cache schema, Maven version and full distribution checksum. Dependency keys additionally include Java 21 and the SHA-256 of `backend/pom.xml`. No broad restore prefixes or cross-OS archives are used.

Only the verified ZIP directory (at most 16 MiB) and isolated dependency repository (at most 256 MiB) may be saved. Credentials, settings files, owner `~/.m2`, extracted Maven homes, test reports and build outputs are excluded by using dedicated job-local cache paths. Cache writes require the complete workflow to succeed, a cache miss, safe size checks, a trusted `main` push and the existing `CI_ZERO_SPEND_CONFIRMED == true` guard. Pull requests neither restore nor save these caches. Optional cache-service failures can fall back to a verified cold download; bootstrap and integrity failures cannot continue on error.

The existing budget flag is not enabled or changed. If it is absent/false, remote caching remains disabled and no extra storage is requested. The archive is still reused and verified within the current job to prove warm behavior. Cross-run cache restore must not be claimed merely from that in-job test. There is no cache deletion, quota purchase or automatic increase to storage limits.

Cached dependencies are performance inputs scoped to trusted successful main builds and exact POM/toolchain keys, not evidence of passing tests or security acceptance. A conservative file-type allowlist rejects settings/credential files, symlinks and partial-transfer records before restored content is used or saved. Maven strict checksums and complete image/dependency vulnerability scans remain required on every full run.

## Verification and documentation-only review

Local cold and warm launches passed on Windows Java 21 and Linux Java 21. Cold execution downloaded the pinned archive with HTTP 200, verified SHA-256 and launched Maven 3.10.1. Warm execution reported a cache hit, zero download attempts, fresh extraction and the same verified version. Offline adversarial tests cover transient backoff/exhaustion, permanent HTTP/TLS refusal, checksum/cache tampering, unsafe extraction, altered/extra launcher files, cache identity, redaction and single-invocation failure behavior. Hosted results for the exact new commit are still required; local tests are not substituted for them.

Documentation-only work already has lightweight offline [link checks](../../ci/check-doc-links.py) and [unit tests](../../ci/test_doc_links.py), plus policy/actionlint/guards before application tests. These provide fast local and hosted feedback. The required `validate` job remains full for `main` pushes and pull requests, and the release-review workflow still calls the full workflow. No `paths-ignore`, documentation-only success substitute, skipped test/security gate or new branch-protection assumption is introduced. A future separate docs-only route would need an explicit required-status and release-policy design; this change does not silently adopt one.

L04, L09, L14 and D06 applicability remain unresolved. A bootstrap or full CI pass is not release acceptance. See the [acceptance register](../release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md) and [CI/CD guide](CI_CD_GUIDE.md).
