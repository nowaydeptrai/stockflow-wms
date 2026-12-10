"""Scan final runtime layers for private PEM blocks; exact public fixture hashes only."""
import ast
import base64
import hashlib
import json
from pathlib import Path
import re
import subprocess
import tarfile
import tempfile
from image_policy import ROOT,locked

tree=ast.parse((ROOT/'backend/scripts/verification/verify-backend-image.py').read_text())
known={n.targets[0].id:ast.literal_eval(n.value) for n in tree.body if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id in ('known_fixture_hashes','known_library_sha256')}
results={}
for name,image in locked().items():
    result={'id':image['id'],'layers':0,'unexpected_private_key_paths':[],'public_selftest_fixtures':[]}
    with tempfile.TemporaryDirectory(prefix='stockflow-security-layers-') as folder:
        path=Path(folder)/'image.tar';subprocess.run(['docker','image','save','-o',str(path),image['id']],check=True,capture_output=True,timeout=180)
        with tarfile.open(path) as outer:
            for layer_name in json.load(outer.extractfile('manifest.json'))[0]['Layers']:
                result['layers']+=1
                with tarfile.open(fileobj=outer.extractfile(layer_name)) as layer:
                    for item in layer:
                        if not item.isfile():continue
                        data=layer.extractfile(item).read()
                        blocks=re.findall(rb'-----BEGIN ((?:RSA |EC |OPENSSH )?PRIVATE KEY)-----[\r\n]+([A-Za-z0-9+/=\r\n]{40,})-----END \1-----',data)
                        if not blocks:continue
                        fingerprints={hashlib.sha256(base64.b64decode(body)).hexdigest() for _,body in blocks}
                        if item.name=='usr/lib/libgnutls.so.30.43.0' and hashlib.sha256(data).hexdigest()==known['known_library_sha256'] and fingerprints==known['known_fixture_hashes']:
                            result['public_selftest_fixtures'].append({'path':item.name,'library_sha256':known['known_library_sha256'],'count':len(fingerprints)})
                        else:result['unexpected_private_key_paths'].append(item.name)
    results[name]=result
    (ROOT/'backend/logs/phase139/layer-secrets.json').write_text(json.dumps(results,indent=2))
    print(name+': '+str(len(result['unexpected_private_key_paths']))+' unexpected private-key paths')
assert all(not r['unexpected_private_key_paths'] for r in results.values())
