"""Local PostgreSQL 16 custom archives. Never accepts owner/dev containers.
Run --help; recovery always creates a new quarantined database, never drops one.
Docker operator access is required; backup SQL runs under a restricted role.
"""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import time
from image_policy import locked,postgres_allowed

ROOT = Path(__file__).resolve().parent.parent
PG = locked()['postgres']['image']


def run(argv, data=None):
    p = subprocess.run(argv, input=data, capture_output=True, timeout=600)
    if p.returncode:
        raise RuntimeError('Database recovery operation failed; private output withheld')
    return p.stdout


def guard(container):
    item = json.loads(run(['docker', 'inspect', container]))[0]
    project = (item['Config'].get('Labels') or {}).get('com.docker.compose.project', '')
    if not re.fullmatch(r'stockflow-(?:prod[a-z0-9_-]*|phase135-[a-f0-9]{8,})', project):
        raise ValueError('Only an explicit isolated production Compose database is allowed')
    if (item['Config'].get('Labels') or {}).get('com.docker.compose.service') != 'postgres':
        raise ValueError('Expected production postgres service')
    if not postgres_allowed(item) or item['HostConfig'].get('PortBindings'):
        raise ValueError('Expected accepted private PostgreSQL 16 image')
    return item


def sql(container, query, database='stockflow'):
    guard(container)
    return run(['docker', 'exec', '-i', container, 'psql', '-X', '-qAt', '-v', 'ON_ERROR_STOP=1',
                '-U', 'postgres', '-d', database], query.encode()).decode().strip()


def protected(path, create=False):
    path = Path(path).absolute()
    if path.is_symlink() or any(p.is_symlink() for p in path.parents):
        raise ValueError('Symlink storage rejected')
    if path.is_relative_to(ROOT) and not path.is_relative_to(ROOT / 'backend/logs/phase136'):
        raise ValueError('Backup storage must be outside repository or ignored drill evidence')
    if create:
        path.mkdir(parents=True, exist_ok=False)
        if os.name == 'nt':
            identity = run(['whoami']).decode().strip()
            run(['icacls', str(path), '/inheritance:r', '/grant:r', identity + ':(OI)(CI)F', 'SYSTEM:(OI)(CI)F'])
        else:
            path.chmod(0o700)
    if not path.is_dir():
        raise ValueError('Missing protected storage')
    if os.name == 'nt':
        marker = path / '.storage-policy'
        if create:
            marker.write_text('protected local backup storage\n'); marker.chmod(0o400)
        from secret_policy import permissions
        permissions([marker])
    elif path.stat().st_uid != os.getuid() or path.stat().st_mode & 0o077:
        raise ValueError('Storage must be owner-controlled mode 0700')
    return path


def source_database(database):
    if database != 'stockflow' and not re.fullmatch(r'sf_recovery_[a-f0-9]{12,32}', database):
        raise ValueError('Unexpected production source database')
    return database


def provision_reader_role(container):
    # A dedicated local peer identity: no LOGIN password, no owner credentials.
    # pg_dump executes as postgres OS user but SET ROLE limits SQL privileges.
    sql(container, """DO $$ BEGIN
      IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='stockflow_backup') THEN
        CREATE ROLE stockflow_backup NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE;
      END IF; END $$;""")
    if sql(container, "SELECT NOT (rolcanlogin OR rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls) FROM pg_roles WHERE rolname='stockflow_backup'") != 't':
        raise ValueError('Existing backup role has unexpected elevated privileges')
    if sql(container,"SELECT NOT EXISTS(SELECT 1 FROM pg_auth_members WHERE member=(SELECT oid FROM pg_roles WHERE rolname='stockflow_backup'))")!='t':
        raise ValueError('Backup role membership must not inherit privileged identities')


def provision_reader(container, database='stockflow'):
    source_database(database)
    provision_reader_role(container)
    sql(container, """GRANT USAGE ON SCHEMA public TO stockflow_backup;
      GRANT SELECT ON ALL TABLES IN SCHEMA public TO stockflow_backup;
      GRANT SELECT ON ALL SEQUENCES IN SCHEMA public TO stockflow_backup;
      ALTER DEFAULT PRIVILEGES FOR ROLE stockflow_owner IN SCHEMA public GRANT SELECT ON TABLES TO stockflow_backup;
      ALTER DEFAULT PRIVILEGES FOR ROLE stockflow_owner IN SCHEMA public GRANT SELECT ON SEQUENCES TO stockflow_backup;
    """, database)
    sql(container, f'GRANT CONNECT ON DATABASE {database} TO stockflow_backup', 'postgres')


def migration_hash():
    h = hashlib.sha256()
    for p in sorted((ROOT / 'backend/src/main/resources/db/migration').glob('*.sql')):
        h.update(p.name.encode()); h.update(p.read_bytes())
    return h.hexdigest()


def backup(container, storage, database='stockflow'):
    guard(container)
    source_database(database)
    storage = protected(storage)
    name = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ') + '-' + secrets.token_hex(6)
    part, archive = storage / (name + '.partial'), storage / (name + '.dump')
    start = time.monotonic()
    # Custom format pg_dump uses a single consistent MVCC snapshot; sequences
    # are nontransactional PostgreSQL objects. Quiesce writers for exact cutover.
    with part.open('xb') as output:
        p = subprocess.run(['docker', 'exec', container, 'pg_dump', '-U', 'postgres',
                            '--role=stockflow_backup', '-d', database, '-Fc', '--no-password',
                            '--lock-wait-timeout=10s'], stdout=output, stderr=subprocess.PIPE, timeout=600)
        output.flush(); os.fsync(output.fileno())
    if p.returncode:
        raise RuntimeError('Backup failed; partial retained, never eligible for retention/restore')
    digest = hashlib.sha256(part.read_bytes()).hexdigest()
    manifest = {'format': 1, 'postgres_major': 16, 'migration_sha256': migration_hash(),
                'archive': archive.name, 'sha256': digest, 'bytes': part.stat().st_size,
                'snapshot_started_utc': name[:16], 'completed_utc': datetime.now(timezone.utc).isoformat(),
                'duration_seconds': round(time.monotonic()-start, 3), 'encryption': 'none-local-protected-only'}
    # Archive then manifest: only the manifest publishes a completed backup.
    part.rename(archive)
    destination = storage / (name + '.json')
    with destination.with_suffix('.json.partial').open('x') as output:
        json.dump(manifest, output, indent=2); output.flush(); os.fsync(output.fileno())
    destination.with_suffix('.json.partial').rename(destination)
    return destination, manifest


def verify(manifest_path):
    path = Path(manifest_path).absolute()
    protected(path.parent)
    if path.is_symlink() or path.suffix != '.json':
        raise ValueError('Expected regular completed manifest')
    m = json.loads(path.read_text())
    if m.get('format') != 1 or m.get('postgres_major') != 16 or m.get('migration_sha256') != migration_hash():
        raise ValueError('Incompatible archive or application migration inventory')
    if not re.fullmatch(r'[0-9]{8}T[0-9]{6}Z-[a-f0-9]{12}\.dump', m.get('archive', '')):
        raise ValueError('Unsafe archive name')
    archive = path.parent / m['archive']
    if archive.is_symlink() or not archive.is_file() or archive.stat().st_size != m['bytes']:
        raise ValueError('Missing or incomplete archive')
    if hashlib.sha256(archive.read_bytes()).hexdigest() != m['sha256']:
        raise ValueError('Archive SHA-256 mismatch')
    return archive, m


def restore(container, manifest_path, target):
    guard(container)
    if not re.fullmatch(r'sf_recovery_[a-f0-9]{12,32}', target):
        raise ValueError('Recovery requires a new sf_recovery_<random hex> database')
    archive, manifest = verify(manifest_path)
    if sql(container, f"SELECT 1 FROM pg_database WHERE datname='{target}'", 'postgres'):
        raise ValueError('Existing database refused; no overwrite option exists')
    # Required identities are provisioned separately, never exported with hashes.
    if sql(container, "SELECT count(*) FROM pg_roles WHERE rolname IN ('stockflow_owner','stockflow_migrator','stockflow_runtime')") != '3':
        raise ValueError('Provision fresh production roles before recovery')
    if sql(container, "SELECT bool_and(NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)) FROM pg_roles WHERE rolname IN ('stockflow_owner','stockflow_migrator','stockflow_runtime')") != 't':
        raise ValueError('Unexpected elevated recovery roles')
    # Custom archives retain ACL/default-ACL references to this NOLOGIN identity.
    # Fresh replacement clusters lack it; provision/validate before import.
    provision_reader_role(container)
    start = time.monotonic()
    sql(container, f'CREATE DATABASE {target} OWNER stockflow_owner TEMPLATE template0', 'postgres')
    sql(container, f'REVOKE ALL ON DATABASE {target} FROM PUBLIC; REVOKE CONNECT ON DATABASE {target} FROM stockflow_runtime, stockflow_migrator', 'postgres')
    # Single transaction and exit-on-error: failed archives never partially commit.
    with archive.open('rb') as source:
        p = subprocess.run(['docker', 'exec', '-i', container, 'pg_restore', '-U', 'postgres',
                            '--exit-on-error', '--single-transaction', '-d', target], stdin=source,
                           capture_output=True, timeout=600)
    if p.returncode:
        raise RuntimeError('Restore failed; new database remains quarantined; inspect before disposal')
    # Never revive credentials from an earlier snapshot. Also defeats old access
    # JWTs through existing per-user security-version validation.
    # A simple snapshot_version+1 could match a token issued and later revoked
    # after the snapshot. Use a fresh recovery epoch instead of reusing that value.
    recovery_epoch = (1 << 60) + secrets.randbelow(1 << 60)
    sql(container, f"""BEGIN;
      UPDATE refresh_tokens SET revoked_at=greatest(clock_timestamp(),created_at) WHERE revoked_at IS NULL;
      UPDATE users SET security_version={recovery_epoch};
      REVOKE ALL ON SCHEMA public FROM PUBLIC;
      GRANT USAGE ON SCHEMA public TO stockflow_runtime;
      GRANT SELECT,INSERT,UPDATE,DELETE ON ALL TABLES IN SCHEMA public TO stockflow_runtime;
      GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO stockflow_runtime;
      REVOKE ALL ON public.flyway_schema_history FROM stockflow_runtime;
      GRANT SELECT ON public.flyway_schema_history TO stockflow_runtime;
      COMMIT;""", target)
    # CONNECT stays closed until explicit operator validation/cutover.
    return {'target': target, 'restore_seconds': round(time.monotonic()-start, 3),
            'sha256': manifest['sha256'], 'quarantined': True}


def retain(storage, keep):
    if keep < 2:
        raise ValueError('Keep at least two completed generations')
    folder = protected(storage)
    complete = []
    for path in folder.glob('*.json'):
        try:
            archive, manifest = verify(path)
            complete.append((path, archive, manifest['completed_utc']))
        except (ValueError, KeyError, OSError):
            continue  # Corruption must never cause removal of a good generation.
    for path, archive, _ in sorted(complete, key=lambda pair: pair[2], reverse=True)[keep:]:
        archive.unlink(); path.unlink()


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('action', choices=['init-storage', 'provision-reader', 'backup', 'verify', 'restore', 'retain'])
    p.add_argument('--container'); p.add_argument('--storage'); p.add_argument('--manifest')
    p.add_argument('--target'); p.add_argument('--keep', type=int, default=7)
    p.add_argument('--database', default='stockflow')
    a = p.parse_args()
    try:
        if a.action == 'init-storage': protected(a.storage, create=True)
        elif a.action == 'provision-reader': provision_reader(a.container, a.database)
        elif a.action == 'backup': print(json.dumps(backup(a.container, a.storage, a.database)[1]))
        elif a.action == 'verify': print(json.dumps(verify(a.manifest)[1]))
        elif a.action == 'restore': print(json.dumps(restore(a.container, a.manifest, a.target)))
        else: retain(a.storage, a.keep)
    except Exception as e:
        raise SystemExit('Backup/recovery refused or failed: ' + type(e).__name__)


if __name__ == '__main__':
    main()
