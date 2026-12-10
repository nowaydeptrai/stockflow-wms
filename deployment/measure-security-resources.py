"""Bounded three-sample measurement of the disposable security stack only."""
import json
from pathlib import Path
import subprocess
import time
from image_policy import ROOT

rows=subprocess.check_output(['docker','ps','--format','{{.ID}} {{.Names}}']).decode().splitlines()
ids=[r.split()[0] for r in rows if 'stockflow-prodsecurity-' in r and '-dest-' not in r]
if len(ids)!=4:raise RuntimeError('Exactly four disposable security services required')
def log_sizes():
    values={}
    for cid in ids:
        p=subprocess.run(['docker','logs',cid],capture_output=True);values[cid]=len(p.stdout)+len(p.stderr)
    return values
start=time.monotonic();before=log_sizes();samples=[]
for _ in range(3):
    data=subprocess.check_output(['docker','stats','--no-stream','--format','{{json .}}',*ids]).decode()
    values=[json.loads(x) for x in data.splitlines()];samples.append(values);time.sleep(1)
after=log_sizes();seconds=time.monotonic()-start
report={'scope':'disposable production verification workload; not idle or production load','samples':samples,'seconds':round(seconds,3),'log_bytes_before':sum(before.values()),'log_bytes_after':sum(after.values()),'log_growth_bytes':sum(after.values())-sum(before.values())}
(ROOT/'backend/logs/phase139/resource-final.json').write_text(json.dumps(report,indent=2));print(json.dumps({k:v for k,v in report.items() if k!='samples'}))
