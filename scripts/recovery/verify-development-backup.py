import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
"""Native development backup and actual bounded restore verification.
Production backup.py guards remain unchanged and are not used for owner dev SQL.
"""
import json,subprocess,hashlib,secrets,sys,datetime,zlib
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/rec3';s=json.loads((o/'instance.json').read_text());sys.path.insert(0,str(r/'deployment'));from backup import protected
private=Path(s['private_directory']);storage=private/'development-backups';protected(storage,create=True)
def run(a,data=None):
 p=subprocess.run(a,input=data,capture_output=True,timeout=180)
 if p.returncode:raise RuntimeError('Development backup/verification failed; private values withheld')
 return p.stdout
def sql(q,db='stockflow'):return run(['docker','exec','-i','stockflow-db','psql','-X','-qAt','-v','ON_ERROR_STOP=1','-U','stockflow','-d',db],q.encode()).decode().strip()
item=json.loads(run(['docker','inspect','stockflow-db']))[0];assert item['Config']['Labels']['com.docker.compose.project']=='stockflow-wms';assert [m['Name'] for m in item['Mounts'] if m['Type']=='volume']==['stockflow-wms_pgdata']
tables=json.loads(sql("SELECT json_agg(tablename ORDER BY tablename) FROM pg_tables WHERE schemaname='public';"));assert len(tables)==49
def fingerprint(db='stockflow'):
 q='BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;\n'+'\n'.join(f"SELECT '{t}',count(*),md5(coalesce(string_agg(row_hash,'' ORDER BY row_hash),'')) FROM (SELECT md5(row_to_json(x)::text) row_hash FROM public.\"{t}\" x) s;" for t in tables)+'\nCOMMIT;'
 return sql(q,db)
before=fingerprint();dump=run(['docker','exec','stockflow-db','pg_dump','-U','stockflow','-d','stockflow','-Fc','--no-password']);archive=storage/'rec3-development.dump';archive.write_bytes(dump);listing=run(['docker','exec','-i','stockflow-db','pg_restore','--list'],dump);assert b'flyway_schema_history' in listing
assert fingerprint()==before,'Source changed during dump; do not certify snapshot comparison'
target='rec3_backup_verify_'+secrets.token_hex(8);created=False;restored=False;dropped=False
try:
 run(['docker','exec','stockflow-db','createdb','-U','stockflow',target]);created=True
 run(['docker','exec','-i','stockflow-db','pg_restore','--exit-on-error','--single-transaction','--no-owner','-U','stockflow','-d',target],dump)
 restored=fingerprint(target)==before;assert restored
 assert sql('SELECT count(*) FROM flyway_schema_history WHERE success',target)=='42'
finally:
 if created:
  assert target.startswith('rec3_backup_verify_') and target not in ['stockflow','postgres','template0','template1']
  run(['docker','exec','stockflow-db','dropdb','-U','stockflow',target]);dropped=True
migrations=json.loads(sql("SELECT json_agg(x ORDER BY installed_rank) FROM (SELECT installed_rank,version,script,checksum,success FROM flyway_schema_history) x;"))
for row in migrations:
 p=r/'backend/src/main/resources/db/migration'/row['script'];crc=0
 for line in p.read_text(encoding='utf-8-sig').splitlines():crc=zlib.crc32(line.encode('utf8'),crc)
 signed=crc if crc<2**31 else crc-2**32;assert row['success'] and row['checksum']==signed
manifest={'generation':'REC.3 clean development plus explicitly synthetic verification records; not historical owner recovery','created_utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'archive':str(archive),'bytes':len(dump),'sha256':hashlib.sha256(dump).hexdigest(),'postgres_major':16,'tables':49,'successful_migrations':42,'roles':6,'permissions':76,'list_verified':True,'actual_restore_verified_49_table_fingerprints':restored,'temporary_verification_database':target,'temporary_database_dropped':dropped,'encrypted':False,'protected_host_acl':True,'development_database_overwritten':False}
(storage/'manifest.json').write_text(json.dumps(manifest,indent=2));(storage/'source-fingerprints.txt').write_text(before);(o/'development-backup.json').write_text(json.dumps(manifest,indent=2));(o/'new-development-baseline.json').write_text(json.dumps({'generation':manifest['generation'],'fingerprints':before.splitlines(),'migrations':migrations,'historical_owner_fingerprint_pass_claimed':False},indent=2));print(json.dumps({k:v for k,v in manifest.items() if k not in ['archive','temporary_verification_database']},indent=2))
