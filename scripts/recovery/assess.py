import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
"""REC.1 read-only inventory. Writes only new assessment evidence."""
import os,json,subprocess,hashlib,tarfile,re,time
from pathlib import Path
r=Path(__file__).resolve().parents[2];out=r/'backend/logs/rec1';out.mkdir(exist_ok=True)
def run(args):
 p=subprocess.run(args,capture_output=True,timeout=60)
 if p.returncode:raise RuntimeError('Read-only inventory failed; raw output withheld')
 return p.stdout
def sha(p):
 h=hashlib.sha256()
 with p.open('rb') as f:
  for block in iter(lambda:f.read(4*1024*1024),b''):h.update(block)
 return h.hexdigest()
ids=run(['docker','ps','-aq']).decode().split();raw=json.loads(run(['docker','inspect',*ids]))
containers=[{'name':x['Name'],'id':x['Id'],'image_config_id':x['Image'],'image_reference':x['Config']['Image'],'project':x['Config'].get('Labels',{}).get('com.docker.compose.project'),'service':x['Config'].get('Labels',{}).get('com.docker.compose.service'),'state':x['State']['Status'],'started_at':x['State']['StartedAt'],'health':x['State'].get('Health',{}).get('Status'),'mounts':[{'type':m['Type'],'name':m.get('Name'),'source':m['Source'],'destination':m['Destination']} for m in x['Mounts']]} for x in raw]
names=run(['docker','volume','ls','-q']).decode().split();volumes=json.loads(run(['docker','volume','inspect',*names]))
volumes=[{k:v.get(k) for k in ['Name','CreatedAt','Labels','Mountpoint','Driver']} for v in volumes]
refs=run(['docker','image','ls','--format','{{.Repository}}:{{.Tag}}']).decode().split()
images=[]
for ref in refs:
 x=json.loads(run(['docker','image','inspect',ref]))[0];images.append({'reference':ref,'id':x['Id'],'repo_digests':x.get('RepoDigests'),'size':x['Size']})
baseline=json.loads((r/'backend/logs/ui5r/preserved-before.json').read_text())
accepted=[]
for ref,want in baseline['images'].items():
 p=subprocess.run(['docker','image','inspect',ref],capture_output=True)
 got=json.loads(p.stdout)[0]['Id'] if not p.returncode else None
 accepted.append({'reference':ref,'expected_id':want,'current_id':got,'exact_match':want==got})
if not (out/'docker-inventory.json').exists():
 (out/'docker-inventory.json').write_text(json.dumps({'containers':containers,'images':images,'volumes':volumes,'accepted_references':accepted},indent=2))
skip={'node_modules','.git','.m2','.cache','.codex','.vscode','Windows','Program Files','Program Files (x86)','$RECYCLE.BIN','System Volume Information','venv','.venv','__pycache__'}
roots=[r,Path.home()/'Desktop',Path.home()/'Documents',Path.home()/'Downloads',Path.home()/'OneDrive',Path.home()/'WorkSpace',Path.home()/'IdeaProjects',Path.home()/'source',Path('E:/')]
local=Path(os.environ['LOCALAPPDATA']);roots += list(local.glob('StockFlow*'))
for base in [Path('C:/'),Path.home()]:
 roots += [p for p in base.iterdir() if p.is_dir() and re.search('backup|stockflow|recovery',p.name,re.I)]
seen=set();candidates=[];errors=[]
def error(e):errors.append({'path':e.filename,'type':type(e).__name__})
def safe_dir(p):
 try:return not p.is_symlink() and not (p.stat(follow_symlinks=False).st_file_attributes & 1024)
 except OSError as e:error(e);return False
for root in roots:
 if not root.exists():continue
 for folder,dirs,files in os.walk(root,onerror=error,followlinks=False):
  dirs[:]=[d for d in dirs if d not in skip and safe_dir(Path(folder,d))]
  for name in files:
   p=Path(folder,name);key=str(p).lower()
   if key in seen:continue
   seen.add(key)
   if p.suffix.lower() not in {'.sql','.dump','.backup','.bak','.tar','.gz','.zip','.7z','.cms','.vhdx'}:continue
   st=p.stat();candidates.append({'path':str(p),'bytes':st.st_size,'mtime':st.st_mtime})
(out/'backup-search.json').write_text(json.dumps({'roots':[str(p) for p in roots],'errors':errors,'candidates':candidates,'private_backup_directory_entries':len(list((local/'StockFlow-Private-Backup').iterdir()))},indent=2))
# Inspect archive manifests without extracting or loading anything.
archives=[]
for c in candidates:
 p=Path(c['path'])
 if p.suffix!='.tar' or not ('stockflow' in str(p).lower() or 'backend/logs' in p.as_posix()):continue
 item={'path':str(p),'sha256':sha(p),'bytes':p.stat().st_size}
 try:
  with tarfile.open(p,'r:*') as tf:
   entries=json.load(tf.extractfile('manifest.json'));item['images']=[]
   for e in entries:
    data=tf.extractfile(e['Config']).read();item['images'].append({'tags':e.get('RepoTags'),'config_id':'sha256:'+hashlib.sha256(data).hexdigest()})
 except (KeyError,tarfile.TarError):item['docker_manifest']='not present/unsupported archive'
 archives.append(item)
(out/'image-archives.json').write_text(json.dumps(archives,indent=2))
print(json.dumps({'containers':len(containers),'images':len(images),'volumes':len(volumes),'accepted_missing_or_mismatch':sum(not x['exact_match'] for x in accepted),'backup_candidates':len(candidates),'image_archives':len(archives),'search_errors':len(errors)}))
