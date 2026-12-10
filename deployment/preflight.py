"""Validate isolated Compose configuration without displaying secret values.
Run from repository root: python deployment/preflight.py --env-file <file>
"""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
from tls_config import topology, prepare
from secret_policy import validate_files

ROOT = Path(__file__).resolve().parent.parent


def load_configuration(path):
    path = Path(path).resolve()
    if path in (ROOT / '.env', ROOT / 'frontend/.env'):
        raise ValueError('Use a separate deployment environment file')
    values = {}
    allowed = {line.partition('=')[0] for line in (ROOT / 'deployment/.env.example').read_text().splitlines() if line.startswith('PROD_')}
    for line in path.read_text(encoding='utf-8-sig').splitlines():
        line = line.strip()
        if not line or line.startswith('#'):
            continue
        key, separator, value = line.partition('=')
        if not separator or not re.fullmatch(r'PROD_[A-Z_]+', key) or key in values or key not in allowed:
            raise ValueError('Invalid or duplicate deployment configuration key')
        value = value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        values[key] = value
    # Only declared non-secret configuration overrides may enter this contract.
    for key, value in os.environ.items():
        if key.startswith('PROD_'):
            if key not in values:
                raise ValueError('Undeclared production environment override rejected')
            values[key] = value
    if any(re.search(r'(?:PASSWORD|TOKEN|SECRET|PRIVATE_KEY)$', key) for key in values):
        raise ValueError('Environment file may contain paths, never private values')
    return values


def compose_context(path, values):
    environment = dict(os.environ, **values)
    command = ['docker', 'compose', '--env-file', str(Path(path).resolve()), '-p', values['PROD_PROJECT_NAME'],
               '-f', str(ROOT / 'docker-compose.production.yml')]
    result = subprocess.run(command + ['config', '--quiet'], env=environment, capture_output=True)
    if result.returncode:
        raise ValueError('Production Compose configuration is invalid; values withheld')
    return command, environment


def validate(path, *, runtime_inputs=True):
    values = load_configuration(path)
    project = values.get('PROD_PROJECT_NAME', '')
    if not re.fullmatch(r'stockflow-(?:prod[a-z0-9_-]*|phase13[345]-[a-f0-9]{8,})', project):
        raise ValueError('Use a dedicated stockflow production or verification project name')
    topology(values)
    # A lost/expired key must block startup, not prevent a safe stop or status
    # inspection. Project/topology/model guards still apply to these operations.
    if not runtime_inputs:
        return compose_context(path, values)
    for key in ('PROD_JWT_ISSUER', 'PROD_JWT_AUDIENCE'):
        if not values.get(key) or 'dev' in values[key].lower():
            raise ValueError('Use explicit isolated JWT identifiers')
    port = int(values.get('PROD_HTTP_PORT', '8088'))
    if not 1024 <= port <= 65535:
        raise ValueError('Choose an unprivileged loopback port')
    validate_files(values)
    for service, minimum in [('BACKEND', 512), ('PG', 256), ('MIGRATOR', 384), ('FRONTEND', 32), ('PROXY', 32)]:
        memory = values.get('PROD_' + service + '_MEMORY', {'BACKEND': '768m', 'PG': '256m', 'MIGRATOR': '512m', 'FRONTEND': '64m', 'PROXY': '64m'}[service])
        parsed = re.fullmatch(r'([0-9]+)([mg])', memory.lower())
        if not parsed or int(parsed[1]) * (1024 if parsed[2] == 'g' else 1) < minimum:
            raise ValueError('Resource limit is invalid or below the conservative phase minimum')
        if not 0 < float(values.get('PROD_' + service + '_CPUS', '1')) <= 16:
            raise ValueError('CPU limit must be positive and at most 16')
    for service in ('BACKEND', 'FRONTEND', 'MIGRATOR', 'POSTGRES'):
        if service == 'POSTGRES' and not values.get('PROD_POSTGRES_IMAGE'):
            continue  # Explicit legacy configurations remain inspectable/stoppable.
        tag = values.get('PROD_' + service + '_IMAGE', '')
        expected = values.get('PROD_' + service + '_EXPECTED_ID', '')
        result = subprocess.run(['docker', 'image', 'inspect', tag], capture_output=True)
        if result.returncode or not expected or json.loads(result.stdout)[0]['Id'] != expected:
            raise ValueError('Accepted application image is missing or its identity changed')
    if values.get('PROD_POSTGRES_IMAGE'):
        volume = subprocess.run(['docker','volume','inspect',project+'_pgdata'],capture_output=True)
        if volume.returncode == 0:
            labels=json.loads(volume.stdout)[0].get('Labels') or {}
            if labels.get('stockflow.postgres-image-id') != values['PROD_POSTGRES_EXPECTED_ID']:
                raise ValueError('Database image/volume lineage mismatch; use a fresh isolated project and logical restore, never an in-place distro switch')
    # Validate the mounted signing pair as its actual non-root reader. Only
    # public DER fingerprints are compared; private output never leaves Docker.
    crypto = subprocess.run(['docker', 'run', '--rm', '--network', 'none', '--read-only', '--user', '10001:10001',
        '--cap-drop', 'ALL', '--security-opt', 'no-new-privileges:true', '--entrypoint', 'sh',
        '--mount', 'type=bind,src=' + values['PROD_JWT_PRIVATE_KEY_FILE'] + ',dst=/private.pem,readonly',
        '--mount', 'type=bind,src=' + values['PROD_JWT_PUBLIC_KEY_FILE'] + ',dst=/public.pem,readonly',
        values['PROD_BACKEND_IMAGE'], '-c',
        'set -eu; openssl pkey -in /private.pem -check -noout >/dev/null 2>&1; '
        'openssl pkey -in /private.pem -text -noout | head -1 | grep -Eq "(2048|3072|4096) bit"; '
        'a=$(openssl pkey -in /private.pem -pubout -outform DER | sha256sum); '
        'b=$(openssl pkey -pubin -in /public.pem -outform DER | sha256sum); test "$a" = "$b"'], capture_output=True)
    if crypto.returncode:
        raise ValueError('RSA signing pair is invalid, mismatched, weak or unreadable by runtime UID')
    prepare(values)
    return compose_context(path, values)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--env-file', required=True)
    args = parser.parse_args()
    try:
        validate(args.env_file)
    except Exception as error:
        raise SystemExit('Preflight refused: ' + str(error))
    print('PASS: isolated project, input files, image identities, resources and Compose model validated; no secrets displayed.')
