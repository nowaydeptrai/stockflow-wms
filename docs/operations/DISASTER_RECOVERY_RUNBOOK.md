# Disaster recovery runbook

## Phase 13.9 encrypted-copy procedure and limits

This section supersedes the earlier statement that encrypted-copy cryptographic
recovery is wholly unverified. Local authenticated encryption and restoration of
synthetic data are tested; physical offline custody, replacement hardware, disk
encryption and operational scheduling remain open. Phase13.6 stays CONDITIONAL
PASS. Current release is also blocked by build-stage security findings; see
[docs/security/SECURITY_HARDENING_REPORT.md](../security/SECURITY_HARDENING_REPORT.md).

1. Use the restricted backup role and existing backup tool to create a new custom
   archive/manifest in protected storage. Verify it before sealing. Never select
   the owner's container or overwrite an existing database or backup generation.
2. Arrange three independent protected locations outside the repository: encrypted
   backup storage, encrypted recovery-key custody, and a CSPRNG32–72 character
   passphrase file. Use `backup.protected(..., create=True)` or the documented
   filesystem ACL procedure. Do not put a passphrase in command arguments, shell
   history, logs, Compose variables or the same directory as ciphertext/key.
3. Generate a **new** dedicated recovery-key generation (not JWT/TLS keys), then
   sign and seal the verified backup:

   ```powershell
   python deployment/backup_crypto.py keygen --directory <new-protected-key-dir> --password-file <protected-passphrase-file>
   python deployment/backup_crypto.py seal --manifest <new-backup-manifest> --certificate <key-dir>/recovery.crt --key <key-dir>/recovery.key --password-file <protected-passphrase-file>
   ```

4. Copy only the `.dump.cms` and `.sealed.json` pair to independently encrypted,
   physically offline media. Keep the recovery certificate/fingerprint in trusted
   independent custody and key/passphrase separately. The sealed manifest contains
   sanitized archive metadata; it has no credentials/business rows. File encryption
   does not replace full-disk encryption of plaintext workspaces or key custody.
   Generic tooling does **not** delete the original plaintext. Apply the approved
   retention/disposal policy separately; never modify existing owner backups.
5. On an isolated recovery environment with the reviewed crypto image already
   available, authenticate/decrypt into a **new** protected staging directory:

   ```powershell
   python deployment/backup_crypto.py unseal --manifest <offline-sealed-manifest> --destination <new-staging-dir> --certificate <trusted-recovery.crt> --key <recovery.key> --password-file <protected-passphrase-file>
   ```

   Cryptography runs with Docker network `none`; no external service receives
   backups. Wrong secrets, altered signed metadata/ciphertext, incompatible schema
   hashes and existing destinations fail closed. Securely handle any failed/new
   staging files and keep the independent original encrypted generation intact.
6. Continue the restore/quarantine/reconcile/fresh-signing workflow below. For the
   new Alpine candidate use a fresh PG16 ICU/UTF8 cluster, never an old data volume.
   The restore tool also creates/validates the restricted NOLOGIN
   `stockflow_backup` identity required by archive ACLs; it rejects elevated flags
   or inherited memberships rather than ignoring ACL import failures.
   Validate revoked sessions remain invalid, business totals/posting/audit evidence,
   sequences/indexes/constraints/Flyway and idempotent retries before granting
   runtime CONNECT. Remove only authorized synthetic fixtures after a drill.
7. Record backup age, encryption/decryption/restore/login timing and actual lost
   transactions. A local directory copy is not disconnected media or a second host.
   Keep proposed RPO24h/RTO2h provisional until scheduling/off-host/replacement-host
   exercises and operator readiness are genuinely verified.

Administrator recovery: preserve the last-active-admin guard. An existing authorized
admin can unlock accounts through the audited administration API. Complete loss of
all admin access requires independently authorized recovery in a quarantined
environment, controlled fresh credentials/signing context and post-recovery audit;
no automatic SQL password reset or owner credential rotation is provided. Do not
reuse initial-bootstrap provisioning on an existing database.

Scope: isolated StockFlow PostgreSQL 16 production recovery at 0 VND using existing
hardware. Owner persistent databases and development infrastructure are prohibited
restore targets. [Commands and backup policy](BACKUP_AND_RECOVERY_GUIDE.md).

1. Declare the incident, record UTC start/last known good write and stop application
   writers/ingress in the affected production project. Preserve incident evidence.
   Do not truncate, reset or restore over any existing database. Inventory the last
   successful backup and resulting possible data-loss window; disclose missing work.
2. Select a trusted completed backup and protected independent digest. Verify its
   hash, size, PostgreSQL major and migration inventory using `backup.py verify`.
   For missing, damaged or incomplete artifacts, keep evidence and try an earlier
   valid generation. An unavailable usable generation is a recovery blocker.
3. Provision a fresh isolated production Compose project/volume from the accepted
   images, using fresh file secrets and required roles from `init-roles.sh`. Keep
   ingress closed; do not attach owner/development volumes. Recover required signing,
   TLS and encryption keys through the separate offline secret procedure. Provision
   fresh signing keys/issuer before production cutover. For compromise, also rotate
   database credentials rather than restoring suspect keys or credentials.
4. Restore into a new random `sf_recovery_<hex>` database using `backup.py restore`.
   Record archive digest, operator, timestamps and result. An existing target is
   refused. Import errors leave a quarantined new database; investigate and retry
   with another new name rather than cleaning/overwriting the failed target.
5. Before granting CONNECT, check all expected roles/grants, Flyway V42 history and
   checksums, sequences/identity state, validated constraints and valid indexes.
   Compare business fingerprints to independently retained backup-time evidence.
   Reconcile counts, inventory physical/reserved/available quantities, valuation,
   purchase receipts, sales issues, reservation operations, movements, posting
   evidence and immutable audit history. Compare totals using exact decimals.
6. Confirm no active restored refresh sessions remain. Reconcile post-snapshot
   account disablement, permission changes and revocations from independent incident
   records. Recovery must never infer those lost changes from an older archive.
   Verify formerly revoked access/refresh credentials fail; require fresh login.
7. Explicitly grant CONNECT to `stockflow_runtime` on the new database only after
   validation. Configure the backend database URL through an isolated recovery
   overlay and recreate that backend using accepted images with Flyway/bootstrap
   disabled. Validate health, trusted HTTPS login and authorized reads/writes.
   Replay known receipt/issue idempotency keys with the original body and verify
   identical results and no duplicated movements, evidence or economic effects.
   Create a new draft to exercise restored sequences and runtime privileges.
8. Record measured restore and recovery-to-login times, full elapsed incident time,
   actual backup age and unrecovered transactions. Obtain operational acceptance
   before reopening ingress. Take a new backup, verify it and reconfigure the
   scheduled container ID and `--database` source to the recovered database. Use a
   separate protected backup directory for that database lineage. Monitor the first
   scheduled completion. Retain the old
   environment quarantined; rollback means routing back only if it remains safe
   and no divergent new writes would be lost. Never merge divergent databases by
   replaying economic posts without independent reconciliation.

For a host/disk-loss incident, local-only backups are insufficient. Restore the
independently encrypted offline copy on existing replacement hardware and verify
its key/digest first. Offline-copy, disk-encryption and replacement-host drills
remain operational prerequisites, not demonstrated by the local restore test.

Historical secret-scan findings remain visible and unresolved until the unavailable
original report/commit can be correlated. A successful database drill does not
close those findings or authorize publication. The original recovery checkpoint
stopped before Phase13.7; current Phase13.9 work stops before Phase13.10.
