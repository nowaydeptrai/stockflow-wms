# Attended localhost demonstration

Scope: synthetic/non-sensitive data on the existing host, zero additional spending, no operational warehouse reliance, no SLA. **Designated operator and accountable project owner: the StockFlow WMS owner (the user)**, explicitly confirmed on 2026-12-12. The owner acknowledged application/database health checks, latest encrypted-backup success, unresolved-warning review, HTTPS/authentication checks and postponing demonstrations on critical security, data-integrity or recovery issues. No unattended production acceptance or SLA follows from this acknowledgment.

## Before each demonstration

1. Confirm the intended demo host/project, synthetic data, free disk and existing protected backup/key paths privately. Keep all existing resources/backups; no prune, reset, rebuild or automatic archive deletion.
2. Confirm the user is logged on and Docker Desktop is available. Inspect existing service health; start an existing service only after confirming the intended target and authorization. Do not initialize or replace a stopped development database.
3. Inspect the exact `\StockFlowTask13\` tasks and protected latest/history records. A Ready task is not a successful run. Failure/nonzero results require investigation; never clear a status to manufacture success.
4. Verify a fresh successful encrypted backup in the intended lineage, ciphertext/manifest integrity and successful copied-envelope authentication. The current default `retention_mode=preserve` never deletes old archives; `keep` alone is not deletion approval. Monitor disk growth; stop and ask the owner if storage becomes insufficient.
5. Confirm monitor and watchdog PASS against current service health and certificate/backup age. Keep earlier failure records. If a scheduled job missed its run while Docker/host was unavailable, run a reviewed exact job through Task Scheduler or CLI, label it attended, then inspect its result.
6. Verify ordinary Edge opens `https://localhost:18443/login` with normal certificate validation, the exact approved public CA and a fresh controlled session. No certificate-ignore flags or warning bypass. Sign in with the existing least-privilege synthetic account, read permitted data, refresh, log out and verify protected-route denial.

## During and after

- Operator remains present. Keep the demo loopback-only; do not expose ports externally or use real customer/warehouse data. Do not promise availability, production capacity, RPO/RTO or disaster recovery.
- Watch local status/events during the demonstration and on any error. Existing Windows warning event 114 is a local notification, not remote paging. A powered-off/logged-out host cannot alert.
- On backup, health, trust, storage, authorization or data-integrity failure, pause the demonstration. Preserve logs/backups and identify the failure; do not reset data, rotate credentials, bypass TLS or force a rollback.
- Recheck health/status after the demo, log out only the verification session, record time and operator acknowledgment, and leave unrelated sessions/resources unchanged.
- For restore, use a new `sf_recovery_<random>` quarantined database only. Verify fingerprints, migrations, revoked sessions, constraints/indexes and denied runtime CONNECT. No overwrite, cutover or deletion without separate approval. The new verification database is retained for review.

## What this accepts and what it does not

An owner-approved attended procedure can satisfy the Local/Demo operating model. It cannot establish multi-day unattended reliability, genuine host-offline catch-up, independent custody, disaster recovery or production guarantees. Scheduled tasks remain useful best-effort controls; their installation and successful manual starts are not unattended acceptance.

Leaf expiry: 2027-03-12 02:26:40 UTC+7. CA expiry: 2027-12-12 02:26:39 UTC+7. Plan a separately authorized renewal before watchdog warnings/expiry; do not rely on old-chain rollback after its validity margin. See [CA procedure](DEMO_CA_TRUST_PROCEDURE.md).
