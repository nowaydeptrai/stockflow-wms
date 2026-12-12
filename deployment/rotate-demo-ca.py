"""Explicit owner-approved demo CA rollover. File-scoped trust, no Windows stores.
Stages a 365-day encrypted-key CA and 90-day leaf; verifies live rollback/forward.
Previous generations and private checkpoint files are retained, never overwritten.
"""
import argparse
import hashlib
import http.client
import importlib.util
import json
from pathlib import Path
import re
import secrets
import ssl
import subprocess
import time

from preflight import ROOT, load_configuration, validate
from secretctl import protected_directory, replace_paths
from image_policy import locked


def run(args, env=None):
    result = subprocess.run(args, env=env, capture_output=True, timeout=240)
    if result.returncode:
        out = ROOT/'backend/logs/task13-closure'
        out.mkdir(exist_ok=True)
        (out/('ca-command-failure-'+secrets.token_hex(6)+'.log')).write_bytes(result.stdout+result.stderr)
        raise RuntimeError('CA rollover command failed; private output withheld')
    return result.stdout


def digest(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def certificate_policy(ca_days, leaf_days):
    if type(ca_days) is not int or type(leaf_days) is not int or not 180 <= ca_days <= 730 or not 30 <= leaf_days <= 180 or leaf_days+30 > ca_days:
        raise ValueError('Use bounded CA and leaf lifetimes with renewal margin')


def activate(config):
    command, environment = validate(config)
    run(command+['up','-d','--no-build','--no-deps','--force-recreate','--wait','--wait-timeout','90','proxy'],environment)


def https(values):
    conn = http.client.HTTPSConnection('localhost',int(values['PROD_HTTPS_PORT']),
        context=ssl.create_default_context(cafile=values['PROD_TLS_CA_FILE']),timeout=20)
    conn.connect()
    peer = hashlib.sha256(conn.sock.getpeercert(binary_form=True)).hexdigest()
    conn.request('GET','/')
    response = conn.getresponse()
    response.read()
    conn.close()
    if response.status != 200:
        raise ValueError('Trusted demo HTTPS failed')
    return peer


def authenticated(values, state):
    spec = importlib.util.spec_from_file_location('closure_browser_client',ROOT/'deployment/verify-secrets.py')
    client_module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(client_module)
    client = client_module.Client(values)
    token = None
    try:
        if client.request('GET','/api/v1/auth/me')[0] != 401:
            raise ValueError('Anonymous denial failed')
        status, body, headers = client.login('demo.viewer',state['viewer_password_file'])
        if status != 200:
            raise ValueError('Trusted browser-adapter login failed')
        token = body['data']['accessToken']
        cookies = [value.lower() for key,value in headers if key.lower()=='set-cookie']
        if not cookies or any(not all(flag in value for flag in ['secure','httponly','samesite=strict']) for value in cookies):
            raise ValueError('Cookie attributes missing')
        for path in ['/api/v1/auth/me','/api/v1/products']:
            if client.request('GET',path,token=token)[0] != 200:
                raise ValueError('Authorized read failed')
        if client.request('POST','/api/v1/auth/browser/logout',{})[0] != 403:
            raise ValueError('CSRF denial failed')
        status, body, _ = client.request('GET','/api/v1/auth/browser/csrf')
        if status != 200 or client.request('POST','/api/v1/auth/browser/logout',{},proof=body['data']['csrfToken'])[0] != 200:
            raise ValueError('Logout failed')
        if client.request('GET','/api/v1/auth/me',token=token)[0] != 401:
            raise ValueError('Session revocation failed')
        token = None
    finally:
        if token:
            # Best effort revocation through the same verified HTTPS channel.
            try:
                _, body, _ = client.request('GET','/api/v1/auth/browser/csrf')
                client.request('POST','/api/v1/auth/browser/logout',{},proof=body['data']['csrfToken'])
            except Exception:
                pass


def main(ca_days=365, leaf_days=90):
    certificate_policy(ca_days,leaf_days)
    config = ROOT/'deployment/.env.demo.local'
    old = load_configuration(config)
    if not re.fullmatch(r'stockflow-prod-demo-[a-f0-9]{12}',old['PROD_PROJECT_NAME']):
        raise ValueError('Dedicated demo required')
    validate(config)
    old_state_path = Path(old['PROD_TLS_CA_FILE']).parent/'demo-state.json'
    old_state = json.loads(old_state_path.read_text())
    if old_state['project'] != old['PROD_PROJECT_NAME'] or old_state['ca_sha256'] != digest(old['PROD_TLS_CA_FILE']):
        raise ValueError('Original launcher identity mismatch')
    old_bytes = config.read_bytes()
    old_state_bytes = old_state_path.read_bytes()
    original_hashes = {name:digest(old[name]) for name in ['PROD_TLS_CERT_FILE','PROD_TLS_KEY_FILE','PROD_TLS_CA_FILE']}
    previous_peer = https(old)
    authenticated(old,old_state)
    parent = Path(old['PROD_TLS_CA_FILE']).parent.parent
    generation = protected_directory(parent/('closure-ca-'+secrets.token_hex(6)))
    issuer = protected_directory(generation/'issuer')
    password = protected_directory(generation/'passphrase')
    runtime = protected_directory(generation/'runtime')
    (generation/'previous-demo-config').write_bytes(old_bytes)
    (generation/'previous-demo-state.json').write_bytes(old_state_bytes)
    passfile = password/'ca-password.secret'
    passfile.write_text(secrets.token_urlsafe(48))
    passfile.chmod(0o400)
    (issuer/'leaf.ext').write_text('basicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:localhost,IP:127.0.0.1\nsubjectKeyIdentifier=hash\nauthorityKeyIdentifier=keyid,issuer\n')
    image = locked()['backend']['id']
    run(['docker','run','--rm','--network','none','--read-only','--user','0:0','--cap-drop','ALL','--cap-add','CHOWN','--security-opt','no-new-privileges:true',
         '--mount',f'type=bind,src={issuer},dst=/issuer','--mount',f'type=bind,src={password},dst=/pass,readonly',
         '--mount',f'type=bind,src={runtime},dst=/runtime','--entrypoint','sh',image,'-c',
         'set -eu; umask 077; openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -aes-256-cbc -pass file:/pass/ca-password.secret -out /issuer/ca.key 2>/dev/null; '
         f'openssl req -x509 -new -key /issuer/ca.key -passin file:/pass/ca-password.secret -sha256 -days {ca_days} -subj /CN=StockFlow-Demo-FileTrust-CA '
         '-addext basicConstraints=critical,CA:TRUE,pathlen:0 -addext keyUsage=critical,keyCertSign,cRLSign -out /issuer/ca.crt 2>/dev/null; '
         'openssl req -new -newkey rsa:3072 -nodes -subj /CN=localhost -keyout /runtime/tls.key -out /issuer/leaf.csr 2>/dev/null; '
         'openssl x509 -req -in /issuer/leaf.csr -CA /issuer/ca.crt -CAkey /issuer/ca.key -passin file:/pass/ca-password.secret '
         f'-set_serial 0x{secrets.token_hex(16)} -days {leaf_days} -sha256 -extfile /issuer/leaf.ext -out /runtime/tls.crt 2>/dev/null; '
         'cp /issuer/ca.crt /runtime/ca.crt; chmod 0400 /issuer/ca.key; chmod 0444 /issuer/ca.crt /runtime/ca.crt /runtime/tls.crt; '
         'chmod 0400 /runtime/tls.key; '
         'openssl verify -check_ss_sig -purpose sslserver -verify_hostname localhost -CAfile /issuer/ca.crt /runtime/tls.crt >/dev/null; '
         'openssl verify -purpose sslserver -verify_ip 127.0.0.1 -CAfile /issuer/ca.crt /runtime/tls.crt >/dev/null; '
         f'openssl x509 -in /runtime/tls.crt -checkend {(leaf_days-1)*86400} -noout >/dev/null; '
         f'openssl x509 -in /issuer/ca.crt -checkend {(ca_days-1)*86400} -noout >/dev/null; '
         'a=$(openssl x509 -in /runtime/tls.crt -pubkey -noout | openssl pkey -pubin -outform DER | openssl dgst -sha256); '
         'b=$(openssl pkey -in /runtime/tls.key -pubout -outform DER | openssl dgst -sha256); test "$a" = "$b"; chown 101:101 /runtime/tls.key'])
    # Verify the staged chain on a separate actual HTTPS listener before activation.
    server = None
    spec = importlib.util.spec_from_file_location('leaf_probe',ROOT/'deployment/verify-demo-leaf-renewal.py')
    leaf = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(leaf)
    try:
        server = run(['docker','run','-d','--rm','--name','stockflow-ca-stage-'+secrets.token_hex(6),'--user','101:101','--read-only',
            '--cap-drop','ALL','--security-opt','no-new-privileges:true','--memory','128m','--pids-limit','32','-p','127.0.0.1::8443',
            '--mount',f'type=bind,src={runtime},dst=/candidate,readonly','--entrypoint','openssl',image,'s_server','-accept','8443',
            '-cert','/candidate/tls.crt','-key','/candidate/tls.key','-www','-quiet']).decode().strip()
        detail = json.loads(run(['docker','inspect',server]))[0]
        port = int(detail['NetworkSettings']['Ports']['8443/tcp'][0]['HostPort'])
        candidate_peer = leaf.probe('localhost',port,runtime/'ca.crt')
        try:
            leaf.probe('localhost',port,old['PROD_TLS_CA_FILE'])
        except ssl.SSLCertVerificationError:
            pass
        else:
            raise ValueError('Old CA unexpectedly trusts new generation')
    finally:
        if server:
            run(['docker','stop',server])
    pem = (runtime/'ca.crt').read_text()
    der = ssl.PEM_cert_to_DER_cert(pem)
    state = dict(old_state,trust_mode='application-files',trust_added_by_demo=False,
                 ca_sha256=digest(runtime/'ca.crt'),ca_thumbprint=hashlib.sha1(der).hexdigest().upper(),
                 ca_der_sha256=hashlib.sha256(der).hexdigest(),ca_issuer_directory=str(issuer),
                 normal_edge_trust='PENDING_OWNER_APPROVAL')
    (runtime/'demo-state.json').write_text(json.dumps(state,indent=2))
    updates = {'PROD_TLS_CA_FILE':(runtime/'ca.crt').as_posix(),'PROD_TLS_CERT_FILE':(runtime/'tls.crt').as_posix(),
               'PROD_TLS_KEY_FILE':(runtime/'tls.key').as_posix()}
    try:
        replace_paths(config,updates)
        activate(config)
        new = load_configuration(config)
        if https(new)!=candidate_peer:
            raise ValueError('Candidate served identity mismatch')
        authenticated(new,state)
        # Exercise a real compatible rollback while the previous chain is valid.
        config.write_bytes(old_bytes)
        activate(config)
        if https(old)!=previous_peer:
            raise ValueError('Rollback served identity mismatch')
        authenticated(old,old_state)
        replace_paths(config,updates)
        activate(config)
        if https(load_configuration(config))!=candidate_peer:
            raise ValueError('Forward reactivation mismatch')
        authenticated(load_configuration(config),state)
    except Exception:
        config.write_bytes(old_bytes)
        activate(config)
        raise
    if old_state_path.read_bytes()!=old_state_bytes or any(digest(old[n])!=h for n,h in original_hashes.items()):
        raise ValueError('Previous generation changed')
    cert = ssl._ssl._test_decode_cert(str(runtime/'tls.crt'))
    ca = ssl._ssl._test_decode_cert(str(runtime/'ca.crt'))
    report = {'status':'PASS','ca_policy_days':ca_days,'leaf_policy_days':leaf_days,'chain_hostname_ip_key_pair_verified':True,
              'staged_https_verified':True,'authenticated_https_verified':True,'old_ca_rejects_new_leaf':True,
              'live_rollback_and_forward_verified':True,'previous_generation_unchanged':True,'trust_mode':'application-files',
              'windows_stores_changed':False,'normal_edge_trust':'PENDING','leaf_not_after':cert['notAfter'],
              'ca_not_after':ca['notAfter'],'ca_file_sha256':state['ca_sha256'],'ca_der_sha256':state['ca_der_sha256'],
              'ca_thumbprint':state['ca_thumbprint'],'leaf_san':cert['subjectAltName'],
              'rollback_limit':'previous chain must remain valid and pass the existing 24-hour preflight margin'}
    out = ROOT/'backend/logs/task13-closure'
    path = out/('ca-rollover-'+secrets.token_hex(6)+'.json')
    path.write_text(json.dumps(report,indent=2))
    (generation/'rollover-result.json').write_text(json.dumps(report,indent=2))
    print(json.dumps(report))


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--execute',action='store_true')
    args = parser.parse_args()
    if not args.execute:
        parser.error('Explicit demo CA authorization required')
    try:
        main()
    except Exception as error:
        raise SystemExit('CA rollover failed: '+type(error).__name__+'; private values withheld')
