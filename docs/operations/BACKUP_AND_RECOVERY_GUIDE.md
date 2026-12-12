> Approved scope (2026-12-12): [Local/Demo](../release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md) requires usable encrypted backup and same-host restoration; independent-host/offline/separate-custody qualification is [DEFERRED / NOT VERIFIED for production](../release/PRODUCTION_READINESS_BACKLOG.md). A fresh archive restored into a new retained quarantined DB with 47 business comparisons matching; no existing database was overwritten. Default job retention now preserves every archive, including legacy configs. Never run old retention/delete examples under the preserve-all instruction. Follow the [attended procedure](ATTENDED_DEMO_RUNBOOK.md); no RPO/RTO guarantee is made. Earlier evidence remains historical.

# Database backup and recovery

Phase13.9 adds `deployment/backup_crypto.py` for signed, authenticated encrypted
offline envelopes and tests isolated decryption/restore with synthetic data. Follow
the [current encrypted-copy runbook](DISASTER_RECOVERY_RUNBOOK.md). This partially
addresses Phase13.6's encryption gate; physical offline media, disk encryption,
replacement-host recovery and operational scheduling remain unverified. Preserve
Phase13.6 CONDITIONAL PASS and the current release/security block. The new PG16
Alpine candidate requires a **fresh** ICU/UTF8 volume and logical restore; never
switch an owner's existing PostgreSQL volume to it.

Phase 13.6 uses PostgreSQL 16 native custom-format `pg_dump` and `pg_restore` on
the accepted private production Compose service. No owner/development database
is an eligible destination. No external upload, paid service or public deployment
is required. See [the incident runbook](DISASTER_RECOVERY_RUNBOOK.md).

## Operational commands

Run from the repository root with the existing Python installation. Substitute
the exact production postgres container ID obtained from the guarded production
stack. Do not select a container by a loose name match. These tools validate its
Compose project/service labels, pinned PostgreSQL image and absence of host ports.
Docker administration remains a privileged trust boundary, including label forgery.

```powershell
python deployment/backup.py init-storage --storage <external-protected-directory>
python deployment/backup.py provision-reader --container <production-postgres-id>
python deployment/backup.py backup --container <production-postgres-id> --storage <external-protected-directory>
python deployment/backup.py verify --manifest <completed-manifest.json>
python deployment/backup.py restore --container <fresh-production-postgres-id> --manifest <completed-manifest.json> --target sf_recovery_0123456789abcdef
python deployment/backup.py retain --storage <external-protected-directory> --keep 7
```

Generate a fresh random hexadecimal recovery suffix for each attempt. An existing
target, `stockflow`, development container, missing artifact, unsupported major,
changed migration inventory, unsafe path, size mismatch or SHA-256 mismatch fails
closed. There is no overwrite, drop, clean or force option. Failure leaves a new
database quarantined for investigation, never replaces a working database.

## Consistency, access and storage

`pg_dump -Fc` uses one transaction-consistent MVCC snapshot and waits at most ten
seconds for table locks. Normal writers may continue; DDL should be suspended.
Sequences are PostgreSQL nontransactional state: quiesce writers for an exact
cutover/fingerprint comparison. Logical dumps provide no WAL point-in-time recovery.
The backup principal is a NOLOGIN role with schema USAGE, table/sequence SELECT and
database CONNECT, including defaults for owner-created objects. It has no write,
DDL, role administration or superuser rights. `--role=stockflow_backup` limits
dump queries. This local implementation uses peer authentication inside the
database container; it injects no password into arguments/environment and exports
no global role password hashes. Docker exec authorization itself remains privileged;
this is not a remotely delegated unprivileged backup agent. For remote automation,
provision a distinct LOGIN reader through an approved secret-file channel and
restricted pg_hba rules before extending this implementation.

Store backups outside Git on protected host storage. Windows storage creation
removes inherited ACLs and permits only the current operator and SYSTEM; checks
allow administrators. Linux requires owner-controlled mode 0700. Do not broaden
ACLs to solve a service-account failure; provision a dedicated operator identity.
Completed archives/manifests inherit the directory boundary. Manifests contain
only format/version, migration inventory hash, archive basename, SHA-256, size,
timestamps, duration and encryption status. No records, credentials, host paths,
usernames, tokens, signing keys or role password hashes appear in manifests.
Database archives themselves contain sensitive records, password hashes and token
history and must be handled as secrets.

The local archive is **not encrypted** by this tool. Host ACLs are access control,
not encryption. Deployment requires full-disk encryption (for example existing
BitLocker/LUKS) and an independently encrypted offline copy on existing hardware.
Before exporting a backup off the protected host, use an authenticated encryption
format from an approved existing tool, verify decryption and SHA-256 on a recovery
machine, and keep the encryption key separately offline. Never upload backups to
external services. Phase 13.5 key provisioning alone does not implement encryption;
the local drill does not certify disk encryption or offline-copy recoverability.
SHA-256 detects accidental corruption, not malicious replacement of both manifest
and archive. Retain a protected independent digest for authenticity investigation.

Archive output first uses an exclusive `.partial` file, then publishes a completed
manifest only after successful dump, flush/fsync and hash calculation. Incomplete
files are never eligible for restore or retention. Retention validates every
candidate and removes only older completed valid pairs; minimum two generations.
Corrupt/incompatible/partial artifacts are retained for investigation and require
manual storage monitoring. A single host/disk loss can still lose every local copy.

## Scheduling and recovery objectives

Configure an OS scheduler under the protected backup operator identity to invoke:

```text
python deployment/backup-scheduled.py --container <production-postgres-id> --storage <external-protected-directory> --keep 7
```

Use absolute executable/script paths in Task Scheduler or cron. Set the working
directory to this repository, prohibit overlapping jobs, capture only sanitized
output and alert on every nonzero exit or absence of a fresh completed manifest.
The wrapper adds an exclusive storage lock, verifies the new backup before retention,
and never runs retention after a failed dump. After a crash, inspect running jobs
and partial output before removing a stale lock. Container recreation changes IDs:
update and validate the scheduled target after each deployment. No host schedule
is enabled by the drill. Frequency and retained generations are operator choices.
After recovery cutover, pass `--database sf_recovery_<actual hex>` to both the
reader provisioner and backup/scheduled commands. The default source is `stockflow`;
never keep a schedule pointed at the retired database. Use a separate protected
storage directory per deployment/database lineage to avoid mixed retention.

Initial small local deployment targets: nightly backups, **RPO at most 24 hours**
only while successful backups remain less than 24 hours old; **RTO target 60 minutes**
including diagnosis, provisioning, secret recovery, restore, validation and cutover.
Alert if backups are late. A missed run breaches the target; asynchronous schedule
completion adds backup duration to worst-case loss exposure. A tighter RPO requires
more frequent tested backups or a separately designed WAL/PITR system. These are
planning targets, not production guarantees. Actual measured drill timings/dataset
are recorded in the implementation report and exclude human response and host loss.

## Recovery compatibility

Provision the fresh production instance with the accepted init-roles script and
fresh secret files first: owner NOLOGIN, migration identity separated from runtime,
no role globals restored. Use the unchanged accepted images and migration inventory.
Custom archives preserve object ownership, grants, defaults, identity/sequence state,
foreign/check/unique constraints, indexes, business evidence and Flyway history.
`pg_restore --single-transaction --exit-on-error` rolls back failed imports. Do not
use `--no-owner`, disable constraints or run automatic migration repair to force an
incompatible dump through. Changed PostgreSQL majors, extensions, image versions or
migration sources need a separate compatibility rehearsal; this tool rejects them.

New databases are closed to runtime/migrator CONNECT. After restore, all active
refresh records are revoked and all user security versions assigned a fresh random
recovery epoch before access
is granted. This avoids predictable reuse of a post-snapshot token version; the
existing backend also requires an active, unrevoked session family. This deliberately
modifies authentication state while preserving business/audit history. Provision
fresh signing keys/issuer before production recovery cutover; old keys are never inside
database archives. Account/role revocations made after the snapshot must also be
reconciled from independent incident records before reopening service.
