"""One targeted backend build in an ignored source copy; no accepted artifact overwrite."""
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import time
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'backend/logs/phase138';OUT.mkdir(parents=True,exist_ok=True)
work=ROOT/'.temp'/('phase138-build-'+secrets.token_hex(6));backend=work/'backend';backend.mkdir(parents=True)
for name in ('src','.mvn','docker'):shutil.copytree(ROOT/'backend'/name,backend/name)
(backend/'docs').mkdir();shutil.copy2(ROOT/'backend/docs/AUTHORIZATION_MATRIX.md',backend/'docs/AUTHORIZATION_MATRIX.md')
for name in ('pom.xml','mvnw','mvnw.cmd','Dockerfile','.dockerignore'):shutil.copy2(ROOT/'backend'/name,backend/name)
image='stockflow-backend:phase138-'+secrets.token_hex(6)
result={'workspace':str(work.relative_to(ROOT)),'image':image,'measurements':{}}
(OUT/'build-state.json').write_text(json.dumps(result,indent=2))
wrapper=str(backend/'mvnw.cmd') if os.name=='nt' else str(backend/'mvnw')
started=time.monotonic()
p=subprocess.run([wrapper,'-B','-ntp','verify','-Dtest=OperationsTests,SecurityIntegrationTests,AuthenticationIntegrationTests','-DargLine=-Duser.timezone=UTC -Xmx1024m'],cwd=backend,capture_output=True,timeout=600)
(OUT/'targeted-tests.log').write_bytes(p.stdout+p.stderr)
result['measurements']['targeted_maven_seconds']=round(time.monotonic()-started,3)
counts={k:0 for k in ('tests','failures','errors','skipped')}
for path in (backend/'target/surefire-reports').glob('TEST-*.xml'):
    suite=ET.parse(path).getroot()
    for k in counts:counts[k]+=int(suite.get(k,'0'))
result['tests']=counts
if p.returncode==0:
    started=time.monotonic();p=subprocess.run(['docker','build','-t',image,str(backend)],capture_output=True,timeout=600)
    (OUT/'backend-build.log').write_bytes(p.stdout+p.stderr);result['measurements']['backend_image_build_seconds']=round(time.monotonic()-started,3)
result['exit_code']=p.returncode
(OUT/'build-result.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
if p.returncode:raise SystemExit(1)
