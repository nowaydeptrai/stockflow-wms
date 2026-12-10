import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
import json,subprocess,shutil,os,time,ssl,urllib.request
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/rec3';s=json.loads((o/'instance.json').read_text());private=Path(s['private_directory']);f=r/'.temp/rec3-work/frontend';f.mkdir(parents=True,exist_ok=False)
source=r/'.temp/ui5r-work/frontend';shutil.copytree(source/'dist',f/'dist');shutil.copy2(r/'frontend/package.json',f/'package.json')
subprocess.run(['cmd','/c','mklink','/J',str(f/'node_modules'),str(r/'frontend/node_modules')],capture_output=True,check=True)
config="""import {defineConfig} from 'vite';import basicSsl from '@vitejs/plugin-basic-ssl';export default defineConfig({plugins:[basicSsl({certDir:TLS})],server:{proxy:{'/api':{target:'http://127.0.0.1:8080',configure(proxy){proxy.on('proxyReq',(upstream,request)=>{const host=request.headers.host;if(!request.url?.startsWith('/api/v1/auth/browser/')&&request.headers.origin===`https://${host}`)upstream.removeHeader('Origin')})}}}}})""".replace('TLS',json.dumps(str(private/'vite-tls')))
(f/'vite.config.ts').write_text(config,encoding='utf8');node=Path.home()/'.cache/codex-runtimes/codex-primary-runtime/dependencies/node/bin/node.exe';log=(private/'frontend.log').open('wb');child=subprocess.Popen([str(node),'node_modules/vite/bin/vite.js','preview','--host','localhost','--port','5173','--strictPort'],cwd=f,stdout=log,stderr=log,creationflags=subprocess.CREATE_NO_WINDOW);log.close();s['frontend_pid']=child.pid;(o/'instance.json').write_text(json.dumps(s,indent=2))
for _ in range(60):
 if child.poll() is not None:raise RuntimeError('Development preview exited; private log retained')
 try:
  if urllib.request.urlopen(s['frontend_url']+'/login',context=ssl._create_unverified_context(),timeout=2).status==200:break
 except Exception:time.sleep(1)
else:raise RuntimeError('Preview readiness timeout')
print('Development frontend ready at https://localhost:5173/login; no CA trusted.')
