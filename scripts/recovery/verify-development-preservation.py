import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
import json,hashlib,subprocess,sys,os,urllib.request
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/rec3';sys.path.insert(0,str(r/'deployment'));from backup import sql
def run(a):
 p=subprocess.run(a,capture_output=True,timeout=120)
 if p.returncode:raise RuntimeError('Preservation operation failed; raw output withheld')
 return p.stdout
before=json.loads((o/'containers-before.json').read_text());current=json.loads(run(['docker','inspect',*[x['id'] for x in before]]));same=all(x['State']['StartedAt']==y['started'] and x['State']['Status']==y['state'] and x['Image']==y['image'] for x,y in zip(current,before))
protected=json.loads((o/'protected-file-hashes-before.json').read_text());changed=[n for n,h in protected.items() if not (r/n).is_file() or hashlib.sha256((r/n).read_bytes()).hexdigest()!=h]
old=json.loads((r/'backend/logs/ui-ux-audit/preserved-before.json').read_text());q=' UNION ALL '.join(f"SELECT '{t}',count(*)::text||'|'||md5(coalesce(string_agg(row_to_json(x)::text,chr(10) ORDER BY row_to_json(x)::text),'')) FROM {t} x"+(" WHERE action NOT LIKE 'AUTH_%'" if t=='audit_logs' else '') for t in old['demo_business']);pg=next(x['Id'] for x in current if x['Name']=='/stockflow-prod-demo-cb279e7475ac-postgres-1');demo=dict(line.split('|',1) for line in sql(pg,q).splitlines())
private=[]
for item in json.loads((r/'backend/logs/rec1/integrity-and-provenance.json').read_text())['private_files']:
 folder=Path(item['directory']);files=sorted(p for p in folder.rglob('*') if p.is_file());digest=hashlib.sha256()
 for p in files:
  if p.name=='portable-images.tar':continue
  digest.update(str(p.relative_to(folder)).encode());digest.update(hashlib.sha256(p.read_bytes()).digest())
 private.append({'directory':str(folder),'unchanged':len(files)==item['files_present'] and digest.hexdigest()==item['aggregate_sha256']})
originals=[];hashcmd="find . -type f -exec sha256sum {} + | LC_ALL=C sort | sha256sum; find . -type l -printf '%p %l\\n' | LC_ALL=C sort | sha256sum"
image='postgres@sha256:07abc3f43c9395b0bdbbab36bc25ddb0e8d83cd4fcafb5fb7d6abe14ff156dd8'
for c in json.loads((r/'backend/logs/rec2/results.json').read_text()):
 got=run(['docker','run','--pull=never','--rm','--network','none','--read-only','--user','0:0','--mount','type=volume,src='+c['source_volume']+',dst=/source,readonly','--entrypoint','sh',image,'-c','cd /source; '+hashcmd]).decode().strip().splitlines()
 originals.append({'source':c['source_volume'],'hashes_match_rec2':got==c['source_hashes_before']})
(o/'original-volume-preservation.json').write_text(json.dumps(originals,indent=2))
images=[]
for a in json.loads((r/'backend/logs/rec1/docker-inventory.json').read_text())['accepted_references']:
 p=subprocess.run(['docker','image','inspect',a['reference']],capture_output=True);actual=json.loads(p.stdout)[0]['Id'] if p.returncode==0 else None;images.append({'reference':a['reference'],'expected':a['expected_id'],'actual':actual,'exact_match':actual==a['expected_id']})
(o/'image-baseline.json').write_text(json.dumps({'generation':'REC.3 observed image availability; does not replace historical provenance','accepted_exact':sum(x['exact_match'] for x in images),'historical_missing':sum(not x['exact_match'] for x in images),'images':images,'local_artifact_gaps_record':'../rec2/orphan-image-closure-check.json'},indent=2))
s=json.loads((o/'instance.json').read_text());health=json.load(urllib.request.urlopen('http://127.0.0.1:8080/actuator/health'))
res={'protected_30_containers_state_start_image_unchanged':same,'source_secrets_prior_evidence_and_retained_jar_unchanged':not changed,'changed':changed,'demo_47_business_fingerprints_match':demo==old['demo_business'],'demo_healthy':all(x['State']['Health']['Status']=='healthy' for x in current if x['Name'].startswith('/stockflow-prod-demo') and x['State']['Running']),'external_private_trees':private,'all_22_original_candidates_hash_unchanged':len(originals)==22 and all(x['hashes_match_rec2'] for x in originals),'development_health':health['status'],'bootstrap_disabled':not s['bootstrap_enabled'],'historical_image_exact_count':sum(x['exact_match'] for x in images)}
(o/'preservation.json').write_text(json.dumps(res,indent=2));print(json.dumps(res,indent=2));assert same and not changed and res['demo_47_business_fingerprints_match'] and all(x['unchanged'] for x in private) and res['all_22_original_candidates_hash_unchanged'] and health['status']=='UP' and res['bootstrap_disabled']
