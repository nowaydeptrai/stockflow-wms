import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
"""REC.2: immutable-source copy investigation; PostgreSQL runs on new copies only."""
import json,subprocess,sys,time,re,secrets,hashlib,zlib
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/rec2';o.mkdir(exist_ok=True)
if not (o/'DEVELOPMENT_RECOVERY_REPORT.rec1.md').exists():(o/'DEVELOPMENT_RECOVERY_REPORT.rec1.md').write_bytes((r/'docs/reports/DEVELOPMENT_RECOVERY_REPORT.md').read_bytes())
saved=json.loads((o/'resources.json').read_text()) if (o/'resources.json').exists() else None
runid=saved['runid'] if saved else secrets.token_hex(5);label='stockflow.rec2='+runid
def run(args,data=None,check=True,timeout=120):
 p=subprocess.run(args,input=data,capture_output=True,timeout=timeout)
 if check and p.returncode:
  print(json.dumps({'operation':args[1:3],'exit_code':p.returncode,'permission_error':b'Operation not permitted' in p.stderr,'raw_output':'withheld'}),flush=True)
  raise RuntimeError('Bounded REC.2 operation failed; raw output withheld')
 return p
def output(args):return run(args).stdout.decode().strip()
inv=json.loads((r/'backend/logs/rec1/docker-inventory.json').read_text());meta=json.loads((r/'backend/logs/rec1/volume-content-metadata.json').read_text())
candidates=[x for x in meta if re.fullmatch('[a-f0-9]{64}',x['volume']) and len(x.get('clusters',[]))==1 and x['clusters'][0]['postgres_major']=='16'];assert len(candidates)==22
image='postgres:16';expected=next(x['id'] for x in inv['images'] if x['reference']==image);assert json.loads(output(['docker','image','inspect',image]))[0]['Id']==expected
immutable=output(['docker','image','inspect',image,'--format','{{index .RepoDigests 0}}']);assert '@sha256:' in immutable
baseline=json.loads((r/'backend/logs/ui5r/preserved-before.json').read_text());owner={line.split('|')[0]:line.split('|')[1:] for line in baseline['owner'].splitlines()};assert len(owner)==47
if not (o/'protected-containers-before.json').exists():(o/'protected-containers-before.json').write_text(json.dumps(json.loads(output(['docker','inspect',*[x['id'] for x in inv['containers']]])),indent=2))
# Current working-tree fingerprints, including existing untracked source/evidence.
protected={}
for root in [r/'backend/src',r/'frontend/src',r/'frontend/e2e',r/'backend/logs',r/'deployment',r/'ci']:
 for p in root.rglob('*'):
  if p.is_file() and not p.is_relative_to(o):protected[str(p.relative_to(r))]=hashlib.sha256(p.read_bytes()).hexdigest()
for p in [r/'.env',r/'backend/.env',r/'frontend/.env']:
 if p.is_file():protected[str(p.relative_to(r))]=hashlib.sha256(p.read_bytes()).hexdigest()
if not (o/'protected-file-hashes-before.json').exists():(o/'protected-file-hashes-before.json').write_text(json.dumps(protected,indent=2))
checksum={}
for p in (r/'backend/src/main/resources/db/migration').glob('V*__*.sql'):
 crc=0
 for line in p.read_text(encoding='utf-8-sig').splitlines():crc=zlib.crc32(line.encode('utf8'),crc)
 checksum[p.name]=crc if crc<2**31 else crc-2**32
hashcmd="find . -type f -exec sha256sum {} + | LC_ALL=C sort | sha256sum; find . -type l -printf '%p %l\\n' | LC_ALL=C sort | sha256sum"
results=json.loads((o/'results.json').read_text()) if (o/'results.json').exists() else [];manifest=saved or {'runid':runid,'image_reference':immutable,'image_expected_id':expected,'candidates':[]};(o/'resources.json').write_text(json.dumps(manifest,indent=2))
def query(name,user,db,q,check=True):
 return run(['docker','exec','-i',name,'psql','-h','/tmp','-X','-qAt','-v','ON_ERROR_STOP=1','-U',user,'-d',db],q.encode(),check=check)
for i,source in enumerate(candidates,1):
 if any(x['rank_input_index']==i for x in results):continue
 vol=source['volume'];clone='stockflow-rec2-'+runid+'-'+str(i);name=clone+'-pg';res={'rank_input_index':i,'source_volume':vol,'clone_volume':clone,'container':name,'source_metadata':source,'databases':[]}
 inspect=json.loads(output(['docker','volume','inspect',vol]))[0];assert 'com.docker.volume.anonymous' in (inspect.get('Labels')or{})
 assert not output(['docker','ps','-aq','--filter','volume='+vol]),'Source attached; refuse copying active candidate'
 exists=run(['docker','volume','inspect',clone],check=False)
 if exists.returncode:
  run(['docker','volume','create','--label',label,'--label','stockflow.rec2.source='+vol,clone])
 else:
  assert json.loads(exists.stdout)[0]['Labels'].get('stockflow.rec2')==runid
 if not any(x['clone']==clone for x in manifest['candidates']):manifest['candidates'].append({'source':vol,'clone':clone,'container':name})
 (o/'resources.json').write_text(json.dumps(manifest,indent=2))
 # Only this helper ever sees an original. Its source mount is read-only.
 script='set -eu; cd /source; '+hashcmd+'; cp -a /source/. /copy/; cd /copy; '+hashcmd
 copied=output(['docker','run','--rm','--network','none','--read-only','--user','0:0','--cap-drop','ALL','--cap-add','CHOWN','--cap-add','DAC_OVERRIDE','--cap-add','FOWNER','--label',label,'--mount','type=volume,src='+vol+',dst=/source,readonly','--mount','type=volume,src='+clone+',dst=/copy','--entrypoint','sh',immutable,'-c',script]).splitlines()
 assert len(copied)==4 and copied[:2]==copied[2:];res['source_hashes_before']=copied[:2];res['initial_clone_hashes_match']=True
 # A separate clone-only helper removes stale process/recovery configuration.
 sanitize="set -eu; rm -f /copy/postmaster.pid /copy/postmaster.opts /copy/standby.signal /copy/recovery.signal; : > /copy/postgresql.auto.conf; chown postgres:postgres /copy/postgresql.auto.conf"
 run(['docker','run','--rm','--network','none','--read-only','--user','0:0','--label',label,'--mount','type=volume,src='+clone+',dst=/copy','--entrypoint','sh',immutable,'-c',sanitize])
 startup="printf 'local all all trust\\n' > /tmp/rec2.hba; : > /tmp/rec2.ident; printf \"listen_addresses=''\\nunix_socket_directories='/tmp'\\nhba_file='/tmp/rec2.hba'\\nident_file='/tmp/rec2.ident'\\nshared_buffers='32MB'\\nmax_connections=10\\ndefault_transaction_read_only=on\\nlogging_collector=off\\nlog_statement='none'\\nlog_min_error_statement='panic'\\n\" > /tmp/rec2.conf; exec postgres -D /var/lib/postgresql/data -c config_file=/tmp/rec2.conf"
 try:
  run(['docker','run','-d','--name',name,'--label',label,'--network','none','--read-only','--user','postgres','--cap-drop','ALL','--security-opt','no-new-privileges:true','--memory','256m','--cpus','0.5','--tmpfs','/tmp:rw,noexec,nosuid,size=32m,mode=1777','--mount','type=volume,src='+clone+',dst=/var/lib/postgresql/data','--entrypoint','sh',immutable,'-c',startup])
  user=None
  for attempt in range(60):
   for u in ['postgres','test','stockflow']:
    p=query(name,u,'postgres','SELECT 1;',False)
    if p.returncode==0:user=u;break
   if user:break
   state=json.loads(output(['docker','inspect',name]))[0]['State']
   if not state['Running']:break
   time.sleep(.5)
  if user is None:
   res['startup']='failed; raw output withheld'
  else:
   res['startup']='success';res['connection_role']=user;res['server_version']=query(name,user,'postgres','SHOW server_version;').stdout.decode().strip()
   dbs=json.loads(query(name,user,'postgres',"SELECT coalesce(json_agg(datname ORDER BY datname),'[]') FROM pg_database WHERE datallowconn AND NOT datistemplate;").stdout)
   for db in dbs:
    info={'database':db}
    tq="SELECT coalesce(json_agg(tablename ORDER BY tablename),'[]') FROM pg_tables WHERE schemaname='public';"
    tables=json.loads(query(name,user,db,tq).stdout);info['public_tables']=tables
    counts={};fingerprints={}
    for t in tables:
     if not re.fullmatch('[a-zA-Z0-9_]+',t):continue
     where=" WHERE action NOT LIKE 'AUTH_%'" if t=='audit_logs' else ''
     q=f'SELECT count(*),md5(coalesce(string_agg(row_hash,\'\' ORDER BY row_hash),\'\')) FROM (SELECT md5(row_to_json(t)::text) AS row_hash FROM "{t}" t{where}) s;'
     p=query(name,user,db,q,False)
     if p.returncode:info.setdefault('query_errors',[]).append({'table':t,'type':'fingerprint query rejected; raw output withheld'});continue
     count,digest=p.stdout.decode().strip().split('|');counts[t]=int(count);fingerprints[t]=[count,digest]
    info['counts']=counts;info['fingerprints']=fingerprints
    info['owner_fingerprint_matches']=[t for t,v in owner.items() if fingerprints.get(t)==v]
    info['owner_missing_tables']=[t for t in owner if t not in tables]
    info['owner_mismatches']=[t for t in owner if t in fingerprints and fingerprints[t]!=owner[t]]
    info['nonempty_owner_table_matches']=[t for t in info['owner_fingerprint_matches'] if int(owner[t][0])>0]
    if 'flyway_schema_history' in tables:
     fq="SELECT coalesce(json_agg(x ORDER BY installed_rank),'[]') FROM (SELECT installed_rank,version,type,script,checksum,success FROM flyway_schema_history) x;"
     info['flyway']=json.loads(query(name,user,db,fq).stdout)
     info['migration_checksums_match_source']=all(x['script'] in checksum and x['checksum']==checksum[x['script']] and x['success'] for x in info['flyway'] if x['type']=='SQL')
    info['schema_signature']=query(name,user,db,"SELECT md5(coalesce(string_agg(table_name||'|'||column_name||'|'||data_type||'|'||is_nullable||'|'||coalesce(column_default,''),E'\\n' ORDER BY table_name,ordinal_position),'')) FROM information_schema.columns WHERE table_schema='public';").stdout.decode().strip()
    res['databases'].append(info)
 finally:
  if run(['docker','inspect',name],check=False).returncode==0:run(['docker','stop','--time','15',name])
  after=output(['docker','run','--rm','--network','none','--read-only','--user','0:0','--label',label,'--mount','type=volume,src='+vol+',dst=/source,readonly','--entrypoint','sh',immutable,'-c','cd /source; '+hashcmd]).splitlines()
  res['source_hashes_after']=after;res['original_unchanged']=after==res['source_hashes_before'];assert res['original_unchanged']
  results.append(res);(o/('candidate-'+str(i).zfill(2)+'.json')).write_text(json.dumps(res,indent=2));(o/'results.json').write_text(json.dumps(results,indent=2))
 print(json.dumps({'candidate':i,'startup':res.get('startup'),'databases':[{'name':d['database'],'tables':len(d['public_tables']),'owner_matches':len(d['owner_fingerprint_matches']),'nonempty_matches':len(d['nonempty_owner_table_matches'])} for d in res['databases']],'original_unchanged':res['original_unchanged']}),flush=True)
print('All 22 clone investigations finished; originals unchanged; copies retained stopped.',flush=True)
