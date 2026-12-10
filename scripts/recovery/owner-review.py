import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
import sys,json,os,subprocess,signal
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/ui5r';sys.path.insert(0,str(r/'deployment'));from preflight import validate
s=json.loads((o/'instance.json').read_text());assert __import__('re').fullmatch(r'stockflow-prod-ui5r-[a-f0-9]{10}',s['project']);cmd,env=validate(Path(s['config']));args=cmd+['-f',s['overlay']]
def run(parts, *, child_env=env, stage='compose'):
 p=subprocess.run(parts,env=child_env,cwd=r,capture_output=True)
 if p.returncode:
  # Never print raw subprocess output: it may contain SQL values or credentials.
  reason='subprocess failed; raw output withheld'
  if b'Undeclared production environment override rejected' in p.stderr:
   reason='preflight rejected undeclared production environment overrides'
  print(json.dumps({'stage':stage,'exit_code':p.returncode,'reason':reason}),file=sys.stderr,flush=True)
  raise RuntimeError('Isolated review '+stage+' failed; no production operation attempted')
 return p.stdout
child=None
def interrupt_review(*_):
 raise KeyboardInterrupt
if hasattr(signal,'SIGBREAK'):
 signal.signal(signal.SIGBREAK,interrupt_review)
try:
 run(args+['up','-d','--no-build','--wait','--wait-timeout','180','backend']);pg=run(cmd+['ps','-q','postgres']).decode().strip();s['pg']=pg;(o/'instance.json').write_text(json.dumps(s,indent=2))
 # Compose adds derived PROD_* keys. A nested preflight must receive the
 # original environment so it can enforce its unchanged declaration guard.
 run([sys.executable,str(Path(__file__).with_name('review-reset.py')),'owner-review'],child_env=dict(os.environ,STOCKFLOW_SYNTHETIC_REVIEW_RESET='1'),stage='fixture reset')
 ui_env=dict(os.environ)
 ui_env['STOCKFLOW_DEV_API_PORT']='18083'
 ui_env['PATH']=str(Path.home()/'.cache/codex-runtimes/codex-primary-runtime/dependencies/node/bin')+os.pathsep+ui_env['PATH']
 print('ISOLATED REVIEW ONLY: https://localhost:5175/login',flush=True);print('Username: ui5r.admin. Read the test password privately from '+s['admin_password_file'],flush=True);print('See OWNER_VERIFICATION.md. Ctrl+C stops this review stack only.',flush=True)
 child=subprocess.Popen(['node', 'node_modules/vite/bin/vite.js','preview','--host','localhost','--port','5175','--strictPort'],cwd=r/'.temp/ui5r-work/frontend',env=ui_env);child.wait()
except KeyboardInterrupt:pass
finally:
 if child and child.poll() is None:child.terminate();child.wait(timeout=15)
 run(args+['stop'],stage='shutdown')
 print('Isolated review stopped.',flush=True)
