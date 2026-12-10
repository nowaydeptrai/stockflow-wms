"""Targeted logging check on an already-running disposable security drill only."""
import importlib.util
import http.client
import json
from pathlib import Path
import secrets
import subprocess
import tempfile
import time
from preflight import load_configuration,ROOT

configs=list(Path(tempfile.gettempdir()).glob('stockflow-security-fixture-*/.env.verification'))
if len(configs)!=1:raise RuntimeError('Exactly one disposable security drill required')
values=load_configuration(configs[0]);project=values['PROD_PROJECT_NAME']
if not project.startswith('stockflow-prodsecurity-'):raise ValueError('Disposable project guard')
spec=importlib.util.spec_from_file_location('client',ROOT/'deployment/verify-secrets.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
c=m.Client(values);marker='PRIVATE_'+secrets.token_urlsafe(32);personal='person-'+secrets.token_hex(8)+'@example.invalid'
c.request('GET','/api/v1/products?password='+marker)
connection=http.client.HTTPSConnection('localhost',int(values['PROD_HTTPS_PORT']),context=c.context,timeout=20)
connection.request('GET','/api/v1/products/'+personal,headers={'Authorization':'Bearer '+marker,'Cookie':'private='+marker})
connection.getresponse().read();connection.close()
time.sleep(1)
ids=subprocess.check_output(['docker','ps','-aq','--filter','label=com.docker.compose.project='+project]).decode().split()
known=[marker.encode(),personal.encode()]
for name,path in values.items():
    if name.endswith('_FILE') and Path(path).is_file() and Path(path).resolve().is_relative_to(configs[0].parent.resolve()):known.append(Path(path).read_bytes().strip())
checks={};sizes={}
for cid in ids:
    info=json.loads(subprocess.check_output(['docker','inspect',cid]))[0];service=info['Config']['Labels']['com.docker.compose.service']
    p=subprocess.run(['docker','logs',cid],capture_output=True);logs=p.stdout+p.stderr;sizes[service]=len(logs)
    checks[service+'_sanitized']=all(value not in logs for value in known if value)
    if service in ('backend','proxy','frontend'):
        checks[service+'_json']=all(isinstance(json.loads(line),dict) for line in logs.splitlines() if line.strip())
out=ROOT/'backend/logs/phase139/security-logs.json';out.write_text(json.dumps({'checks':checks,'log_bytes':sizes,'trusted_https':True,'owner_secrets_read':False},indent=2));print(json.dumps(checks));assert all(checks.values())
