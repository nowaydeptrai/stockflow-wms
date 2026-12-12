"""File-only local provisioning and controlled rotation. No values are printed.
Only run against the explicitly selected isolated production project. Never use
owner development secrets. Local CA generation does not install system trust.
"""
import argparse
import base64
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
from preflight import ROOT, load_configuration, validate
from secret_policy import PASSWORD_KEYS, password_policy, permissions
from image_policy import locked
CRYPTO_IMAGE = locked()['backend']['id']


def run(argv, *, data=None, env=None):
    result = subprocess.run(argv, input=data, env=env, capture_output=True, timeout=240)
    if result.returncode:
        raise ValueError('Secret operation failed; private subprocess output withheld')
    return result.stdout


def protected_directory(path):
    path = Path(path).resolve()
    if path.is_relative_to(ROOT) and not path.is_relative_to(ROOT / 'backend/logs/phase135'):
        raise ValueError('Secret generation must be outside the repository')
    path.mkdir(parents=True, exist_ok=False)
    if os.name == 'nt':
        identity = run(['whoami']).decode().strip()
        run(['icacls', str(path), '/inheritance:r', '/grant:r', identity + ':(OI)(CI)F', 'SYSTEM:(OI)(CI)F'])
    else:
        path.chmod(0o700)
    return path


def write_secret(path, data):
    with path.open('xb') as stream:
        stream.write(data)
    path.chmod(0o444)


def openssl(folder, script):
    # Command text contains only fixed paths/algorithms, never secret material.
    return run(['docker', 'run', '--rm', '--network', 'none', '--user', '0:0', '--entrypoint', 'sh',
                '--mount', f'type=bind,src={folder},dst=/proof', CRYPTO_IMAGE, '-c', 'set -eu; umask 077; ' + script])


def jwt_pair(folder):
    openssl(folder, 'openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out /proof/jwt-private.pem 2>/dev/null; '
            'openssl pkey -in /proof/jwt-private.pem -pubout -out /proof/jwt-public.pem 2>/dev/null; '
            'chown 10001:10001 /proof/jwt-private.pem /proof/jwt-public.pem; '
            'chmod 0400 /proof/jwt-private.pem; chmod 0444 /proof/jwt-public.pem')


def tls_leaf(folder, ca_folder):
    # The issuing CA stays offline: only this short-lived no-network tool reads it.
    run(['docker', 'run', '--rm', '--network', 'none', '--user', '0:0', '--entrypoint', 'sh',
         '--mount', f'type=bind,src={folder},dst=/proof', '--mount', f'type=bind,src={ca_folder},dst=/issuer,readonly',
         CRYPTO_IMAGE, '-c', 'set -eu; umask 077; '
         'openssl req -new -newkey rsa:3072 -nodes -subj /CN=localhost -keyout /proof/tls.key -out /proof/tls.csr 2>/dev/null; '
         'openssl x509 -req -in /proof/tls.csr -CA /issuer/ca.crt -CAkey /issuer/ca.key -set_serial 0x' + secrets.token_hex(16) +
         ' -days 3 -sha256 -extfile /issuer/leaf.ext -out /proof/tls.crt 2>/dev/null; '
         'chown 101:101 /proof/tls.key; chmod 0400 /proof/tls.key; chmod 0444 /proof/tls.crt; rm /proof/tls.csr'])


def replace_paths(env_file, updates):
    path = Path(env_file).resolve()
    text = path.read_text(encoding='utf-8-sig')
    for key, value in updates.items():
        if not re.search('^' + key + '=', text, re.M):
            raise ValueError('Configuration must declare all updated keys')
        text = re.sub('^' + key + '=.*$', lambda _: key + '=' + str(value), text, flags=re.M)
    candidate = path.with_name(path.name + '.candidate')
    with candidate.open('x', encoding='utf-8', newline='\n') as stream:
        stream.write(text)
    os.replace(candidate, path)


def provision(folder, env_file, project, bootstrap_user=None):
    configuration_path = Path(env_file).resolve()
    if configuration_path.is_relative_to(ROOT) and not (
            configuration_path.is_relative_to(ROOT / 'deployment') or configuration_path.is_relative_to(ROOT / 'backend/logs/phase135')):
        raise ValueError('In-repository production configuration belongs only in deployment or disposable evidence')
    if Path(env_file).exists():
        raise ValueError('Never overwrite an existing deployment configuration')
    if not re.fullmatch(r'stockflow-(?:prod[a-z0-9_-]*|phase135-[a-f0-9]{8,})', project):
        raise ValueError('Dedicated project required')
    folder = protected_directory(folder)
    for name in ('admin-password', 'migration-password', 'runtime-password', 'backup-encryption.secret'):
        write_secret(folder / name, secrets.token_urlsafe(32).encode())
    if bootstrap_user:
        if not re.fullmatch(r'[A-Za-z0-9_.-]{3,64}', bootstrap_user):
            raise ValueError('Invalid explicit bootstrap username')
        write_secret(folder / 'bootstrap-password', ('G!' + secrets.token_urlsafe(32) + 'a9').encode())
    jwt_pair(folder)
    (folder / 'leaf.ext').write_text('basicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:localhost,IP:127.0.0.1\nsubjectKeyIdentifier=hash\nauthorityKeyIdentifier=keyid,issuer\n')
    openssl(folder, 'openssl req -x509 -newkey rsa:3072 -nodes -sha256 -days 7 -subj /CN=StockFlow-Isolated-Local-CA '
            '-addext basicConstraints=critical,CA:TRUE,pathlen:0 -addext keyUsage=critical,keyCertSign,cRLSign '
            '-keyout /proof/ca.key -out /proof/ca.crt 2>/dev/null; chmod 0400 /proof/ca.key; chmod 0444 /proof/ca.crt')
    tls_leaf(folder, folder)
    config = Path(env_file).resolve()
    config.parent.mkdir(parents=True, exist_ok=True)
    config.write_text((ROOT / 'deployment/.env.example').read_text())
    updates = dict(zip(PASSWORD_KEYS, [(folder / name).as_posix() for name in ('admin-password', 'migration-password', 'runtime-password')]))
    updates.update({
        'PROD_PROJECT_NAME': project, 'PROD_PROXY_CONFIG_DIR': (folder.parent / (folder.name + '-nginx')).as_posix(),
        'PROD_JWT_PRIVATE_KEY_FILE': (folder / 'jwt-private.pem').as_posix(), 'PROD_JWT_PUBLIC_KEY_FILE': (folder / 'jwt-public.pem').as_posix(),
        'PROD_TLS_CERT_FILE': (folder / 'tls.crt').as_posix(), 'PROD_TLS_KEY_FILE': (folder / 'tls.key').as_posix(),
        'PROD_TLS_CA_FILE': (folder / 'ca.crt').as_posix(),
        'PROD_BOOTSTRAP_USERNAME': bootstrap_user or '',
        'PROD_BOOTSTRAP_PASSWORD_FILE': (folder / 'bootstrap-password').as_posix() if bootstrap_user else ''})
    replace_paths(config, updates)
    (folder / 'secret-manifest.json').write_text(json.dumps({'version': 1, 'project': project, 'local_only': True,
        'trust_installed': False, 'backup_encryption': 'key provisioned only; backup workflow deferred to Phase 13.6',
        'files': sorted(p.name for p in folder.iterdir())}, indent=2))
    return config


def bootstrap_context(command, environment):
    file = Path(environment.get('PROD_BOOTSTRAP_PASSWORD_FILE', ''))
    if not re.fullmatch(r'[A-Za-z0-9_.-]{3,64}', environment.get('PROD_BOOTSTRAP_USERNAME', '')) or not file.is_absolute() or file.is_symlink() or not file.is_file():
        raise ValueError('Explicit bootstrap username and isolated password file required')
    password_policy(file.read_bytes())
    if file.resolve().is_relative_to(ROOT) and not file.resolve().is_relative_to(ROOT / 'backend/logs/phase135'):
        raise ValueError('Bootstrap secret must be outside repository')
    permissions([file])
    return command + ['-f', str(ROOT / 'deployment/bootstrap.yml')], environment


def scram(password):
    salt = secrets.token_bytes(16)
    salted = hashlib.pbkdf2_hmac('sha256', password, salt, 4096)
    stored = hashlib.sha256(hmac.digest(salted, b'Client Key', 'sha256')).digest()
    server = hmac.digest(salted, b'Server Key', 'sha256')
    b64 = lambda value: base64.b64encode(value).decode()
    return 'SCRAM-SHA-256$4096:' + b64(salt) + '$' + b64(stored) + ':' + b64(server)


def sql(command, environment, statement):
    # SQL/verifiers travel only on stdin. No psql echo; failure text is withheld.
    return run(command + ['exec', '-T', '--user', 'postgres', 'postgres', 'psql', '-X', '-q', '-v', 'ON_ERROR_STOP=1', '-U', 'postgres', '-d', 'stockflow'],
               data=("SET log_statement='none'; SET log_min_error_statement='panic';\n" + statement).encode(), env=environment)


def rotate(env_file, kind, folder):
    command, environment = validate(env_file)
    values = load_configuration(env_file)
    if kind == 'tls' and not (Path(values['PROD_TLS_CA_FILE']).parent / 'ca.key').is_file():
        # The file-trust demo keeps its encrypted issuer separate from runtime.
        # Legacy three-day signing cannot use it; refuse BEFORE stopping ingress.
        raise ValueError('Separate encrypted TLS issuer requires its reviewed renewal procedure; no service stopped')
    folder = protected_directory(folder)
    state = {'kind': kind, 'project': values['PROD_PROJECT_NAME'], 'status': 'prepared',
             'previous_paths': {key: value for key, value in values.items() if key.endswith('_FILE')}, 'applied_roles': []}
    def checkpoint(status):
        state['status'] = status
        (folder / 'rotation-state.json').write_text(json.dumps(state, indent=2))
    checkpoint('prepared')
    run(command + ['stop', 'backend'] if kind in ('database', 'jwt') else command + ['stop', 'proxy'], env=environment)
    if kind == 'database':
        # Old/new generation retained for controlled recovery; no in-place edits.
        updates = {}
        roles = tuple(zip(PASSWORD_KEYS, ('admin-password', 'migration-password', 'runtime-password'), ('postgres', 'stockflow_migrator', 'stockflow_runtime')))
        for key, name, role in roles:
            password = secrets.token_urlsafe(32).encode()
            write_secret(folder / name, password)
            updates[key] = (folder / name).as_posix()
        state['candidate_paths'] = updates
        checkpoint('candidates_written')
        for key, name, role in roles:
            password = (folder / name).read_bytes()
            sql(command, environment, 'ALTER ROLE ' + role + " PASSWORD '" + scram(password) + "';\n" +
                ("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE usename='" + role + "' AND pid<>pg_backend_pid();"))
            state['applied_roles'].append(role)
            checkpoint('database_update_in_progress')
    elif kind == 'jwt':
        jwt_pair(folder)
        sql(command, environment, 'UPDATE refresh_tokens SET revoked_at=GREATEST(clock_timestamp(),created_at) WHERE revoked_at IS NULL;')
        updates = {'PROD_JWT_PRIVATE_KEY_FILE': (folder / 'jwt-private.pem').as_posix(), 'PROD_JWT_PUBLIC_KEY_FILE': (folder / 'jwt-public.pem').as_posix()}
    else:
        issuer = Path(values['PROD_TLS_CA_FILE']).parent
        permissions([issuer / 'ca.key'])
        tls_leaf(folder, issuer)
        updates = {'PROD_TLS_CERT_FILE': (folder / 'tls.crt').as_posix(), 'PROD_TLS_KEY_FILE': (folder / 'tls.key').as_posix()}
    replace_paths(env_file, updates)
    checkpoint('configuration_activated')
    command, environment = validate(env_file)
    if kind == 'database':
        run(command + ['up', '-d', '--no-build', '--force-recreate', '--wait', '--wait-timeout', '180'], env=environment)
    else:
        run(command + ['up', '-d', '--no-build', '--no-deps', '--force-recreate', '--wait', '--wait-timeout', '180', 'backend' if kind == 'jwt' else 'proxy'], env=environment)
    checkpoint('complete')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='operation', required=True)
    add = sub.add_parser('provision-local')
    add.add_argument('--directory', required=True)
    add.add_argument('--env-file', required=True)
    add.add_argument('--project', required=True)
    add.add_argument('--bootstrap-user')
    rot = sub.add_parser('rotate')
    rot.add_argument('--env-file', required=True)
    rot.add_argument('--kind', required=True, choices=('database', 'jwt', 'tls'))
    rot.add_argument('--directory', required=True)
    args = parser.parse_args()
    try:
        if args.operation == 'provision-local':
            provision(args.directory, args.env_file, args.project, args.bootstrap_user)
        else:
            rotate(args.env_file, args.kind, args.directory)
    except Exception as error:
        raise SystemExit('Refused: ' + str(error))
    print('PASS: file-only secret operation complete; no private values displayed')


if __name__ == '__main__':
    main()
