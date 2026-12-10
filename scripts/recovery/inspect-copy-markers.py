import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
"""Aggregate fixture markers on already-created disposable copies only."""
import json,subprocess,time
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/rec2';results=json.loads((o/'results.json').read_text());manifest=json.loads((o/'resources.json').read_text());assert len(results)==22
reports=[]
def run(a,data=None):return subprocess.run(a,input=data,capture_output=True,timeout=60)
for c in results:
 name=c['container'];item=json.loads(run(['docker','inspect',name]).stdout)[0]
 assert item['Config']['Labels']['stockflow.rec2']==manifest['runid']
 assert item['HostConfig']['NetworkMode']=='none' and not item['HostConfig'].get('PortBindings')
 assert all(m['Name']==c['clone_volume'] for m in item['Mounts'] if m['Type']=='volume')
 assert c['clone_volume']!=c['source_volume']
 run(['docker','start',name])
 try:
  user=c['connection_role']
  for _ in range(60):
   p=run(['docker','exec',name,'psql','-h','/tmp','-X','-qAt','-U',user,'-d','postgres','-c','SELECT 1'])
   if p.returncode==0:break
   time.sleep(.2)
  assert p.returncode==0
  for d in c['databases']:
   pairs=[]
   pairs.append("'non_system_schemas',(SELECT coalesce(json_agg(nspname ORDER BY nspname),'[]') FROM pg_namespace WHERE nspname NOT LIKE 'pg_%' AND nspname<>'information_schema')")
   pairs.append("'non_public_user_tables',(SELECT coalesce(json_agg(schemaname||'.'||tablename ORDER BY schemaname,tablename),'[]') FROM pg_tables WHERE schemaname NOT LIKE 'pg_%' AND schemaname NOT IN ('information_schema','public'))")
   if 'products' in d['public_tables']:
    pairs.append("'task4_benchmark_products',(SELECT count(*) FROM products WHERE sku ~ '^BENCH-[0-9]+$' AND name='Product '||substring(sku FROM 7))")
   if 'users' in d['public_tables']:
    pairs.append("'task5_benchmark_users',(SELECT count(*) FROM users WHERE username ~ '^bench[0-9]+$')")
   query='SELECT json_build_object('+','.join(pairs)+');'
   p=run(['docker','exec','-i',name,'psql','-h','/tmp','-X','-qAt','-v','ON_ERROR_STOP=1','-U',user,'-d',d['database']],query.encode());assert p.returncode==0
   reports.append({'candidate':c['rank_input_index'],'source_volume':c['source_volume'],'database':d['database'],'markers':json.loads(p.stdout)})
 finally:
  assert run(['docker','stop','--time','15',name]).returncode==0
 (o/'fixture-markers.json').write_text(json.dumps(reports,indent=2))
print(json.dumps({'copies_checked':len(results),'all_stopped':True,'marker_results':len(reports)}))
