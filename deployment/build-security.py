"""Build only affected production images with unique tags; accepted images untouched."""
import json
import argparse
from pathlib import Path
import secrets
import subprocess
import time

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'backend/logs/phase139';OUT.mkdir(parents=True,exist_ok=True)
p=argparse.ArgumentParser();p.add_argument('--only',nargs='+',choices=['backend','frontend','migrator','postgres']);args=p.parse_args()
suffix=secrets.token_hex(6)
images=json.loads((OUT/'candidate-images.json').read_text()) if args.only else {n:'stockflow-security-'+suffix+':'+n for n in ('backend','frontend','migrator','postgres')}
metrics=json.loads((OUT/'build-result.json').read_text()) if args.only else {}
for name,context,file,extra in [('backend','backend','backend/Dockerfile',[]),('frontend','frontend','frontend/Dockerfile.production',[]),
    ('migrator','deployment/migration','deployment/migration/Dockerfile',['--build-arg','BACKEND_IMAGE='+images['backend']]),
    ('postgres','deployment/postgres','deployment/postgres/Dockerfile',[])]:
    if args.only and name not in args.only:continue
    started=time.monotonic();p=subprocess.run(['docker','build','-f',file,'-t',images[name],*extra,context],cwd=ROOT,capture_output=True,timeout=1200)
    (OUT/('build-'+name+'.log')).write_bytes(p.stdout+p.stderr)
    metrics[name]={'seconds':round(time.monotonic()-started,3),'exit_code':p.returncode}
    (OUT/'build-result.json').write_text(json.dumps(metrics,indent=2))
    if p.returncode:raise SystemExit('Affected image build failed: '+name+'; private log retained')
(OUT/'candidate-images.json').write_text(json.dumps(images,indent=2));print(json.dumps(metrics,indent=2))
