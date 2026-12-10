"""Phase 13.5 targeted disposable file-secret lifecycle verification.
No browser/trust installation, image rebuild, owner writes or general regression.
"""
import hashlib
import http.client
from http.cookies import SimpleCookie
import json
import os
from pathlib import Path
import secrets
import socket
import ssl
import subprocess
import time
from preflight import ROOT, validate, load_configuration
from secret_policy import password_policy, permissions, validate_files
from secretctl import provision, bootstrap_context, replace_paths, rotate, run

OUT = ROOT / 'backend/logs/phase135'
PG = 'postgres:16@sha256:07abc3f43c9395b0bdbbab36bc25ddb0e8d83cd4fcafb5fb7d6abe14ff156dd8'


def stores():
    if os.name != 'nt':
        return {}
    script = "[pscustomobject]@{Root=@(Get-ChildItem Cert:\\CurrentUser\\Root | ForEach-Object Thumbprint);My=@(Get-ChildItem Cert:\\CurrentUser\\My | ForEach-Object Thumbprint)} | ConvertTo-Json -Compress"
    data = json.loads(run(['powershell', '-NoProfile', '-NonInteractive', '-Command', script]))
    return {key: sorted(value or []) for key, value in data.items()}


def port():
    with socket.socket() as connection:
        connection.bind(('127.0.0.1', 0))
        return connection.getsockname()[1]


class Client:
    def __init__(self, values):
        self.values, self.cookies = values, {}
        self.context = ssl.create_default_context(cafile=values['PROD_TLS_CA_FILE'])

    def request(self, method, path, data=None, token=None, proof=None):
        connection = http.client.HTTPSConnection('localhost', int(self.values['PROD_HTTPS_PORT']), context=self.context, timeout=15)
        connection._create_connection = lambda address, timeout, source_address: socket.create_connection(('127.0.0.1', address[1]), timeout)
        headers = {'Origin': self.values['PROD_BROWSER_ORIGIN'], 'Sec-Fetch-Site': 'same-origin'}
        if '/auth/browser/' in path:
            headers['Cookie'] = '; '.join(k + '=' + v for k, v in self.cookies.items())
        if token:
            headers['Authorization'] = 'Bearer ' + token
        if proof:
            headers['X-StockFlow-CSRF'] = proof
        if data is not None:
            headers['Content-Type'] = 'application/json'
        connection.request(method, path, json.dumps(data) if data is not None else None, headers)
        response = connection.getresponse()
        raw, pairs, status = response.read(), response.getheaders(), response.status
        for key, value in pairs:
            if key.lower() == 'set-cookie':
                parsed = SimpleCookie(); parsed.load(value)
                self.cookies.update({name: item.value for name, item in parsed.items()})
        connection.close()
        try:
            body = json.loads(raw)
        except ValueError:
            body = {}
        return status, body, pairs

    def login(self, username, file):
        status, body, _ = self.request('GET', '/api/v1/auth/browser/csrf')
        assert status == 200
        proof = body['data']['csrfToken']
        return self.request('POST', '/api/v1/auth/browser/login', {'username': username, 'password': Path(file).read_text().strip()}, proof=proof)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    folder = OUT / ('lifecycle-' + secrets.token_hex(5)); folder.mkdir()
    config = folder / '.env.verification'
    project = 'stockflow-phase135-' + secrets.token_hex(5)
    report = {'project': project, 'checks': {}, 'seconds': {}, 'cost_vnd': 0}
    checks = report['checks']
    before = stores()
    command = environment = None
    known = []

    def require(label, value):
        checks[label] = bool(value)
        if not value:
            raise RuntimeError('Check failed: ' + label)

    def compose(*args):
        return run(command + list(args), env=environment)

    def cid(service):
        return compose('ps', '-aq', service).decode().strip()

    def refresh():
        nonlocal command, environment
        command, environment = validate(config)
        return load_configuration(config)

    def collect(files):
        for file in files:
            data = Path(file).read_bytes().strip()
            if data:
                known.append(data)

    def no_leaks(label):
        ids = compose('ps', '-aq').decode().split()
        inspection = run(['docker', 'inspect', *ids])
        logs = compose('logs', '--no-color')
        surface = inspection + logs
        for service in ('postgres', 'backend', 'proxy', 'frontend'):
            user = ['--user', 'postgres'] if service == 'postgres' else []
            surface += run(['docker', 'exec', *user, cid(service), 'sh', '-c', 'cat /proc/1/environ /proc/1/cmdline'])
        require(label, all(value not in surface for value in known))

    def db_login(file, role):
        result = subprocess.run(['docker', 'run', '--rm', '-i', '--network', project + '_database', '--read-only',
            '--cap-drop', 'ALL', '--security-opt', 'no-new-privileges:true', '--tmpfs', '/tmp:rw,noexec,nosuid,mode=1777',
            '--mount', f'type=bind,src={file},dst=/proof/password,readonly',
            '--mount', f'type=bind,src={ROOT / "deployment/secrets/pg-client.sh"},dst=/proof/client.sh,readonly',
            '--entrypoint', 'sh', PG, '/proof/client.sh', role], input=b'SELECT 1;\n', capture_output=True, timeout=20)
        return result.returncode == 0

    try:
        provision(folder / 'generation-1', config, project, 'secrets.verification.admin')
        # Pick a vacant application subnet, not the accepted development subnet.
        nets = run(['docker', 'network', 'ls', '-q']).decode().split()
        import ipaddress
        used = json.loads(run(['docker', 'network', 'inspect', *nets])) if nets else []
        subnet = next(f'172.29.{i}.0/24' for i in range(30, 240) if not any(
            ipaddress.ip_network(f'172.29.{i}.0/24').overlaps(ipaddress.ip_network(c['Subnet']))
            for n in used for c in (n.get('IPAM', {}).get('Config') or []) if c.get('Subnet') and ':' not in c['Subnet']))
        http_port, https_port = port(), port()
        while http_port == https_port:
            https_port = port()
        replace_paths(config, {'PROD_HTTP_PORT': http_port, 'PROD_HTTPS_PORT': https_port,
            'PROD_BROWSER_ORIGIN': f'https://localhost:{https_port}', 'PROD_APP_SUBNET': subnet,
            'PROD_PROXY_APP_IP': subnet.replace('.0/24', '.2'), 'PROD_JWT_ISSUER': 'urn:stockflow:phase135', 'PROD_JWT_AUDIENCE': 'stockflow-api-phase135'})
        values = refresh()
        collect([values[key] for key in ('PROD_DB_ADMIN_PASSWORD_FILE', 'PROD_DB_MIGRATION_PASSWORD_FILE', 'PROD_DB_RUNTIME_PASSWORD_FILE', 'PROD_BOOTSTRAP_PASSWORD_FILE', 'PROD_JWT_PRIVATE_KEY_FILE', 'PROD_TLS_KEY_FILE')])
        for label, data in [('empty', b''), ('default', b'changeme-1234567890abcdefghijklmnop'), ('repeated', b'a' * 43), ('whitespace', b' aBc1234567890123456789012345678901')]:
            try:
                password_policy(data)
            except ValueError:
                checks['reject_' + label] = True
            else:
                require('reject_' + label, False)
        for label, key, replacement in [('missing_file', 'PROD_DB_RUNTIME_PASSWORD_FILE', str(folder / 'missing')), ('duplicate_file', 'PROD_DB_RUNTIME_PASSWORD_FILE', values['PROD_DB_ADMIN_PASSWORD_FILE'])]:
            bad = dict(values); bad[key] = replacement
            try:
                validate_files(bad)
            except ValueError:
                checks['reject_' + label] = True
            else:
                require('reject_' + label, False)
        require('file_acls_restricted', permissions([values['PROD_DB_RUNTIME_PASSWORD_FILE']]) is None)
        if os.name == 'nt':
            canary = folder / 'generation-1' / 'acl-canary.secret'; canary.write_bytes(b'permission-check')
            run(['icacls', str(canary), '/grant', '*S-1-1-0:(R)'])
            try:
                permissions([canary])
            except ValueError:
                checks['reject_broad_acl'] = True
            else:
                require('reject_broad_acl', False)
            run(['icacls', str(canary), '/remove:g', '*S-1-1-0']); canary.unlink()
        start = time.monotonic()
        boot, boot_env = bootstrap_context(command, environment)
        run(boot + ['up', '-d', '--no-build', '--wait', '--wait-timeout', '180'], env=boot_env)
        report['seconds']['initial_stack'] = round(time.monotonic() - start, 2)
        client = Client(values)
        status, body, headers = client.login('secrets.verification.admin', values['PROD_BOOTSTRAP_PASSWORD_FILE'])
        require('file_only_bootstrap_https_login', status == 200)
        token = body['data']['accessToken']
        require('secure_cookie_attributes', all('Secure' in value and 'HttpOnly' in value and 'SameSite=Strict' in value for key, value in headers if key.lower() == 'set-cookie'))
        require('authenticated_api', client.request('GET', '/api/v1/products?page=0&size=1', token=token)[0] == 200)
        require('csrf_still_enforced', client.request('POST', '/api/v1/auth/browser/refresh', {})[0] == 403)
        no_leaks('no_secrets_in_logs_inspect_pid1')
        # Ordinary startup retires the bootstrap mount without resetting the user.
        compose('up', '-d', '--no-build', '--no-deps', '--force-recreate', '--wait', '--wait-timeout', '180', 'backend')
        backend = json.loads(run(['docker', 'inspect', cid('backend')]))[0]
        require('bootstrap_mount_retired', not any(m['Destination'].startswith('/run/bootstrap') for m in backend['Mounts']))
        require('bootstrap_disabled', 'APP_ADMIN_BOOTSTRAP_ENABLED=false' in backend['Config']['Env'])
        old_db = [values[key] for key in ('PROD_DB_ADMIN_PASSWORD_FILE', 'PROD_DB_MIGRATION_PASSWORD_FILE', 'PROD_DB_RUNTIME_PASSWORD_FILE')]
        roles = ('postgres', 'stockflow_migrator', 'stockflow_runtime')
        require('initial_db_credentials_work', all(db_login(file, role) for file, role in zip(old_db, roles)))
        start = time.monotonic(); rotate(config, 'database', folder / 'generation-db-2')
        report['seconds']['database_rotation'] = round(time.monotonic() - start, 2)
        values = refresh()
        new_db = [values[key] for key in ('PROD_DB_ADMIN_PASSWORD_FILE', 'PROD_DB_MIGRATION_PASSWORD_FILE', 'PROD_DB_RUNTIME_PASSWORD_FILE')]
        collect(new_db)
        require('old_all_three_db_credentials_rejected', all(not db_login(file, role) for file, role in zip(old_db, roles)))
        require('new_all_three_db_credentials_work', all(db_login(file, role) for file, role in zip(new_db, roles)))
        client = Client(values)
        status, body, _ = client.login('secrets.verification.admin', values['PROD_BOOTSTRAP_PASSWORD_FILE'])
        require('account_survives_db_recreation', status == 200)
        old_token = body['data']['accessToken']
        # Keep old refresh cookies to prove key rotation also revokes sessions.
        start = time.monotonic(); rotate(config, 'jwt', folder / 'generation-jwt-2')
        report['seconds']['jwt_rotation'] = round(time.monotonic() - start, 2)
        values = refresh(); collect([values['PROD_JWT_PRIVATE_KEY_FILE']])
        require('old_signing_token_rejected', client.request('GET', '/api/v1/products?page=0&size=1', token=old_token)[0] == 401)
        _, csrf, _ = client.request('GET', '/api/v1/auth/browser/csrf')
        require('old_refresh_family_revoked', client.request('POST', '/api/v1/auth/browser/refresh', {}, proof=csrf['data']['csrfToken'])[0] == 401)
        client = Client(values)
        status, body, _ = client.login('secrets.verification.admin', values['PROD_BOOTSTRAP_PASSWORD_FILE'])
        require('new_signing_key_login_works', status == 200)
        new_token = body['data']['accessToken']
        before_cert = Path(values['PROD_TLS_CERT_FILE']).read_bytes()
        start = time.monotonic(); rotate(config, 'tls', folder / 'generation-tls-2')
        report['seconds']['tls_rotation'] = round(time.monotonic() - start, 2)
        values = refresh(); collect([values['PROD_TLS_KEY_FILE']])
        require('new_leaf_same_explicit_ca_trusted', Client(values).request('GET', '/workspace/products')[0] == 200 and Path(values['PROD_TLS_CERT_FILE']).read_bytes() != before_cert)
        require('new_token_api_works_after_tls_rotation', Client(values).request('GET', '/api/v1/products?page=0&size=1', token=new_token)[0] == 200)
        no_leaks('rotated_secrets_absent_logs_inspect_pid1')
        for service in ('backend', 'postgres'):
            item = json.loads(run(['docker', 'inspect', cid(service)]))[0]
            require(service + '_not_published', not item['HostConfig']['PortBindings'])
        require('frontend_has_no_secret_mounts', not any('/run/secrets' in m['Destination'] or '/run/stockflow-db' in m['Destination'] for m in json.loads(run(['docker', 'inspect', cid('frontend')]))[0]['Mounts']))
        require('all_secret_mounts_readonly', all(not m['RW'] for service in ('backend', 'postgres', 'proxy') for m in json.loads(run(['docker', 'inspect', cid(service)]))[0]['Mounts'] if m['Destination'].startswith(('/run/secrets', '/run/stockflow-db'))))
        require('no_generated_secrets_in_report', all(value not in json.dumps(report).encode() for value in known))
        report['verdict'] = 'PASS'
    except Exception as error:
        import traceback
        report['failure_frames'] = [{'file': Path(f.filename).name, 'line': f.lineno, 'function': f.name} for f in traceback.extract_tb(error.__traceback__)]
        report['verdict'] = 'FAIL'
        report['error'] = str(error) if isinstance(error, (ValueError, RuntimeError, AssertionError)) else type(error).__name__
    finally:
        if command:
            run(command + ['down', '--timeout', '35'], env=environment)
            name = project + '_pgdata'
            metadata = json.loads(run(['docker', 'volume', 'inspect', name]))[0]
            if metadata.get('Labels', {}).get('com.docker.compose.project') == project:
                run(['docker', 'volume', 'rm', name])
        require('windows_trust_unchanged', stores() == before)
        # Remove only secrets we generated beneath this exact owned directory.
        resolved = folder.resolve()
        if not resolved.is_relative_to(OUT.resolve()):
            raise RuntimeError('Cleanup path guard refused')
        for directory in folder.glob('generation-*'):
            for file in directory.iterdir():
                if file.is_file() and not file.is_symlink():
                    file.chmod(0o600); file.unlink()
            directory.rmdir()
        checks['generated_private_files_removed'] = not list(folder.glob('generation-*'))
        (OUT / 'lifecycle-result.json').write_text(json.dumps(report, indent=2))
        print(json.dumps(report, indent=2))
    if report['verdict'] != 'PASS':
        raise SystemExit(1)


if __name__ == '__main__':
    main()
