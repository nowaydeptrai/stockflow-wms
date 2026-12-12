# Task 10 release manifest

StockFlow WMS v0.10.0 is based on v0.9.0 commit `PRIVATE-RELEASE-LEDGER`. The full clean verification passed 408 tests with zero failures, errors, or skips. Authenticated run P104-F623EE63FC58 and all 19 Newman requests passed. The tested artifact is byte-identical to the Phase 10.3 JAR and to the Phase 104 running loopback copy. Build evidence (private evidence: `backend/logs/task10-phase104-clean-verify.log`) · Authenticated evidence (private evidence: `backend/logs/task10-phase104-P104-F623EE63FC58.log`)

| Item | Value |
| --- | --- |
| Tested artifact | `backend/target/stockflow-0.0.1-SNAPSHOT.jar` |
| Artifact size | 67981762 bytes |
| SHA-256 | `7657304D5E52BE9CED779CFB0A5615208DE5F59AAE30C58D235E46F86DA2DB53` |
| Toolchain | Java 21, Maven 3.10.1, Spring Boot 4.0.10, PostgreSQL 16 |
| Verification inventory | 408 tests, 13 Task 10 routes, 124 business endpoints, 144 v1 handlers |
| Database and authorization | 42 migrations, 48 application tables, six roles, 76 permissions |

[Final acceptance report](TASK10_FINAL_ACCEPTANCE_REPORT.md)

The artifact uses the tested Maven snapshot filename. If release packaging or version metadata changes the binary, repeat artifact acceptance and record its new checksum.

## Approved publication procedure

1. Review and freeze the verified Task 10 release files. Confirm branch, remote, prior tags and availability of v0.10.0. Check the complete candidate diff for secrets and unverified functional changes.
2. Exclude local task briefs, credentials, PEM files, populated environments, generated binaries, and runtime logs from source publication. Retain verification evidence separately and confirm the release artifact matches the accepted SHA-256.
3. After explicit publication approval, commit the reviewed source, prepare the annotated v0.10.0 tag, and publish main and the tag atomically without forcing refs. Verify the published commit, tag and artifact identity. Task 11 remains separately gated.
