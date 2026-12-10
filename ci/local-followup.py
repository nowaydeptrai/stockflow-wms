"""Resume only corrected local stages; retain the initial diagnostic evidence."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'backend/logs/phase137'
folder=(ROOT/json.loads((OUT/'local-workspace.json').read_text())['workspace']).resolve()
if not folder.is_relative_to(ROOT/'.temp') or not folder.name.startswith('phase137-work-'):raise SystemExit('Workspace guard refused')
for name in ('pipeline.py','gitleaks.toml'):
    shutil.copy2(ROOT/'ci'/name,folder/'ci'/name)
for name in ('playwright.ci.config.ts','vite.ci.config.ts'):
    shutil.copy2(ROOT/'frontend'/name,folder/'frontend'/name)
env=dict(os.environ,CI_TOOLS_DIR=str(ROOT/'.temp/ci-tools'),CI='true')
node=Path(os.environ.get('CI_NODE_BIN',str(Path.home()/'.cache/codex-runtimes/codex-primary-runtime/dependencies/node/bin')))
if os.name=='nt' and node.exists():env['PATH']=str(node)+os.pathsep+env['PATH']
results={}
steps=[('browser',['node','node_modules/@playwright/test/cli.js','test','--config=playwright.ci.config.ts','--reporter=json'],folder/'frontend'),
       ('secrets',[sys.executable,'ci/pipeline.py','secrets','--history-repo',str(ROOT)],folder)]
for name,args,cwd in steps:
    started=time.monotonic();p=subprocess.run(args,cwd=cwd,env=env,capture_output=True,timeout=600)
    (OUT/(name+'-followup.log')).write_bytes(p.stdout+p.stderr)
    results[name]={'exit_code':p.returncode,'seconds':round(time.monotonic()-started,3)}
    if name=='browser' and p.returncode==0:
        results[name]['stats']=json.loads(p.stdout)['stats']
    print(name+': '+('PASS' if p.returncode==0 else 'FAIL'),flush=True)
(OUT/'followup-result.json').write_text(json.dumps(results,indent=2))
bundle=folder/'backend/logs/phase137/pipeline/bundle'
if bundle.exists():shutil.copytree(bundle,OUT/'bundle',dirs_exist_ok=True)
