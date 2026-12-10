"""Read-only Phase13.9 preservation of owner data, secrets and accepted evidence."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'backend/logs/phase139'
spec=importlib.util.spec_from_file_location('owner_preservation',ROOT/'deployment/verify-ci-preservation.py')
base=importlib.util.module_from_spec(spec);spec.loader.exec_module(base)


def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    p=argparse.ArgumentParser();p.add_argument('action',choices=['before','after']);a=p.parse_args();OUT.mkdir(parents=True,exist_ok=True)
    rows=base.owner();assert len(rows.splitlines())==47 and rows==(ROOT/'backend/logs/phase138/owner-after.txt').read_text()
    (OUT/('owner-'+a.action+'.txt')).write_text(rows)
    if a.action=='before':
        old=json.loads((ROOT/'backend/logs/phase138/preserved-before.json').read_text())
        authorized={'backend/Dockerfile','frontend/Dockerfile.production'}
        files={n:sha(ROOT/n) for n in old['files'] if n not in authorized}
        evidence={str(p.relative_to(ROOT)):sha(p) for phase in ('phase136','phase137','phase138') for p in (ROOT/'backend/logs'/phase).rglob('*') if p.is_file()}
        workspace=ROOT/json.loads((ROOT/'backend/logs/phase137/local-workspace.json').read_text())['workspace']
        for p in (workspace/'backend/logs/phase137/pipeline').glob('trivy-*.json'):evidence[str(p.relative_to(ROOT))]=sha(p)
        tags=base.run(['docker','image','ls','--format','{{.Repository}}:{{.Tag}}']).decode().splitlines()
        images={t:json.loads(base.run(['docker','image','inspect',t]))[0]['Id'] for t in tags if '<none>' not in t}
        (OUT/'preserved-before.json').write_text(json.dumps({'files':files,'images':images,'evidence':evidence},indent=2));print('47 owner fingerprints, original image tags, secrets/artifacts and detailed evidence anchored');return
    d=json.loads((OUT/'preserved-before.json').read_text());release=json.loads((ROOT/'backend/logs/phase1212/release/checksums.json').read_text());entries=[e for v in release.values() if isinstance(v,list) for e in v if isinstance(e,dict) and 'path' in e and 'sha256' in e]
    # Exact authorized build-context expansion for the pinned npm patch inputs.
    context='frontend/.dockerignore';lines=(ROOT/context).read_text().splitlines(keepends=False)
    original=[line for line in lines if line not in ('!docker/patch-npm.cjs','!docker/npm-build-patches.json')]
    context_ok=all(lines.count(line)==1 for line in ('!docker/patch-npm.cjs','!docker/npm-build-patches.json')) and any(hashlib.sha256((newline.join(original)+newline).encode()).hexdigest()==d['files'][context] for newline in ('\n','\r\n'))
    result={'owner_47_unchanged':rows==(OUT/'owner-before.txt').read_text(),
        'development_files_and_secrets_unchanged':all(sha(ROOT/n)==h for n,h in d['files'].items() if n!=context),
        'authorized_frontend_context_only_adds_two_patch_inputs':context_ok,
        'all_original_image_tags_unchanged':all(json.loads(base.run(['docker','image','inspect',n]))[0]['Id']==h for n,h in d['images'].items()),
        'all_111_release_artifacts_unchanged':len(entries)==111 and all(sha(ROOT/e['path'])==e['sha256'] for e in entries),
        'all_prior_recovery_scan_and_observability_evidence_unchanged':all(sha(ROOT/n)==h for n,h in d['evidence'].items())}
    (OUT/'preservation-result.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2));assert all(result.values())


if __name__=='__main__':main()
