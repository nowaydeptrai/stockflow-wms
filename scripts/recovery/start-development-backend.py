import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
"""Resume newly initialized REC.3 PostgreSQL; retained binary, no rebuild."""
import os,json,subprocess,hashlib,time,urllib.request,zipfile
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/rec3';private=Path(json.loads((o/'instance.json').read_text())['private_directory']);assert private.is_dir()
pginfo=json.loads(subprocess.check_output(['docker','inspect','stockflow-db']))[0];assert pginfo['Config']['Labels']['com.docker.compose.project']=='stockflow-wms';assert next(m['Name'] for m in pginfo['Mounts'] if m['Type']=='volume')=='stockflow-wms_pgdata'
model=json.loads(subprocess.check_output(['docker','compose','-p','stockflow-wms','-f',str(r/'docker-compose.yml'),'config','--format','json'],cwd=r));pg=model['services']['postgres']
previous=json.loads((o/'instance.json').read_text()) if (o/'instance.json').exists() else {}
jar=Path(previous.get('current_jar',str(r/'backend/target/stockflow-0.0.1-SNAPSHOT.jar')));jarhash=hashlib.sha256(jar.read_bytes()).hexdigest();baseline=json.loads((r/'backend/logs/ui5r/preserved-before.json').read_text());jar_matches=baseline['files'].get('backend/target/stockflow-0.0.1-SNAPSHOT.jar')==jarhash
with zipfile.ZipFile(jar) as z:
 migrations=[n for n in z.namelist() if n.startswith('BOOT-INF/classes/db/migration/V') and n.endswith('.sql')];assert len(migrations)==42
 assert all(z.read('BOOT-INF/classes/db/migration/'+p.name).decode('utf-8-sig').splitlines()==p.read_text(encoding='utf-8-sig').splitlines() for p in (r/'backend/src/main/resources/db/migration').glob('V*__*.sql'))
admin=(private/'admin-username').read_text().strip();env=dict(os.environ);env.update({'SPRING_PROFILES_ACTIVE':'dev','DB_URL':'jdbc:postgresql://localhost:5432/stockflow','DB_USERNAME':'stockflow','DB_PASSWORD':pg['environment']['POSTGRES_PASSWORD'],'JWT_PRIVATE_KEY_PATH':str(r/'backend/secrets/jwt-private.pem'),'JWT_PUBLIC_KEY_PATH':str(r/'backend/secrets/jwt-public.pem'),'APP_ADMIN_BOOTSTRAP_ENABLED':'false' if (o/'initialization.json').exists() else 'true','APP_ADMIN_USERNAME':admin,'SPRING_CONFIG_IMPORT':'optional:configtree:'+str(private/'bootstrap').replace('\\','/')+'/'})
for k in ['APP_ADMIN_PASSWORD','DEV_AUTH_USERNAME','DEV_AUTH_PASSWORD']:env.pop(k,None)
logpath=private/('backend-steady.log' if (o/'initialization.json').exists() else 'backend-startup.log')
if logpath.exists():
 n=1
 while logpath.with_name(logpath.stem+'-attempt'+str(n)+'.log').exists():n+=1
 logpath.rename(logpath.with_name(logpath.stem+'-attempt'+str(n)+'.log'))
java=Path('C:/Program Files/Java/jdk-21/bin/java.exe');assert java.is_file()
log=logpath.open('wb');child=subprocess.Popen([str(java),'-Duser.timezone=UTC','-jar',str(jar),'--server.address=127.0.0.1','--server.port=8080'],cwd=r/'backend',env=env,stdout=log,stderr=log,creationflags=subprocess.CREATE_NO_WINDOW);log.close()
state={**previous,'project':'stockflow-wms','container':'stockflow-db','volume':'stockflow-wms_pgdata','private_directory':str(private),'admin_username':admin,'admin_password_file':str(private/'admin-password'),'backend_pid':child.pid,'backend_url':'http://127.0.0.1:8080','frontend_url':'https://localhost:5173','jar':str(jar),'jar_sha256':jarhash,'jar_matches_historical_baseline':jar_matches,'generation':'clean REC.3; original owner data not recovered','bootstrap_enabled':env['APP_ADMIN_BOOTSTRAP_ENABLED']=='true'};(o/'instance.json').write_text(json.dumps(state,indent=2))
for _ in range(120):
 if child.poll() is not None:raise RuntimeError('Development backend exited; private log retained')
 try:
  if json.load(urllib.request.urlopen('http://127.0.0.1:8080/actuator/health',timeout=2))['status']=='UP' and 'Started ' in logpath.read_text(errors='replace'):break
 except Exception:time.sleep(1)
else:raise RuntimeError('Backend readiness timeout')
q="SELECT (SELECT count(*) FROM flyway_schema_history WHERE success),(SELECT count(*) FROM pg_tables WHERE schemaname='public'),(SELECT count(*) FROM roles),(SELECT count(*) FROM permissions),(SELECT count(*) FROM users);"
p=subprocess.run(['docker','exec','stockflow-db','psql','-X','-qAt','-v','ON_ERROR_STOP=1','-U','stockflow','-d','stockflow','-c',q],capture_output=True);assert p.returncode==0;counts=p.stdout.decode().strip().split('|');assert counts[:4]==['42','49','6','76']
result={'health':'UP','migrations':42,'tables':49,'roles':6,'permissions':76,'initial_users':int(counts[4]),'bootstrap_password_in_command_or_evidence':False,'jar_normalized_migrations_match_source':True,'jar_matches_historical_baseline':jar_matches,'bootstrap_enabled':state['bootstrap_enabled']}
(o/('initialization.json' if not (o/'initialization.json').exists() else 'steady-runtime.json')).write_text(json.dumps(result,indent=2));print(json.dumps(result),flush=True)
