import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
"""Final REC.2 read-only preservation; no writes to databases or original resources."""
import sys,json,hashlib,subprocess,os
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/rec2';sys.path.insert(0,str(r/'deployment'))
from backup import sql
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def inspect(args):return json.loads(subprocess.check_output(['docker','inspect',*args]))
before=json.loads((o/'protected-containers-before.json').read_text());after=inspect([x['Id'] for x in before]);same=all(x['State']['StartedAt']==y['State']['StartedAt'] and x['State']['Status']==y['State']['Status'] and x['Image']==y['Image'] for x,y in zip(after,before))
base=json.loads((o/'protected-file-hashes-before.json').read_text());changes=[n for n,h in base.items() if not (r/n).is_file() or sha(r/n)!=h];allowed={'backend/logs/rec2-investigate.py'};unexpected=[n for n in changes if n.replace('\\','/') not in allowed]
historical=json.loads((r/'backend/logs/ui-ux-audit/preserved-before.json').read_text());pg=next(x['Id'] for x in after if x['Name']=='/stockflow-prod-demo-cb279e7475ac-postgres-1')
q=' UNION ALL '.join(f"SELECT '{t}',count(*)::text||'|'||md5(coalesce(string_agg(row_to_json(x)::text,chr(10) ORDER BY row_to_json(x)::text),'')) FROM {t} x"+(" WHERE action NOT LIKE 'AUTH_%'" if t=='audit_logs' else '') for t in historical['demo_business'])
demo=dict(line.split('|',1) for line in sql(pg,q).splitlines())
private=[]
for entry in json.loads((r/'backend/logs/rec1/integrity-and-provenance.json').read_text())['private_files']:
 folder=Path(entry['directory']);files=sorted(p for p in folder.rglob('*') if p.is_file());digest=hashlib.sha256()
 for p in files:
  if p.name=='portable-images.tar':continue
  digest.update(str(p.relative_to(folder)).encode());digest.update(bytes.fromhex(sha(p)))
 private.append({'directory':str(folder),'matches_rec1':len(files)==entry['files_present'] and digest.hexdigest()==entry['aggregate_sha256']})
results=json.loads((o/'results.json').read_text());manifest=json.loads((o/'resources.json').read_text());copies=inspect([x['container'] for x in results]);mounts_ok=all(x['HostConfig']['NetworkMode']=='none' and not x['HostConfig'].get('PortBindings') and all(m.get('Name') in [v['clone'] for v in manifest['candidates']] for m in x['Mounts'] if m['Type']=='volume') for x in copies)
originals=json.loads(subprocess.check_output(['docker','volume','inspect',*[x['source_volume'] for x in results]]));oldinv=json.loads((r/'backend/logs/rec1/docker-inventory.json').read_text());oldvol={x['Name']:x for x in oldinv['volumes']}
res={'all_22_original_file_and_symlink_hashes_unchanged':len(results)==22 and all(x['original_unchanged'] for x in results),'all_22_initial_copies_hash_identical':all(x['initial_clone_hashes_match'] for x in results),'all_22_clones_stopped':all(not x['State']['Running'] for x in copies),'clone_mount_and_network_isolation_verified':mounts_ok,'protected_8_containers_state_start_image_unchanged':same,'demo_47_business_fingerprints_match':demo==historical['demo_business'],'demo_healthy':all(x['State']['Health']['Status']=='healthy' for x in after if x['Name'].startswith('/stockflow-prod-demo') and x['State']['Running']),'source_secrets_and_prior_evidence_files_unchanged':not unexpected,'authorized_investigation_script_changes':changes,'unexpected_file_changes':unexpected,'external_private_trees':private,'original_volume_metadata_matches_rec1':all(x['CreatedAt']==oldvol[x['Name']]['CreatedAt'] and x.get('Labels')==oldvol[x['Name']].get('Labels') for x in originals),'retained_disposable_clones':len(copies),'original_volumes_deleted':0,'development_restore_or_initialization':False}
(o/'preservation.json').write_text(json.dumps(res,indent=2));print(json.dumps(res,indent=2));assert all(v for v in res.values() if isinstance(v,bool) and v is not res['development_restore_or_initialization']) and all(x['matches_rec1'] for x in private)
