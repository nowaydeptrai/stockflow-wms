"""Fresh isolated production Compose smoke, including trusted HTTPS and auth.
Only uniquely owned stockflow-prodci-* resources are eligible for cleanup.
"""
import argparse
import importlib.util
import ipaddress
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import time

ROOT=Path(__file__).resolve().parent.parent
sys.path.insert(0,str(ROOT/'deployment'))
import secretctl
from preflight import validate,load_configuration
from secretctl import provision,replace_paths,bootstrap_context
from pipeline import OUT,write,run


def execute(args,data=None,env=None):
    p=subprocess.run(args,input=data,env=env,capture_output=True,timeout=240)
    if p.returncode:raise RuntimeError('Disposable smoke operation failed; output withheld')
    return p.stdout


def port():
    with socket.socket() as s:s.bind(('127.0.0.1',0));return s.getsockname()[1]


def cleanup():
    state=OUT/'smoke-state.json'
    if not state.exists():return
    item=json.loads(state.read_text());project=item['project'];folder=Path(item['folder']).resolve()
    if not re.fullmatch(r'stockflow-prodci-[a-f0-9]{12}',project) or folder.parent!=Path(tempfile.gettempdir()).resolve() or not folder.name.startswith('stockflow-ci-'):
        raise ValueError('Cleanup identity guard refused')
    command,env=validate(folder/'.env.ci',runtime_inputs=False)
    execute(command+['down','--timeout','35'],env=env)
    volume=project+'_pgdata'
    p=subprocess.run(['docker','volume','inspect',volume],capture_output=True)
    if p.returncode==0:
        metadata=json.loads(p.stdout)[0]
        if metadata.get('Labels',{}).get('com.docker.compose.project')!=project:raise ValueError('Volume ownership mismatch')
        execute(['docker','volume','rm',volume])
    # Linux unlink needs write permission on our parent directory, not file
    # ownership. Crypto inputs intentionally belong to container reader UIDs.
    if os.name=='nt':
        for path in folder.rglob('*'):
            if path.is_file() and not path.is_symlink():path.chmod(0o600)
    shutil.rmtree(folder);state.unlink()


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cleanup',action='store_true');a=p.parse_args()
    if a.cleanup:cleanup();return
    OUT.mkdir(parents=True,exist_ok=True)
    metadata=json.loads((OUT/'images.json').read_text())
    folder=Path(tempfile.mkdtemp(prefix='stockflow-ci-')).resolve();config=folder/'.env.ci'
    project='stockflow-prodci-'+secrets.token_hex(6)
    checks={};started=time.monotonic()
    def check(name,condition):
        checks[name]=bool(condition)
        if not condition:raise RuntimeError('Smoke check failed: '+name)
    # Provision using the image just built, never an owner/production secret.
    secretctl.CRYPTO_IMAGE=metadata['backend']['id']
    try:
        provision(folder/'generation-1',config,project,'ci.synthetic.admin')
        nets=execute(['docker','network','ls','-q']).decode().split()
        records=json.loads(execute(['docker','network','inspect',*nets])) if nets else []
        subnet=next(f'172.29.{i}.0/24' for i in range(30,240) if not any(ipaddress.ip_network(f'172.29.{i}.0/24').overlaps(ipaddress.ip_network(c['Subnet'])) for n in records for c in (n.get('IPAM',{}).get('Config') or []) if c.get('Subnet') and ':' not in c['Subnet']))
        hp,sp=port(),port()
        while hp==sp:sp=port()
        updates={'PROD_HTTP_PORT':hp,'PROD_HTTPS_PORT':sp,'PROD_BROWSER_ORIGIN':f'https://localhost:{sp}',
                 'PROD_APP_SUBNET':subnet,'PROD_PROXY_APP_IP':subnet.replace('.0/24','.2'),
                 'PROD_JWT_ISSUER':'urn:stockflow:ci:'+project,'PROD_JWT_AUDIENCE':'stockflow-ci'}
        for name,item in metadata.items():updates.update({'PROD_'+name.upper()+'_IMAGE':item['tag'],'PROD_'+name.upper()+'_EXPECTED_ID':item['id']})
        replace_paths(config,updates)
        (OUT/'smoke-state.json').write_text(json.dumps({'folder':str(folder),'project':project}))
        command,env=validate(config);values=load_configuration(config)
        boot,bootenv=bootstrap_context(command,env)
        execute(boot+['up','-d','--no-build','--wait','--wait-timeout','180'],env=bootenv)
        check('production_stack_healthy',True)
        spec=importlib.util.spec_from_file_location('ci_client',ROOT/'deployment/verify-secrets.py')
        module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
        client=module.Client(values)
        check('trusted_https_spa',client.request('GET','/workspace/products')[0]==200)
        status,body,headers=client.login('ci.synthetic.admin',values['PROD_BOOTSTRAP_PASSWORD_FILE'])
        check('fresh_https_login',status==200)
        token=body['data']['accessToken']
        check('authenticated_business_read',client.request('GET','/api/v1/products?page=0&size=1',token=token)[0]==200)
        check('anonymous_denied',client.request('GET','/api/v1/products?page=0&size=1')[0]==401)
        check('csrf_enforced',client.request('POST','/api/v1/auth/browser/refresh',{})[0]==403)
        check('secure_httponly_cookies',all('Secure' in v and 'HttpOnly' in v and 'SameSite=Strict' in v for k,v in headers if k.lower()=='set-cookie'))
        for service in ('postgres','backend'):
            cid=execute(command+['ps','-q',service],env=env).decode().strip()
            data=json.loads(execute(['docker','inspect',cid]))[0]
            check(service+'_private',not data['HostConfig']['PortBindings'])
        execute(command+['up','-d','--no-build','--no-deps','--force-recreate','--wait','--wait-timeout','120','backend'],env=env)
        check('ordinary_bootstrap_disabled_restart',client.request('GET','/api/v1/products?page=0&size=1',token=token)[0]==200)
        write('smoke.json',{'checks':checks,'seconds':round(time.monotonic()-started,3),'tls':'CA/hostname verified; trust store untouched','data':'fresh synthetic only'})
    finally:
        if (OUT/'smoke-state.json').exists():cleanup()
        elif folder.exists():
            if os.name=='nt':
                for path in folder.rglob('*'):
                    if path.is_file() and not path.is_symlink():path.chmod(0o600)
            shutil.rmtree(folder)


if __name__=='__main__':
    try:main();print('Compose smoke/cleanup: PASS')
    except Exception as error:print('Compose smoke: FAIL ('+type(error).__name__+'); private output withheld',file=sys.stderr);sys.exit(1)
