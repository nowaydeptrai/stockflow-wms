"""Targeted then full affected regression in an ignored source copy, exact new PG."""
import argparse
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import time
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parent.parent;OUT=ROOT/'backend/logs/phase139'
p=argparse.ArgumentParser();p.add_argument('scope',choices=['targeted','full']);a=p.parse_args()
state=OUT/'regression-state.json'
if a.scope=='targeted':
    work=ROOT/'.temp'/('phase139-regression-'+secrets.token_hex(6));backend=work/'backend';backend.mkdir(parents=True)
    for name in ('src','.mvn','docker','docs'):shutil.copytree(ROOT/'backend'/name,backend/name)
    for name in ('pom.xml','mvnw','mvnw.cmd'):shutil.copy2(ROOT/'backend'/name,backend/name)
    state.write_text(json.dumps({'workspace':str(work.relative_to(ROOT))}))
else:
    work=ROOT/json.loads(state.read_text())['workspace'];backend=work/'backend'
    if json.loads((OUT/'targeted-regression.json').read_text())['exit_code']!=0:raise SystemExit('Targeted gate must pass first')
    # Reports only belong to this exact disposable copy; avoid counting stale XML.
    reports=backend/'target/surefire-reports'
    if reports.is_dir():
        for path in reports.glob('TEST-*.xml'):path.unlink()
images=json.loads((OUT/'candidate-images.json').read_text())
args=[str(backend/'mvnw.cmd') if os.name=='nt' else str(backend/'mvnw'),'-B','-ntp','verify',
      '-Dstockflow.test.postgres-image='+images['postgres'],'-DargLine=-Duser.timezone=UTC -Xmx1024m']
if a.scope=='targeted':args.append('-Dtest=OperationsTests,AuthenticationIntegrationTests,SecurityIntegrationTests,AdministrationIntegrationTests')
started=time.monotonic();result=subprocess.run(args,cwd=backend,capture_output=True,timeout=1800)
(OUT/(a.scope+'-regression.log')).write_bytes(result.stdout+result.stderr)
counts={k:0 for k in ('tests','failures','errors','skipped')}
for path in (backend/'target/surefire-reports').glob('TEST-*.xml'):
    suite=ET.parse(path).getroot()
    for k in counts:counts[k]+=int(suite.get(k,'0'))
data={'scope':a.scope,'exit_code':result.returncode,'seconds':round(time.monotonic()-started,3),'postgres_image':images['postgres'],**counts}
(OUT/(a.scope+'-regression.json')).write_text(json.dumps(data,indent=2));print(json.dumps(data,indent=2))
if result.returncode or not counts['tests'] or any(counts[k] for k in ('failures','errors','skipped')):raise SystemExit(1)
