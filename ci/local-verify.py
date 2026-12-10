"""Representative stages in a new ignored workspace; accepted targets stay intact."""
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import time

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'backend/logs/phase137'


def main():
    folder=ROOT/'.temp'/('phase137-work-'+secrets.token_hex(5));folder.mkdir(parents=True)
    for name in ('ci','deployment','.github','backend/src','backend/.mvn','backend/docker','frontend/src','frontend/public','frontend/e2e','frontend/docker'):
        source=ROOT/name
        shutil.copytree(source,folder/name,ignore=shutil.ignore_patterns('__pycache__','*.pyc','.env.*','*.pem','*.key'))
    # Public configuration examples are explicit inputs, never owner .env files.
    shutil.copy2(ROOT/'deployment/.env.example',folder/'deployment/.env.example')
    (folder/'backend/docs').mkdir(exist_ok=True)
    shutil.copy2(ROOT/'backend/docs/AUTHORIZATION_MATRIX.md',folder/'backend/docs/AUTHORIZATION_MATRIX.md')
    for name in ('backend','frontend'):
        for source in (ROOT/name).iterdir():
            if source.is_file() and (source.name in ('pom.xml','mvnw','mvnw.cmd','Dockerfile','Dockerfile.production','.dockerignore','pnpm-lock.yaml','pnpm-workspace.yaml') or source.suffix in ('.json','.ts','.js','.html')):
                shutil.copy2(source,folder/name/source.name)
    shutil.copy2(ROOT/'docker-compose.production.yml',folder/'docker-compose.production.yml')
    env=dict(os.environ)
    node=Path(os.environ.get('CI_NODE_BIN',str(Path.home()/'.cache/codex-runtimes/codex-primary-runtime/dependencies/node/bin')))
    if os.name=='nt' and node.exists():env['PATH']=str(node)+os.pathsep+env['PATH']
    # Scanner binaries are copied read-only; bootstrap only into this new workspace.
    tools=folder/'.temp/ci-tools';tools.mkdir(parents=True)
    for name in ('actionlint','gitleaks','trivy'):
        binary=name+('.exe' if os.name=='nt' else '')
        shutil.copy2(ROOT/'.temp/ci-tools'/binary,tools/binary)
    env['CI_TOOLS_DIR']=str(tools)
    env['CI']='true'
    stages=[('frontend-toolchain',['node','frontend/docker/install-pnpm.cjs',str(tools/'pnpm')]),
            ('backend',[sys.executable,'ci/pipeline.py','backend','--tests=PersistenceIntegrationTests,AuthenticationIntegrationTests']),
            ('frontend',[sys.executable,'ci/pipeline.py','frontend']),
            ('secrets',[sys.executable,'ci/pipeline.py','secrets','--history-repo',str(ROOT)]),
            ('images',[sys.executable,'ci/pipeline.py','images']),
            ('smoke',[sys.executable,'ci/smoke.py']),
            ('audit',[sys.executable,'ci/pipeline.py','audit'])]
    result={'workspace':str(folder.relative_to(ROOT)),'stages':{},'remote_actions_run':False}
    (OUT/'local-workspace.json').write_text(json.dumps(result))
    for name,args in stages:
        start=time.monotonic()
        p=subprocess.run(args,cwd=folder,env=env,capture_output=True,timeout=2400)
        (OUT/(name+'.log')).write_bytes(p.stdout+p.stderr)
        result['stages'][name]={'exit_code':p.returncode,'seconds':round(time.monotonic()-start,3)}
        (OUT/'local-result.json').write_text(json.dumps(result,indent=2))
        print(name+': '+('PASS' if p.returncode==0 else 'FAIL'),flush=True)
        if name in ('images','frontend-toolchain') and p.returncode:break
    # Keep only sanitized metadata at the private phase evidence location.
    bundle=folder/'backend/logs/phase137/pipeline/bundle'
    if bundle.exists():shutil.copytree(bundle,OUT/'bundle',dirs_exist_ok=True)
    print(json.dumps(result,indent=2))


if __name__=='__main__':main()
