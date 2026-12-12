"""Owner-approved demo leaf renewal: stage/validate before switching proxy only.
No CA rotation/trust-store change; prior configuration and keys remain retained.
"""
import hashlib
import http.client
import json
from pathlib import Path
import secrets
import ssl
import subprocess
import time
from urllib.parse import urlsplit

from preflight import ROOT, load_configuration, validate
from secretctl import protected_directory, tls_leaf, replace_paths
from image_policy import locked


def run(args):
    p = subprocess.run(args, capture_output=True, timeout=240)
    if p.returncode:
        raise RuntimeError('Renewal command failed; private output withheld')
    return p.stdout


def probe(host, port, ca):
    connection = http.client.HTTPSConnection(host, port, context=ssl.create_default_context(cafile=str(ca)), timeout=15)
    connection.connect()
    peer = hashlib.sha256(connection.sock.getpeercert(binary_form=True)).hexdigest()
    connection.request('GET', '/')
    response = connection.getresponse()
    response.read()
    connection.close()
    if response.status != 200:
        raise ValueError('HTTPS response rejected')
    return peer


def main():
    config = ROOT/'deployment/.env.demo.local'
    values = load_configuration(config)
    if not __import__('re').fullmatch(r'stockflow-prod-demo-[a-f0-9]{12}', values['PROD_PROJECT_NAME']):
        raise ValueError('Dedicated demo required')
    command, environment = validate(config)
    issuer = Path(values['PROD_TLS_CA_FILE']).parent
    folder = protected_directory(issuer.parent/('closure-leaf-'+secrets.token_hex(6)))
    before = config.read_bytes()
    (folder/'previous-demo-config').write_bytes(before)
    before_hashes = {name: hashlib.sha256(Path(values[name]).read_bytes()).hexdigest()
                     for name in ('PROD_TLS_CERT_FILE','PROD_TLS_KEY_FILE','PROD_TLS_CA_FILE')}
    tls_leaf(folder, issuer)
    image = locked()['backend']['id']
    run(['docker','run','--rm','--network','none','--user','101:101','--read-only',
         '--mount',f'type=bind,src={folder},dst=/candidate,readonly',
         '--mount',f'type=bind,src={issuer},dst=/issuer,readonly','--entrypoint','sh',image,'-c',
         'set -eu; openssl verify -purpose sslserver -verify_hostname localhost -CAfile /issuer/ca.crt /candidate/tls.crt >/dev/null; '
         'openssl x509 -in /candidate/tls.crt -checkend 86400 -noout >/dev/null; '
         'openssl x509 -in /candidate/tls.crt -ext subjectAltName | grep -q DNS:localhost; '
         'openssl x509 -in /candidate/tls.crt -ext subjectAltName | grep -q "IP Address:127.0.0.1"'])
    name = 'stockflow-closure-leaf-'+secrets.token_hex(6)
    container = None
    try:
        container = run(['docker','run','-d','--rm','--name',name,'--user','101:101','--read-only',
            '--cap-drop','ALL','--security-opt','no-new-privileges:true','--memory','128m','--pids-limit','32',
            '-p','127.0.0.1::8443','--mount',f'type=bind,src={folder},dst=/candidate,readonly',
            '--entrypoint','openssl',image,'s_server','-accept','8443','-cert','/candidate/tls.crt',
            '-key','/candidate/tls.key','-www','-quiet']).decode().strip()
        inspected = json.loads(run(['docker','inspect',container]))[0]
        port = int(inspected['NetworkSettings']['Ports']['8443/tcp'][0]['HostPort'])
        candidate_hash = probe('localhost', port, values['PROD_TLS_CA_FILE'])
    finally:
        if container:
            run(['docker','stop',container])
    updates = {'PROD_TLS_CERT_FILE': (folder/'tls.crt').as_posix(), 'PROD_TLS_KEY_FILE': (folder/'tls.key').as_posix()}
    replace_paths(config, updates)
    try:
        command, environment = validate(config)
        result = subprocess.run(command+['up','-d','--no-build','--no-deps','--force-recreate','--wait','--wait-timeout','90','proxy'],env=environment,capture_output=True,timeout=180)
        if result.returncode:
            raise RuntimeError('Proxy activation failed')
        url = urlsplit(values['PROD_BROWSER_ORIGIN'])
        if probe(url.hostname, url.port, values['PROD_TLS_CA_FILE']) != candidate_hash:
            raise ValueError('Served certificate mismatch')
    except Exception:
        config.write_bytes(before)
        rollback_command, rollback_env = validate(config)
        rollback = subprocess.run(rollback_command+['up','-d','--no-build','--no-deps','--force-recreate','--wait','--wait-timeout','90','proxy'],env=rollback_env,capture_output=True,timeout=180)
        if rollback.returncode:
            raise RuntimeError('Proxy rollback requires operator investigation')
        raise
    if any(hashlib.sha256(Path(values[k]).read_bytes()).hexdigest()!=v for k,v in before_hashes.items()):
        raise ValueError('Original TLS generation changed')
    decoded = ssl._ssl._test_decode_cert(str(folder/'tls.crt'))
    report = {'status':'PASS','candidate_https_before_activation':True,'served_candidate_sha256':candidate_hash,
              'old_generation_preserved':True,'ca_unchanged':True,'trust_store_changed':False,
              'not_before':decoded['notBefore'],'not_after':decoded['notAfter'],
              'san':decoded.get('subjectAltName'), 'scope':'demo proxy TLS; authenticated application verification separate'}
    out = ROOT/'backend/logs/task13-closure'
    out.mkdir(exist_ok=True)
    path = out/('leaf-renewal-'+secrets.token_hex(6)+'.json')
    path.write_text(json.dumps(report,indent=2))
    print(json.dumps(report))


if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--execute', action='store_true', help='Explicit owner-approved demo leaf renewal')
    if not parser.parse_args().execute:
        parser.error('Use --execute only for the approved isolated demo')
    try:
        main()
    except Exception as error:
        raise SystemExit('Demo leaf renewal failed: '+type(error).__name__+'; private values withheld')
