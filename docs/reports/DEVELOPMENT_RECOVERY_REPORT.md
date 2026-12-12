# REC.3 — Clean Development Recovery

Date: 2026-12-10, Asia/Saigon. Cost: **0 VND**. Owner approval: clean development initialization following REC.2.

**Verdict: PASS for clean development recovery and the targeted checks documented here. This is a new development data lineage, not recovery of the deleted owner database. Historical image provenance remains incomplete. Public release remains BLOCKED; Task 14 is NOT READY and was not started.**

Development is available at **https://localhost:5173/login**, with the backend at `http://127.0.0.1:8080` and PostgreSQL bound to `127.0.0.1:5432`. Only the development PostgreSQL container/named volume were recreated from the existing root Compose configuration. Backend and frontend run as local processes using separately recorded retained artifacts; no development application image was rebuilt or production service deployed.

The REC.2 report is preserved byte-for-byte (private evidence: `backend/logs/rec3/DEVELOPMENT_RECOVERY_REPORT.rec2.md`) and retained below as history. REC.3 supersedes its approval-pending development-reset recommendation, not its findings about the lost owner data or incomplete artifacts.

## Initialization, migrations and secure bootstrap

`docker compose -p stockflow-wms -f docker-compose.yml up -d --no-deps --no-build --pull never postgres` created only `stockflow-db`, `stockflow-wms_pgdata` and their required development network. Existing configuration and DB/JWT secrets were preserved. PostgreSQL 16 uses the existing exact local image; the separately recovered historical `postgres:latest` image was not used to initialize this volume.

The new database applied **42/42 Flyway migrations**, with **49 public tables, 6 roles and 76 permissions**. All recorded migration checksums match current source, all success flags are true, and the final current runtime independently reported successful validation of all 42 migrations and schema up-to-date. Hibernate validation and database connectivity succeeded. No schema baseline/repair, disabled constraint, relaxed authorization or business-rule change was used.

The administrator was bootstrapped through the application's existing bootstrap implementation with a CSPRNG password stored in an owner/SYSTEM-protected external file and supplied through a private config tree. Its password was absent from command arguments and evidence. Initial bootstrap produced one account. The steady runtime has **bootstrap disabled**. Two explicitly synthetic verification accounts (independent checker/admin and viewer) were subsequently created through the API, bringing the test dataset to three users; these are new REC.3 accounts, not recovered owner identities.

Owner credential custody:

The bootstrap identity, password-file location and private runtime directory are retained only in the ignored local recovery manifest. They are not published.

No existing secret was rotated or overwritten. The development preview uses a new disposable loopback certificate in that private directory. No CA was installed or security confirmation automated. The browser smoke context alone accepted its self-signed certificate; a manual browser may require the owner's normal certificate review.

Initialization (private evidence: `backend/logs/rec3/initialization.json`), steady runtime (private evidence: `backend/logs/rec3/steady-runtime.json`), current operating baseline (private evidence: `backend/logs/rec3/operating-baseline.json`), migration records and new database fingerprints (private evidence: `backend/logs/rec3/new-development-baseline.json`).

## Runtime and binary baseline

The retained `backend/target/stockflow-0.0.1-SNAPSHOT.jar` was preserved unchanged. It contains the correct normalized migration texts but predates browser-session endpoints. It was therefore unsuitable as the final frontend-compatible runtime. No UI.5.R hash anchor exists for that host JAR; the early `jar_matches_historical_baseline: false` field means no matching anchor was established, not proven corruption.

The final backend uses a read-only copy of `/app/app.jar` from the **stopped, read-only-root UI.5.R backend container**, whose existing accepted runtime index is `sha256:cdd2a2d804544f72c81460aac36408a9a2c859de4c5fa3bda87560938dab1274`. The source container was not started or modified. Current JAR: `./\.temp\rec3-work\backend-current.jar`; SHA-256: `0cb5129718804591f7555144e425dcd5b4febb48bc881b6073e443e7b7403fef`. It contains the browser authentication controller and all 42 source-matching normalized migrations. **257 business class files** in catalog/warehouse/purchasing/receiving/inventory/adjustment are byte-identical between the retained JAR used for the initial workflow and this current runtime. Current-runtime authentication, reads and exact posting replay were verified again; prior successful economic writes were not repeated under new operation identities.

The frontend uses 30 byte-identical accepted UI.5.R `dist` files copied into `.temp/rec3-work/frontend`, with a separate local preview/proxy configuration targeting development port 8080. No source or dependency manifest changed. The new operating baseline records artifact/source identity and the new database generation; it does not relabel any missing historical image.

For a future manual restart, first ensure no REC.3 backend is already listening, start only the existing development PostgreSQL service if needed, then run `python backend/logs/rec3-runtime.py`. It uses the recorded current JAR, private settings and disabled bootstrap. The preview can be started from `.temp/rec3-work/frontend` with `node node_modules/vite/bin/vite.js preview --host localhost --port 5173 --strictPort`. Do not rerun the one-time setup or a fixture reset against this development database. PIDs are observational and may change; verify process identity before any later stop action.

## Targeted functional acceptance

The recovered development database contains **new, explicitly labeled REC3-SYNTHETIC verification data only**. Catalog and economic facts were created through application APIs; no historical transactions or audit rows were fabricated with SQL.

| Check | Observed result |
|---|---|
| Startup/health/database | Current backend UP on loopback; 42 validated migrations; 49 tables; actual listening PID matches recorded backend process. |
| Authentication and authorization | Admin bearer login; anonymous user administration denied 401; viewer administration and valid warehouse mutation denied 403. Verification bearer sessions were logged out. |
| Optimistic locking | Stale purchase-order version rejected 409. |
| Purchasing/receipt | New synthetic order for `10.000001` at unit price `10.000000` submitted/approved, receipt posted, order completed. Exact original path/version/UUID replay returned the existing result with one receipt movement. |
| Independent approval | Adjustment maker denied 403; a different checker approved; synthetic decrease `1.000000` posted. |
| Exact stock/value | Final physical/available quantity `9.000001`; inventory value `90.000010000000` VND. Current-runtime replay of both original posting identities preserves these values. |
| Browser | Actual Edge login, refresh, scoped inventory rendering, completed purchase order, and confirmed HTTP-200 browser logout pass at https://localhost:5173. |
| Backup | Actual restore into a separate temporary database matched all 49 table fingerprints; source development DB was not overwritten. |

API workflow checkpoint (private evidence: `backend/logs/rec3/workflow-checkpoint.json`), business binary reconciliation (private evidence: `backend/logs/rec3/business-binary-reconciliation.json`), browser evidence (private evidence: `backend/logs/rec3/browser-verification.json`), sanitized inventory capture (private evidence: `backend/logs/rec3/development-inventory.png`). The capture was visually inspected. This is representative recovery acceptance, not a new full regression, full accessibility acceptance, sales/stocktaking reacceptance or production release qualification. Unchanged earlier evidence is retained for its original scope.

## Public image recovery and ten local artifact gaps

Two public references were pulled by the exact REC.2-verified digests and verified with `docker image inspect` before restoring their historical tags:

| Reference | Recovered exact index digest |
|---|---|
| `postgres:latest` | `sha256:4ea94de574c17f0372722806c949757050fbb1cd7648410fe45d6bba275cc00e` |
| `testcontainers/ryuk:0.14.0` | `sha256:7c1a8a9a47c780ed0f983770a662f80deb115d95cce3e2daa3d12115b8cd28f0` |

Retrieval was for Linux/amd64. **9/19 historical accepted references are now exact and registered; ten remain unregistered/incomplete.** The existing four-runtime-image portability archive remains preserved. Exact public recovery (private evidence: `backend/logs/rec3/public-image-recovery.json`), observed image baseline (private evidence: `backend/logs/rec3/image-baseline.json`).

All ten remaining local artifacts were reassessed against their original index/descriptor graphs. Existing orphan index/platform/configuration/layer hashes remain valid. Each still lacks the same one SLSA provenance-attestation blob identified in REC.2; no new bad hash was found. **Full exact historical-artifact recovery is not established for any of those ten.** No attestation was synthesized, no index rewritten, no original reference retagged to replacement bytes, and no historical image rebuilt.

The new verified baseline is explicitly scoped to the current runnable development artifacts, source hashes, schema, test results, available registered images and new-generation database fingerprints. It is not an assertion that the ten missing artifacts or the old owner database were recovered. Ten-artifact assessment (private evidence: `backend/logs/rec3/local-artifact-assessment.json`). All Task 13 build/security/provenance gates remain unchanged.

## Protected development backup and restore drill

Backup: `${LOCALAPPDATA}\StockFlowREC3-<instance>\development-backups\rec3-development.dump`.

Size: **368,109 bytes**. SHA-256: `<backup digest retained in private evidence>`. Created: **2026-12-10 21:06:59 Asia/Saigon**. PostgreSQL custom format, owner/SYSTEM ACL-protected host directory, manifest and source fingerprints retained privately. `pg_restore --list` parsed the archive. An actual single-transaction restore into a newly created `rec3_backup_verify_<random>` database matched **all 49 table fingerprints** and 42 successful migrations. Only that newly created verification database was then dropped; the development source was not restored over or replaced.

The source fingerprints were unchanged across the dump. Backup lineage is **clean REC.3 development plus synthetic verification records**, not historical owner data. The backup is plaintext protected by host ACLs; no disk-encryption, independent media, scheduled-backup, encrypted-offsite or disaster-recovery claim is made. Production-oriented `backup.py` target guards were left unchanged; native development `pg_dump`/`pg_restore` were used after explicit container/project/volume checks. Backup verification (private evidence: `backend/logs/rec3/development-backup.json`).

## Preservation and data-loss limits

All **22 original candidate volume file/symlink hashes match REC.2**. All **30 pre-existing containers** (demo, UI.5.R and REC.2 copies) retain their prior states, start times and image identities. Production demo health and its 47 business fingerprints match. UI.5.R and REC.2 inspection containers remain stopped. Their volumes, fixtures, source and historical evidence remain intact.

All previously fingerprinted source, secrets, retained local JAR and evidence files are unchanged. External demo/UI.5.R private-tree aggregates match REC.1. The earlier REC.2 report is preserved before this authorized report update. Preservation (private evidence: `backend/logs/rec3/preservation.json`), 22 original volume hashes (private evidence: `backend/logs/rec3/original-volume-preservation.json`).

**Permanent limitation of this recovered generation:** none of the deleted development database's original users, credential hashes, business records, postings, audit history or session lineage has been recovered. New bootstrap/test users and synthetic inventory are replacements for development testing only. Aggregate historical fingerprints cannot reconstruct rows. No old 47-table owner-preservation PASS is claimed against this new database; immutable historical anchors remain alongside separately labeled new 49-table fingerprints. Original-data absence is not repaired by initializing schema. A later authentic external backup or forensic discovery would require separate approval and a separately reconciled recovery; REC.3 does not prove every deleted byte is forensically unrecoverable.

## Diagnostic corrections and final operating state

Failed attempts are not counted as passes. The initial raw JAR migration comparison was corrected for line endings only. The host JVM's `Asia/Saigon` startup timezone was rejected by the PostgreSQL connection; the development process now uses UTC, consistent with existing database/JPA time handling, without source edits. The old local JAR's missing browser adapter led to the current read-only image-JAR copy described above.

The Windows Java PATH shim spawned a child JVM, so stopping only the recorded shim initially left the old server listening and caused a replacement port conflict. The actual REC.3 JVM was identified by its exact JAR/port command and stopped; the final launcher invokes the absolute installed Java 21 executable. Final port ownership matches its recorded PID. No IDE, production or unrelated Java process was stopped. Private startup-attempt logs are retained.

Harness response-shape/field assertions were corrected to the actual user/account and inventory contracts; an invalid denial-test payload was replaced with a valid warehouse command; quoted adjustment quantity was changed to the numeric token required by the existing strict request decoder. No decoder or business rule was relaxed. Completed operations were resumed from checkpoints with their original posting identities. Browser attempts remain in REC.3 evidence; the final check awaits actual browser-logout HTTP success.

The development PostgreSQL service, current local backend and development preview remain available for the owner. Bootstrap is disabled. No verification helper or temporary restore database remains running/present; private credentials, backup, candidate artifacts and all prior recovery evidence are retained.

**REC.3 complete — PASS for clean development recovery within this scope; historical data and ten-artifact provenance gaps remain explicit.** Cost: **0 VND**. No paid service, commit, tag, push, public deployment or Task 14 work. All Task 13 blockers remain: 21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance. UI accessibility limitations remain. **Task 14 NOT READY. Stop after this recovery verdict.**

---

## Historical REC.2 investigation and REC.1 assessment

The following is retained history; REC.3 above governs the current development operating state.

# REC.2 — Development Database Recovery Investigation

Date: 2026-12-10, Asia/Saigon. Cost: **0 VND**.

**Recommendation: clean Flyway initialization, only after explicit owner approval of a development reset and its data-loss boundary. Do not restore any of these 22 candidates as the original development database.** No candidate matches a nonempty whole-table owner fingerprint or establishes continuity with the accepted V42 owner dataset. The investigation does not prove that every individual owner row is irrecoverable, and it does not authorize initialization. Development remains absent.

REC.2 supersedes REC.1's unclassified-volume status and adds image-content/registry findings. The full REC.1 report remains below and is separately preserved byte-for-byte (private evidence: `backend/logs/rec2/DEVELOPMENT_RECOVERY_REPORT.rec1.md`). Historical statements about read-only assessment and missing images apply to REC.1's scope; REC.2 created isolated disposable copies, not a development restore.

## Method and safety boundary

All 22 anonymous candidate volumes were revalidated as unattached PostgreSQL 16 sources. Each was mounted **read-only** into a bounded copy helper. A new labeled volume received a complete physical copy; regular-file aggregate hashes and symlink hashes matched the original before PostgreSQL startup. Original contents were hashed again after investigation: **22/22 unchanged**. No PostgreSQL server ever mounted an original candidate volume.

Only the copies were sanitized of stale PID/recovery/auto-configuration files and started with the existing digest-pinned PG16 image. The inspection server reports PostgreSQL 16.16; the source `PG_VERSION` establishes major 16, not the original minor version. Each server used `--network none`, no published ports, a read-only container root, bounded resources and a socket under `/tmp`. Local trust authentication applied only to that disposable socket; no production or original authentication configuration changed. Queries were read-only. Startup/WAL recovery could write to copies only. No initdb, Flyway migration, `pg_resetwal`, business-rule modification or regression suite was run.

The first restricted copy helper failed. It was retried with the ownership-preservation capability needed by `cp -a`; source mounts remained read-only and the successful copies were hash-verified. The investigator script was the only previously fingerprinted file edited while implementing this harness; application source, secrets and earlier evidence were unchanged.

Resource manifest (private evidence: `backend/logs/rec2/resources.json`), 22 detailed results (private evidence: `backend/logs/rec2/results.json`), fixture/schema checks (private evidence: `backend/logs/rec2/fixture-markers.json`), preservation (private evidence: `backend/logs/rec2/preservation.json`). Detailed results include full volume IDs, cluster system identifiers, connection roles, table counts, migration records/checksums, schema signatures and all available owner-table fingerprints. Credentials and business rows are not published.

## Database identification and compatibility

All 22 copies started successfully. Across **33 connectable non-template databases**, only `postgres` and `stockflow` were found; template databases were excluded from business inspection. No user tables were found outside `public`.

- Ten candidates have a `stockflow` database with 36 public tables and successful Flyway histories ending at V22 (four), V23 (one) or V24 (five). Every recorded SQL migration checksum matches the corresponding current source migration using the Flyway line-normalized CRC32 calculation. This verifies their applied prefixes, not prospective V25–V42 migration success or current schema equivalence. Each lacks 13 of the 47 historical fingerprinted tables.
- Eleven candidates contain 35 public tables in `postgres` without a Flyway history. Ten have confirmed synthetic benchmark markers: five contain exactly 10,000 `BENCH-<n>` products with generated `Product <n>` names; five contain exactly 100 `bench<n>` users, with warehouse/location workloads matching the benchmark scripts. See `backend/scripts/benchmarks/benchmark-task4.py` and `benchmark-task5.py`. Large row counts are synthetic workload evidence, not completeness of owner data.
- C22 is a further benchmark-shaped dataset: 20 products, 64 warehouses, 512 locations, 10,240 balances, 250 sales orders, 5,000 reservations and 2,000 receipts, with **zero movements** and no recorded Flyway history. Its exact provenance remains unverified; these counts do not establish valid posted economic history or owner authenticity.
- C14 contains `postgres` and `stockflow` but no public business tables. It provides no business-data recovery.

The small migrated databases are classified as **older development/test data with unverified owner origin**, not automatically called authentic owner data or definitively synthetic. Matching a database name, PostgreSQL version or source migration prefix is insufficient provenance. None is the current synthetic production-demo or UI.5.R volume: those identified originals were excluded from candidate copying and remain preserved separately.

## Comparison with the 47 historical owner fingerprints

The original repeatable-read fingerprint policy was reused: row-to-JSON, per-row MD5, sorted aggregate MD5 and row count; `AUTH_%` audit rows are excluded. Missing tables are recorded as missing, not treated as empty. **No candidate has any exact match to a historically nonempty whole table.** Recorded matches range from 0 to 12/47 and are all empty-table hashes. No query errors were recorded.

The historical dataset has 42 successful migrations, 35 products, 14 categories, 27 warehouses, 25 locations, one purchase order, one receipt, two balances and two movements, among its other recorded counts. None of the candidates reproduces that state. All candidates have zero stock movements. The benchmark receipt totals are therefore not evidence of the owner's posted receipt/movement/valuation chain.

These are aggregate fingerprints. They cannot detect or reconstruct individual shared rows, and whole-table mismatch is not proof that no earlier owner row appears anywhere. The retained 47-table policy also does not cover every table or secret/session field. There is no authenticated owner backup, original-cluster linkage or snapshot-time continuity for a candidate. On present evidence, none qualifies as an original-data recovery source.

## Candidate ranking

Tier ranks **schema compatibility for investigation**, not owner authenticity: 1 = V24; 2 = V23; 3 = V22; 4 = manually populated/no Flyway history; 5 = empty. No tier earns an authenticity pass. Within a tier candidates are tied: additional synthetic/test records do not improve recovery rank. All have incomplete historical-table coverage, no nonempty owner-table equality and no demonstrated upgrade to the current schema. Full counts and all missing/mismatching tables are in the detailed JSON; the matrix shows representative counts.

| ID / volume prefix | DB | Tables | Flyway | Products / users / receipts | Owner matches / 47 | Tier | Classification |
|---|---|---:|---|---:|---:|---:|---|
| C01 / `0ddcdd26092f` | postgres | 35 | Absent | 10000 / 0 / 0 | 12 | 4 | Catalog benchmark (confirmed markers) |
| C02 / `0ea4c7324a4c` | stockflow | 36 | V22 | 0 / 0 / 0 | 12 | 3 | Old development/test; owner origin unverified |
| C03 / `1a5310faaab9` | stockflow | 36 | V22 | 2 / 2 / 0 | 12 | 3 | Old development/test; owner origin unverified |
| C04 / `9adebe0c4c91` | postgres | 35 | Absent | 10000 / 0 / 0 | 12 | 4 | Catalog benchmark (confirmed markers) |
| C05 / `11afed01ad0f` | stockflow | 36 | V24 | 0 / 2 / 0 | 12 | 1 | Old development/test; owner origin unverified |
| C06 / `40c21ad74195` | stockflow | 36 | V24 | 0 / 3 / 0 | 12 | 1 | Old development/test; owner origin unverified |
| C07 / `58f780daaba9` | stockflow | 36 | V23 | 0 / 2 / 0 | 12 | 2 | Old development/test; owner origin unverified |
| C08 / `26518e7eac09` | stockflow | 36 | V22 | 2 / 2 / 0 | 12 | 3 | Old development/test; owner origin unverified |
| C09 / `35857e549d3a` | postgres | 35 | Absent | 1 / 100 / 2000 | 8 | 4 | Warehouse benchmark (confirmed markers) |
| C10 / `897162570f61` | postgres | 35 | Absent | 1 / 100 / 2000 | 8 | 4 | Warehouse benchmark (confirmed markers) |
| C11 / `b907e353e6b7` | postgres | 35 | Absent | 10000 / 0 / 0 | 12 | 4 | Catalog benchmark (confirmed markers) |
| C12 / `be914e73af5c` | postgres | 35 | Absent | 1 / 100 / 0 | 8 | 4 | Warehouse benchmark (confirmed markers) |
| C13 / `c2b0acd2049e` | postgres | 35 | Absent | 10000 / 0 / 0 | 12 | 4 | Catalog benchmark (confirmed markers) |
| C14 / `c8321e00a7fd` | stockflow | 0 | Absent | 0 / 0 / 0 | 0 | 5 | Empty cluster |
| C15 / `ce1673de282c` | stockflow | 36 | V24 | 0 / 1 / 0 | 12 | 1 | Old development/test; owner origin unverified |
| C16 / `dc33f0247c74` | postgres | 35 | Absent | 10000 / 0 / 0 | 12 | 4 | Catalog benchmark (confirmed markers) |
| C17 / `df28d573dff8` | postgres | 35 | Absent | 0 / 100 / 0 | 12 | 4 | Warehouse benchmark (confirmed markers) |
| C18 / `e8e3014afb8a` | stockflow | 36 | V22 | 0 / 1 / 0 | 12 | 3 | Old development/test; owner origin unverified |
| C19 / `e86e56db3c4a` | stockflow | 36 | V24 | 0 / 2 / 0 | 12 | 1 | Old development/test; owner origin unverified |
| C20 / `efbd41ea2555` | postgres | 35 | Absent | 1 / 100 / 2000 | 8 | 4 | Warehouse benchmark (confirmed markers) |
| C21 / `fc4289415480` | stockflow | 36 | V24 | 0 / 3 / 0 | 12 | 1 | Old development/test; owner origin unverified |
| C22 / `feeb30875dbc` | postgres | 35 | Absent | 20 / 0 / 2000 | 9 | 4 | Benchmark-shaped; provenance unverified |


**Recovery ranking result: no qualifying original-data candidate.** C05/C06/C15/C19/C21 have the newest recorded migration prefix, but zero products, receipts and movements; this does not make them usable substitutes for owner inventory. C03/C08 contain only two products and no warehouse/receipt/movement history. Confirmed benchmark candidates rank below these for provenance because their synthetic origin is directly evidenced. Retain all original candidates; do not merge their rows to manufacture a replacement history.

## Exact recovery of the twelve missing image references

All twelve remain absent from Docker's image registry by both historical tag and accepted digest. No image was pulled, loaded, retagged or rebuilt. The seven surviving accepted references and the four-runtime-image portable archive are unchanged.

**Two have verified exact public recovery sources:**

| Reference | Immutable index digest | REC.2 evidence |
|---|---|---|
| Historical `postgres:latest` | `sha256:4ea94de574c17f0372722806c949757050fbb1cd7648410fe45d6bba275cc00e` | Exact registry index/platform manifest verified; all 13 referenced Linux/amd64 configuration/layer blobs reachable by HEAD. |
| `testcontainers/ryuk:0.14.0` | `sha256:7c1a8a9a47c780ed0f983770a662f80deb115d95cce3e2daa3d12115b8cd28f0` | Exact registry index/platform manifest verified; all 3 referenced Linux/amd64 blobs reachable by HEAD. |

This is availability evidence at investigation time, not a completed recovery or validation of other platforms. A separately approved digest-pinned pull must verify the resulting exact identity before restoring a historical tag. Do not pull mutable `postgres:latest`, and do not use that historical latest-version image to start a PG16 candidate. Manifest check (private evidence: `backend/logs/rec2/missing-public-image-registry-check.json`), blob availability (private evidence: `backend/logs/rec2/public-image-blob-availability.json`). Anonymous read-only registry access was used; no user credential or blob download was required.

**The ten local build/history images have partial exact-content salvage, but full accepted-artifact recovery is not established.** Read-only inspection of Docker Desktop's containerd content store found the original accepted index blobs for all ten, including the three build stages, Phase 13.1/13.2/13.3/13.8 and CI images listed in REC.1. Their referenced runnable platform manifests/configurations/layers remain hash-valid. Each complete index graph is missing exactly one `application/vnd.in-toto+json` SLSA provenance-attestation blob (roughly 1.7–2.1 KB); no bad hash was found in the existing closure.

Thus “not visible in `docker image ls`” did not mean every byte was lost. Runnable platform content may be salvageable without rebuilding, but dropping/replacing an attestation or creating a new index cannot be represented as a fully recovered historical accepted artifact. No import experiment or direct content-store metadata edit was performed. Complete recovery requires finding the exact missing attestation bytes or separately proving an approved platform-only recovery's narrower identity/acceptance scope. Do not recreate provenance or waive release blockers.

Local digest check (private evidence: `backend/logs/rec2/missing-image-local-check.json`), orphan indexes (private evidence: `backend/logs/rec2/orphan-image-content-check.json`), complete descriptor/hash closure (private evidence: `backend/logs/rec2/orphan-image-closure-check.json`), missing provenance descriptors (private evidence: `backend/logs/rec2/orphan-image-missing-descriptors.json`). The portable archive still covers only the four current runtime images, not these ten. Build cache is retained; no exact-artifact claim is based on a prospective rebuild.

## Preservation and retained resources

All 22 original candidate file/symlink hashes and original volume metadata match; zero original volumes were deleted. The eight pre-existing containers retain their states, original start times and image identities. The production demo remains healthy and its 47 business fingerprints match. UI.5.R remains stopped, with its volume, fixtures, candidate build and private files intact. Application source, secrets and historical evidence match the investigation baseline; the two external private trees match their REC.1 aggregate hashes. The original REC.1 report is preserved separately before this authorized update.

All **22 disposable copy volumes and 22 inspection containers are retained stopped**, labeled with the run ID in `resources.json`. They are investigation artifacts, not restored development resources. Their source-to-copy mappings are recorded; only copies were altered by recovery/startup. No helper remains running. Cleanup of these copies can be a separately reviewed bounded action; no broad prune is appropriate.

## Recommended next procedure — approval required before initialization

1. Accept the present finding: none of these candidates establishes authentic owner recovery. If the owner wants further original-data salvage, retain all candidates and seek an independently held owner backup or pre-deletion disk snapshot; do not erase that option by overwriting or pruning resources. No reliable owner-data RPO can be stated.
2. **Recommended for resuming development:** explicitly approve clean initialization into a new, dedicated development volume/project using reviewed current Flyway migrations. Record that this is a reset, not recovery of the lost owner database, and that all original database contents remain unavailable unless recovered separately. Do not reuse the demo, UI.5.R or an anonymous original as the target. No synthetic fixture merge or fabricated movement history.
3. In the approved new environment, validate all migrations through the current source version, schema/constraints/triggers, roles, sequences and current binary/schema compatibility. Existing historical development images are older binaries; any necessary new build requires approval and new identity/evidence. Missing old images need not be rebuilt merely to proceed, and must not be relabeled as the accepted originals.
4. Run the scoped authentication/authorization, exact-value, inventory/valuation/reporting and representative posting/recovery/idempotency checks listed in REC.1 below on explicitly synthetic fixtures. Verify backup creation and a separate restore drill for the new lineage before normal development use. Run broader regression only where the authorized source/image/schema changes warrant it. Reuse UI.5.R evidence for its unchanged original scope; no such regression was run in REC.2.

**REC.2 complete; stop after this recommendation.** No development restore or initialization, original-data overwrite, historical image rebuild, commit, tag, push, deployment or Task 14 work occurred. Cost remains **0 VND**. All Task 13 security/release blockers and UI accessibility limits remain in force. **Task 14 remains NOT READY.**

---

## Historical REC.1 assessment

The following is retained history; REC.2 findings above govern current classification and recommendation.

# REC.1 — Development Environment Recovery Assessment

Date: 2026-12-10, Asia/Saigon. Budget: **0 VND**. Scope: read-only assessment.

**The development container `stockflow-db` and volume `stockflow-wms_pgdata` are absent. No verified backup of the original development database was found in the searched locations. Original owner-data recovery is therefore unproven.** The production demo, stopped UI.5.R environment, source, secrets and historical evidence remain available within the checks below. Seven of nineteen accepted image references remain exact; twelve are absent. No restore, database recreation, image load/build, resource deletion, deployment or Task 14 work was performed.

Recommended decision: preserve the remaining resources, investigate unidentified PostgreSQL volumes and any owner-held offline/snapshot backups before approving a replacement development database. A clean development environment is feasible, but it must be explicitly accepted as a reset with possible total loss of the original database contents. Synthetic data must not be presented as recovered owner data.

## Incident and assessment boundaries

The owner reports accidental `docker image prune -a` and `docker compose down -v`. Current inventory is consistent with loss of the named development volume and historical unused images. Command execution times and the complete pre-incident resource set were not independently reconstructed. `docker-compose.yml` identifies `stockflow-db`, PostgreSQL 16, and the `pgdata` volume. There is no surviving `stockflow-db`, `stockflow-backend` or `stockflow-frontend` container.

Evidence was written only to new REC.1 assessment files and this report. Docker calls were inspect/list/space-usage operations or an existing-demo PostgreSQL SELECT fingerprint query. No new container was created. Remaining volume metadata was read through Docker Desktop's existing WSL filesystem share; clusters were not started, mounted into new containers, repaired or restored. No credentials, database rows or key bodies are included in this report.

## Remaining Docker resources

Full container/image/volume inventory (private evidence: `backend/logs/rec1/docker-inventory.json`) and space usage (private evidence: `backend/logs/rec1/disk-usage.txt`) retain identifiers, labels, mounts, start times and sizes.

| Resource | Observed condition | Recovery significance |
|---|---|---|
| `stockflow-wms_pgdata` / `stockflow-db` | Both absent | Original development persistence is unavailable through its former Docker objects. |
| `stockflow-prod-demo-cb279e7475ac` | Backend, frontend, proxy and PostgreSQL running and healthy; migrator exited 0 | Synthetic production demo remains available. Its database is not owner development data. |
| `stockflow-prod-ui5r-873449ca0f` | Backend, PostgreSQL and migrator stopped; PostgreSQL volume retained | Review fixture environment preserved; not started during REC.1. Exited-container health fields are stale and do not establish a new startup failure. |
| Images | 7 references present | Four security runtime images, two historical development application images and `postgres:16`. |
| Volumes | 26 total | Two StockFlow production/review volumes, unrelated `evenly_pgdata`, and 23 anonymous volumes. No cleanup authorized. |
| Build cache | Docker reports approximately 6.364 GB | May help a future approved rebuild; not an exact-image backup or database backup. No cache export/build attempted. |

The surviving application development images are `stockflow-wms-backend:latest` and `stockflow-wms-frontend:latest`. Their IDs still match accepted history. Their existence does not recover a database stored in a removed named volume, nor prove those older binaries match today's source/schema.

### Unidentified volume candidates

Read-only cluster metadata (private evidence: `backend/logs/rec1/volume-content-metadata.json`) identifies PostgreSQL 16 cluster directories in **22 of 23 anonymous volumes**. One anonymous volume has no detected cluster and only 89 bytes of Docker-reported usage. Cluster system identifiers and database OID directory names were recorded without reading business rows. Several clusters have an additional OID directory `16384`; others have only the standard OID directory names. This metadata cannot establish their logical database names, user tables, completeness, owner provenance or equivalence to the lost database.

These volumes have anonymous labels, no current container links and no established association with `stockflow-wms_pgdata`. They are **unclassified recovery candidates**, not verified owner backups and not automatically disposable test data. `evenly_pgdata` is labeled as a different project and must remain untouched. A later approved investigation should work on copies, identify database/schema/content lineage, and compare the historical 47-table owner fingerprints before making recovery claims. No anonymous volume was attached or booted in REC.1.

## Backup and archive search

Search inventory (private evidence: `backend/logs/rec1/backup-search.json`) records 715 extension-matched files, many of which are migration scripts or unrelated archives. Search covered the repository (including ignored evidence/candidates), Desktop, Documents, Downloads, OneDrive, WorkSpace, IdeaProjects, `source`, available E: storage, StockFlow directories under `%LOCALAPPDATA%`, and backup/recovery/StockFlow-named directories at the profile and C: roots. Reparse points, dependency/cache trees and system directories were excluded. The completed traversal recorded no access errors. This is not an exhaustive disk forensic scan, cloud-account search or inspection of disconnected media.

The documented backup guide uses an owner-selected external protected directory; its placeholders do not establish an actual owner backup. The concrete external demo location is documented in `docs/guides/ZERO_COST_DEPLOYMENT_PLAN.md` and `backend/logs/phase1310b/instance.json`.

| Location / evidence | Finding | Classification |
|---|---|---|
| `%LOCALAPPDATA%\StockFlow-Private-Backup` | Directory exists with zero entries | No recoverable backup currently present. Its name alone is not proof a completed backup once existed. |
| `%LOCALAPPDATA%\StockFlowDemo-<instance>\backups` and `authenticated-staging` | Matching 399,542-byte custom dump and staging copy, snapshot 2026-12-10 12:41:11 local; manifests match size/SHA-256 | Verified bytes of a **synthetic demo** backup, not original development data. |
| Same directory, `final-acceptance-0723219aa6\backups` and staging | Matching 404,208-byte custom dump and staging copy, snapshot 2026-12-10 13:31:32 local; manifests match size/SHA-256 | Later **synthetic demo** backup. |
| Demo `encrypted-copy` and backup folders | `.dump.cms` / `.sealed.json` pairs and recovery-key/passphrase directories remain | Historical encrypted synthetic recovery evidence. No new unseal, cryptographic authentication or restore performed. |
| `backend/logs/ui5r/fresh-root-data.sql`, `reset.py` | Fresh isolated root snapshot plus explicit SQL synthetic fixtures | Recreates review fixtures; not a development backup. |
| Desktop `stockflow_demo_seed.sql`, frontend fixture scripts and migrations | Seed/test/schema inputs | Do not recover original transactions, users or credentials. |
| Frontend release ZIP and `stockflow-v0.13.0-local-review.zip` | Accepted application/review artifacts remain | Not original database backups. |
| Other `.sql` / `.bak` search hits | Unrelated SQL files and browser preference backups | No verified StockFlow owner-data backup identified. |
| Historical owner fingerprints | 47-table aggregate fingerprints and prior verification records survive | Comparison evidence only; hashes/counts cannot reconstruct lost rows. |

The two demo snapshots above are two generations with staging duplicates, not four independent backups. Manifest equality verifies bytes against recorded manifests; it does not prove they contain original owner data or independently authenticate new recovery media. Integrity/provenance details (private evidence: `backend/logs/rec1/integrity-and-provenance.json`).

Docker Desktop's current disk files remain at `%LOCALAPPDATA%\Docker\wsl\disk\docker_data.vhdx` (21,571,305,472 bytes) and `main\ext4.vhdx` (109,051,904 bytes). These are active VM disks, **not known pre-deletion snapshots**. No offline disk copy, undelete, compaction or forensic recovery was attempted. If owner-data salvage is the priority, coordinate an approved preservation plan before additional Docker writes; do not stop the active demo or copy its live disk as though that were a consistent backup without an agreed procedure.

## Accepted images and exact-image archives

The UI.5.R pre-review baseline contains 19 image references. All seven present references match their recorded IDs: four `stockflow-security-e98910f52fdf` runtime images, both `stockflow-wms-*` application images, and `postgres:16`. The following twelve references are missing; complete expected digests are retained in the inventory JSON.

| Missing accepted reference | Expected ID prefix |
|---|---|
| `stockflow-security-e98910f52fdf:frontend-build-stage` | `ea2eb2758366` |
| `stockflow-security-e98910f52fdf:migrator-build-stage` | `1e544281bf9b` |
| `stockflow-security-e98910f52fdf:backend-build-stage` | `58a984a6acf7` |
| `stockflow-backend:phase138-844cddab9093` | `76e3f42c28af` |
| `stockflow-ci-fb1b6d115187:migrator` | `57624302656e` |
| `stockflow-migrator:phase133` | `d6dcbf2cf2fa` |
| `stockflow-frontend:phase132` | `e7ba88ff3502` |
| `stockflow-ci-fb1b6d115187:frontend` | `70a387947b56` |
| `stockflow-backend:phase131` | `18bce8afdc39` |
| `stockflow-ci-fb1b6d115187:backend` | `ea13826b1e27` |
| `postgres:latest` | `4ea94de574c1` |
| `testcontainers/ryuk:0.14.0` | `7c1a8a9a47c7` |

One exact runtime recovery archive was found:

`%LOCALAPPDATA%\StockFlowDemo-<instance>\portable-images.tar`

Size: **287,596,032 bytes**. SHA-256: `1c5092c22e03d9ed24ef55777e81fcf3f64d3b269ab89c2322a777799e091b15`.

Size/hash match the accepted Phase 13.10.B portable-image evidence and Phase 13.11 integrity record. Its OCI index contains the exact four security runtime index digests in `deployment/images.lock.json`, and their index blob hashes match. These four images are already present; loading the archive is unnecessary now. **It does not cover the twelve missing historical references.** No exact recovery archive for those twelve was found in the searched locations. A future digest-pinned registry retrieval is only a possibility, subject to actual availability and separate approval; a rebuild or mutable tag pull must not be labeled the old accepted image.

The archive's Docker `manifest.json` configuration hashes differ from the OCI image-index identities; these are different digest types, not evidence of corruption. Archive configuration metadata (private evidence: `backend/logs/rec1/image-archives.json`) and validated OCI index identities (private evidence: `backend/logs/rec1/integrity-and-provenance.json`) preserve both scopes. No extraction to disk or `docker load` occurred. Historical exact-image preservation is now **7/19**, so old all-images-present results remain historical, not current passes.

## Preservation verification

- All **47 production-demo business table fingerprints** match the retained baseline. Authentication audit rows are excluded under the original comparison policy. All four demo services remain healthy and retain their original start times.
- All eight surviving containers retain their states/start times across REC.1. UI.5.R remains stopped; its named volume, configuration, test-password file, SQL snapshot, reset script and candidate `dist/index.html` exist. The earlier successful restore/login/shutdown evidence remains unchanged. Its stopped database was not started or queried, so this assessment verifies fixture-file and resource preservation, not a fresh logical integrity test of that database.
- The 2,244-file pre-UI.5.R baseline has only the eleven previously authorized browser-test/report differences. No unexpected baseline file difference was found. This covers retained source, repository secrets and prior evidence. Existing uncommitted/untracked work was preserved; Git cleanliness is not claimed.
- External demo and UI.5.R private trees contain 174 and 20 files respectively. Aggregate fingerprints and counts remain unchanged over the REC.1 observation interval. This establishes current existence and in-assessment preservation, not retrospective proof against a complete pre-incident external-secret baseline. Secret values were not disclosed. The portable archive has a separate accepted historical hash check.
- Original owner data cannot be fingerprinted because its container/volume are absent. No replacement database was initialized, and no synthetic database was substituted for that check.

Final preservation record (private evidence: `backend/logs/rec1/final-preservation.json`). Earlier acceptance reports and preservation JSON files were not overwritten. The initial search hit a dangling Documents junction; the traversal was corrected to skip reparse points and rerun, preserving the first Docker inventory. This was a filesystem search correction, not a recovery operation.

## Recovery options and expected loss

| Option | Evidence / expected loss | Decision needed |
|---|---|---|
| Find an authentic owner backup or pre-deletion host/VM snapshot | Best prospect for original data. Loss equals writes after the verified snapshot plus any unrecoverable/inconsistent records; no verified owner snapshot time exists yet. | Owner identifies offline media, other machines, File History/previous versions or other backup locations; approve a bounded investigation. |
| Investigate copies of anonymous PG16 clusters | May reveal relevant data, but provenance and completeness are unknown. Cannot state an RPO or count recovered owner rows. | Approve consistent copying and quarantined inspection of selected candidates; never boot original anonymous volumes. |
| Forensic salvage of the Docker disk | Uncertain; deleted blocks may have been reused or discarded. Current VHDX existence is not a recovery guarantee. | Approve preservation/outage/storage plan first. No paid service is assumed or authorized. |
| Clean development reset using current source/migrations | Restores development capability, **not original data**. If no authentic recovery source is found, all original database contents must be treated as unavailable. | Explicit approval to create a new development project/volume and accept the data-loss boundary. |
| Synthetic demo/UI.5.R clone | Can supply disposable test examples only; provides no recovery of original owner rows. | Only approve for clearly labeled synthetic testing; never merge into or relabel as owner recovery. |

The documented 24-hour backup RPO and 60-minute RTO are operational targets, not measured recovery guarantees for the lost development volume. Actual loss and recovery duration are **unknown**. Source/migrations can reproduce schema and permitted behavior; they cannot reconstruct lost inventory, orders, movements, valuations, users, password hashes, sessions or audit history. Partial manual re-entry requires separate provenance/reconciliation and must preserve business rules.

## Recommended procedure — proposal only, not executed

1. Obtain the owner's choice between original-data salvage and an explicitly accepted clean development reset. Preserve the current demo, UI.5.R volume, orphan volumes, archive and private files. Do not run default development Compose startup, prune, compact, migrate or initialize against any candidate.
2. If further salvage is approved, locate owner-held backups/snapshots and inspect copies of selected anonymous clusters in quarantine. Record hashes, PG major, cluster identity, source/time, clean-shutdown/consistency state, schema lineage and owner-data provenance. Compare the retained owner fingerprints where the snapshot time is comparable. Do not infer row content from fingerprints or force matching hashes by editing data.
3. Select a recovery source only after proving it is owner development data. Use a **new** isolated PG16 project, new target volume and loopback/private networking. Validate exact database target and image identity before every write. Restore to a new database; never overwrite the demo, UI.5.R or the deleted volume name as a shortcut. Production-oriented `backup.py` role/layout assumptions may differ from development dumps: inspect and plan compatible role/grant mapping without weakening its guards. No generic restore command is safe to prescribe before a real source is selected.
4. If no authentic source is recoverable and the owner approves a reset, create a new development environment from reviewed source and migrations. Keep it distinct from historical owner-data lineage. Use synthetic seeds only with explicit labels. Select binaries compatible with current source/schema; the old surviving development images are not automatic current acceptance. An approved rebuild produces new evidence and identity, not a restored historical image.
5. Perform recovery verification below, document exact loss/unknowns and obtain owner acceptance before making the recovered/reset environment the development default. Keep previous evidence immutable and write new recovery records. Establish and verify a protected development backup with known custody before routine use resumes; scheduling/retention activation requires its own authorization.

### Required checks after an approved recovery

First verify restored schema, Flyway history/checksums, constraints/triggers, sequences/identities, role/grant mapping, database encoding and PostgreSQL major. Compare authenticated backup-time row counts/fingerprints where available. Reconcile inventory, movements, reservations, valuation and document states; report every gap and the snapshot's time boundary. Never manufacture missing transactions to satisfy an invariant.

Then run scoped login/refresh/logout, role/warehouse/financial-field denial and revoked-access checks, followed by representative receipt/issue/reservation/transfer/adjustment/stocktaking workflows with independent approvals, exact decimal/identifier handling, stale-version conflicts and original idempotent recovery/replay. Verify reporting/CSV consistency and limits against the selected data. Use disposable synthetic scenarios for write checks, separated from recovered owner data.

If application images, source or schema must change, run the affected backend/frontend tests and the appropriate broader acceptance suites for that change. Missing historical build/Testcontainers images may require separately approved exact retrieval or new builds. Unchanged UI.5.R passes remain reusable evidence for their original synthetic environments; they do not certify a newly recovered database. No regression suite was run during REC.1.

## Stop decision

**REC.1 assessment complete. No verified original-data recovery path has yet been established; no recovery action is approved or executed.** Production demo and review resources are preserved within the stated verification limits. Maintain all Task 13 blockers: 21 High build-tool CVEs, five Medium findings, historical-secret provenance, independent-host recovery, physical offline media, disk encryption, operational scheduling and remote CI acceptance. UI accessibility limits also remain. **Task 14 remains NOT READY and was not started.** Cost: **0 VND**. No commit, tag, push or deployment.
