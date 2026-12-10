"""LOCAL ONLY: read-only owner and accepted artifact preservation, never run in CI."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'backend/logs/phase137'


def run(args, data=None):
    p = subprocess.run(args, input=data, capture_output=True, timeout=120)
    if p.returncode: raise RuntimeError('Preservation read failed; output withheld')
    return p.stdout


def owner():
    return run(['docker','exec','-i','stockflow-db','sh','-c',
                'exec psql -X -qAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
               (ROOT/'backend/logs/phase133/fingerprint-query.sql').read_bytes()).decode().strip()


def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('action',choices=['before','after']);args=parser.parse_args()
    OUT.mkdir(parents=True,exist_ok=True)
    rows=owner(); anchor=(ROOT/'backend/logs/phase136/owner-after.txt').read_text().strip()
    assert len(rows.splitlines())==47 and rows==anchor
    (OUT/('owner-'+args.action+'.txt')).write_text(rows)
    if args.action=='before':
        old=json.loads((ROOT/'backend/logs/phase135/preserved-before.json').read_text())
        data={'files':{n:hashlib.sha256((ROOT/n).read_bytes()).hexdigest() for n in old if n!='_images'},'images':old['_images']}
        (OUT/'preserved-before.json').write_text(json.dumps(data,indent=2));print('47 owner fingerprints and protected inputs recorded')
        return
    data=json.loads((OUT/'preserved-before.json').read_text())
    sources=json.loads((ROOT/'backend/logs/phase1212/backend-source-after.json').read_text())
    release=json.loads((ROOT/'backend/logs/phase1212/release/checksums.json').read_text())
    entries=[e for v in release.values() if isinstance(v,list) for e in v if isinstance(e,dict) and 'path' in e and 'sha256' in e]
    checks={'owner_47_unchanged':rows==(OUT/'owner-before.txt').read_text().strip(),
            'protected_files_unchanged':all(hashlib.sha256((ROOT/n).read_bytes()).hexdigest()==h for n,h in data['files'].items()),
            'accepted_images_unchanged':all(json.loads(run(['docker','image','inspect',n]))[0]['Id']==h for n,h in data['images'].items()),
            'backend_309_sources_unchanged':len(sources)==309 and all(hashlib.sha256((ROOT/e['path']).read_bytes()).hexdigest()==e['sha256'] for e in sources),
            'release_111_artifacts_unchanged':len(entries)==111 and all(hashlib.sha256((ROOT/e['path']).read_bytes()).hexdigest()==e['sha256'] for e in entries)}
    (OUT/'preservation-result.json').write_text(json.dumps(checks,indent=2));print(json.dumps(checks,indent=2));assert all(checks.values())


if __name__=='__main__':main()
