"""Phase13.8 read-only owner/evidence preservation; no owner writes or lifecycle."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'backend/logs/phase138'
spec=importlib.util.spec_from_file_location('preserve',ROOT/'deployment/verify-ci-preservation.py')
base=importlib.util.module_from_spec(spec);spec.loader.exec_module(base)


def digest(path):return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    p=argparse.ArgumentParser();p.add_argument('action',choices=['before','after']);a=p.parse_args()
    OUT.mkdir(parents=True,exist_ok=True)
    rows=base.owner();assert len(rows.splitlines())==47 and rows==(ROOT/'backend/logs/phase137/owner-after.txt').read_text().strip()
    (OUT/('owner-'+a.action+'.txt')).write_text(rows)
    if a.action=='before':
        old=json.loads((ROOT/'backend/logs/phase135/preserved-before.json').read_text())
        files={n:digest(ROOT/n) for n in old if n!='_images'}
        evidence={str(path.relative_to(ROOT)):digest(path) for phase in ('phase136','phase137') for path in (ROOT/'backend/logs'/phase).rglob('*') if path.is_file()}
        workspace=ROOT/json.loads((ROOT/'backend/logs/phase137/local-workspace.json').read_text())['workspace']
        for path in (workspace/'backend/logs/phase137/pipeline').glob('trivy-*.json'):evidence[str(path.relative_to(ROOT))]=digest(path)
        (OUT/'preserved-before.json').write_text(json.dumps({'files':files,'images':old['_images'],'evidence':evidence},indent=2));print('Owner47 and accepted files/images/recovery/security evidence anchored');return
    data=json.loads((OUT/'preserved-before.json').read_text())
    inventory=json.loads((ROOT/'backend/logs/phase1212/backend-source-after.json').read_text())
    differences=[e['path'] for e in inventory if digest(ROOT/e['path'])!=e['sha256']]
    release=json.loads((ROOT/'backend/logs/phase1212/release/checksums.json').read_text())
    entries=[e for v in release.values() if isinstance(v,list) for e in v if isinstance(e,dict) and 'path' in e and 'sha256' in e]
    result={'owner_47_unchanged':rows==(OUT/'owner-before.txt').read_text(),
        'protected_development_files_and_secrets_unchanged':all(digest(ROOT/n)==h for n,h in data['files'].items()),
        'four_accepted_images_unchanged':all(json.loads(base.run(['docker','image','inspect',n]))[0]['Id']==h for n,h in data['images'].items()),
        'accepted_111_release_artifacts_unchanged':len(entries)==111 and all(digest(ROOT/e['path'])==e['sha256'] for e in entries),
        'recovery_and_detailed_security_evidence_unchanged':all(digest(ROOT/n)==h for n,h in data['evidence'].items()),
        'existing_source_changes_only_authorized_production_config':differences==['backend/src/main/resources/application-prod.yml'],
        'intentional_existing_source_changes':differences,'new_operations_classes_and_tests':'additions; existing business/security/test sources unchanged'}
    (OUT/'preservation-result.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2));assert all(v for v in result.values() if isinstance(v,bool))


if __name__=='__main__':main()
