# Task 9 release manifest

## Tested candidate

| Item | Value |
| --- | --- |
| Planned release | `v0.9.0` |
| Source | Local Task 9 worktree on `main` at `PRIVATE-RELEASE-LEDGER` |
| Prior release code baseline | `v0.8.0` peeled to `PRIVATE-RELEASE-LEDGER` |
| Tested artifact | `backend/target/stockflow-0.0.1-SNAPSHOT.jar`, 67,893,567 bytes |
| SHA-256 | `3B505C69E879A5235F16452EA056397367989A74FEB3D79FBA1AAA7C09B1663D` |
| Acceptance | Authenticated `P99-450875951548` and Newman both completed with `RESULT PASS` |
| Toolchain | Java 21.0.3, Maven 3.10.1, Spring Boot 4.0.10, PostgreSQL 16.16 |
| Verification inventory | 390 passing tests, 18 Task 9 routes, 111 business endpoints, 131 v1 handlers, 40 migrations, 43 application tables, six roles, 72 permissions |

The Phase 99 artifact is byte-identical to the accepted Phase 98 JAR and matches the running loopback copy. The Phase 99 source changes cover tests, verification, Postman and documentation. The v0.9.0 release payload includes accepted transfer and adjustment code and V36 through V40, their Inventory and authorization integrations, scoped reconciliation, regressions, verifier, Postman assets and Task 9 documentation. Local credentials, signing keys, temporary environments, runtime logs and generated binaries are outside the source release payload. [Final acceptance evidence](TASK9_FINAL_ACCEPTANCE_REPORT.md)

## Release plan for separate approval

1. Review the Task 9 worktree against the accepted source baseline and freeze the candidate source scope. Confirm the remote baseline and release tag availability at release time.
2. Attach the test, Postman, performance and persistent acceptance evidence to the reviewed source and expected artifact digest. If version metadata or any artifact bytes change, verify and record the new artifact and digest.
3. After explicit release authorization, commit the reviewed source, create annotated tag `v0.9.0`, verify that it resolves to the reviewed commit, and publish only the authorized refs and artifacts. Keep Task 10 outside this release.
