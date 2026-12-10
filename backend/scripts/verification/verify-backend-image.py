"""Synthetic context canaries and runtime-layer PEM checks; run from repo root.
Uses only Python stdlib and Docker. Reports contain paths/counts, never keys.
"""
import json,pathlib,subprocess,tarfile,tempfile,secrets,re,hashlib,base64

def cmd(*args):
 r=subprocess.run(['docker',*args],stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=300)
 if r.returncode: raise RuntimeError('Docker verification operation failed; output withheld')
 return r.stdout

# Public GnuTLS known-answer fixtures, verified against pinned upstream source:
# https://raw.githubusercontent.com/gnutls/gnutls/99189278b2938188607e7d0d20bc80cc29b16a9d/lib/crypto-selftests-pk.c
# Only this exact library hash and the complete reviewed fixture set are accepted.
known_fixture_hashes={'2859ff03b44c8f0e4f96604b8cced325ef4d01ca935422b2041d88d8809f8fa1', '458022ddcb5598b39253bc027eb02c4f3dba00e2bdbaef239a35bc91c9bd4f3a', 'd245e52c341a76645e1b0e56c58dc964cd4f3ecaea64a9c6d6db9897d4948a8a', '87e288dc7dbc29a24241b596ec8c84f949d9f09f34fc0cf69242481fb2274770', '0294b4406902e33bb02f89eaf4c691328790d7a9cd01b873d68edac994f310a1', '323a1e2a6917c0615aa5e0144ba9ea0b18553c671284f2b75ca5dde1308c477b', '803fc9d7eb40ea13dc82723b2d99780ac1e0335ba0b65d660e66994c613ed422'}
known_library_sha256='4dcb228b35420782a16bc520e9f006436d370dabf7578506973b5a6823a6c6db'
report={'image_id':json.loads(cmd('image','inspect','stockflow-backend:phase131'))[0]['Id']}
with tempfile.TemporaryDirectory(prefix='stockflow-phase131-context-') as tmp:
 root=pathlib.Path(tmp)
 (root/'.dockerignore').write_bytes(pathlib.Path('backend/.dockerignore').read_bytes())
 (root/'Dockerfile').write_text('FROM stockflow-backend:phase131\nCOPY . /context/\nENTRYPOINT ["/bin/sh","-c","find /context -type f | sort"]\n')
 allowed=['pom.xml','mvnw','.mvn/wrapper/maven-wrapper.properties','docker/entrypoint.sh','docker/healthcheck.sh','src/main/resources/allowed.properties']
 forbidden=['.env','secrets/jwt-private.pem','logs/proof.log','docs/task13.md','src/test/Test.java','target/app.jar','src/main/resources/leaked.pem','src/main/resources/.env','src/main/resources/task13.md','src/main/resources/logs/trace.log','src/main/resources/snapshot.dump','docker/.env.example','.mvn/wrapper/settings.xml','.mvn/private-config','docker/unused-secret','src/other/private.properties']
 for name in allowed+forbidden:
  dest=root/name;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text('phase131-context-exclusion-canary' if name in forbidden else 'allowed')
 image='stockflow-backend:phase131-context-'+secrets.token_hex(4)
 try:
  cmd('build','--tag',image,str(root))
  actual=cmd('run','--rm','--network','none',image).decode().splitlines()
  expected=sorted('/context/'+name for name in ['Dockerfile','.dockerignore',*allowed])
  report['context_allowlist_exact']=actual==expected
  report['context_excluded_canary_paths']=len(forbidden)
  if actual!=expected:
   print({'actual':actual,'expected':expected});raise RuntimeError('Context allowlist mismatch')
 finally:
  cmd('image','rm',image)
with tempfile.TemporaryDirectory(prefix='stockflow-phase131-layers-') as tmp:
 image_tar=pathlib.Path(tmp)/'image.tar'
 cmd('image','save','--output',str(image_tar),'stockflow-backend:phase131')
 markers=[b'-----BEGIN PRIVATE KEY-----',b'-----BEGIN RSA PRIVATE KEY-----',b'-----BEGIN OPENSSH PRIVATE KEY-----',b'-----BEGIN EC PRIVATE KEY-----']
 count=0;hits=[];marker_files=[];appfiles=[];allpaths=[];fixtures=[]
 with tarfile.open(image_tar) as outer:
  manifest=json.load(outer.extractfile('manifest.json'))[0]
  for layer_name in manifest['Layers']:
   count+=1
   with tarfile.open(fileobj=outer.extractfile(layer_name)) as layer:
    for item in layer:
     if not item.isfile(): continue
     allpaths.append(item.name)
     if item.name.startswith('app/'): appfiles.append(item.name)
     data=layer.extractfile(item).read()
     if any(marker in data for marker in markers): marker_files.append(item.name)
     blocks=re.findall(rb'-----BEGIN ((?:RSA |EC |OPENSSH )?PRIVATE KEY)-----[\r\n]+([A-Za-z0-9+/=\r\n]{40,})-----END \1-----',data)
     if blocks:
      fingerprints={hashlib.sha256(base64.b64decode(body)).hexdigest() for _,body in blocks}
      if item.name=='usr/lib/libgnutls.so.30.43.0' and hashlib.sha256(data).hexdigest()==known_library_sha256 and fingerprints==known_fixture_hashes:
       fixtures.append({'path':item.name,'public_selftest_key_count':len(fingerprints),'library_sha256':known_library_sha256})
      else: hits.append(item.name)
 report['runtime_layers_scanned']=count
 report['unexpected_private_key_files']=len(hits)
 report['public_upstream_selftest_fixtures']=fixtures
 report['key_marker_paths']=marker_files
 report['layer_application_files']=sorted(appfiles)
 report['no_build_cache_or_inputs_in_final_layers']=not any(n.startswith(('build/','root/.m2/')) for n in allpaths)
 if hits:
  report['private_key_block_paths']=hits
  pathlib.Path('backend/logs/phase131/context-layer-verification.json').write_text(json.dumps(report,indent=2)+'\n')
  print(json.dumps(report))
  raise RuntimeError('Unexpected private key material in runtime layers; values withheld')
 if not report['no_build_cache_or_inputs_in_final_layers']: raise RuntimeError('Build input found in runtime layers')
report['verdict']='PASS'
pathlib.Path('backend/logs/phase131/context-layer-verification.json').write_text(json.dumps(report,indent=2)+'\n')
print(json.dumps(report))
