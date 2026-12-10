"""Windows/Edge trusted local TLS acceptance on disposable production infrastructure.
Creates a dedicated temporary CurrentUser Root CA; removes that exact thumbprint
and all uniquely owned test resources in finally. No certificate-error overrides.
Run from repository root with --node pointing to an existing Node 24 executable.
"""
import argparse
import hashlib
import http.client
import ipaddress
import json
import os
from pathlib import Path
import re
import secrets
import socket
import ssl
import statistics
import subprocess
import time
from preflight import validate

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'backend/logs/phase134'


def run(arguments, *, environment=None, data=None, check=True, timeout=240):
    result = subprocess.run(arguments, input=data, env=environment, stdout=subprocess.PIPE,
                            stderr=subprocess.PIPE, timeout=timeout)
    if check and result.returncode:
        raise RuntimeError('Verification operation failed; private output withheld')
    return result


def stores():
    script = "[pscustomobject]@{Root=@(Get-ChildItem Cert:\\CurrentUser\\Root | ForEach-Object Thumbprint);My=@(Get-ChildItem Cert:\\CurrentUser\\My | ForEach-Object Thumbprint)} | ConvertTo-Json -Compress"
    result = json.loads(run(['powershell', '-NoProfile', '-NonInteractive', '-Command', script]).stdout)
    return {key: sorted(value or []) for key, value in result.items()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--node', default='node')
    args = parser.parse_args()
    if os.name != 'nt' or not run([args.node, '--version']).stdout.startswith(b'v24.'):
        raise SystemExit('This verifier requires Windows CurrentUser trust, Edge and existing Node 24')
    OUT.mkdir(parents=True, exist_ok=True)
    folder = OUT / ('verification-' + secrets.token_hex(5))
    folder.mkdir()
    private = folder / 'secrets'
    private.mkdir()
    identity = run(['whoami']).stdout.decode().strip()
    run(['icacls', str(private), '/inheritance:r', '/grant:r', identity + ':(OI)(CI)F', 'SYSTEM:(OI)(CI)F'])
    report = {'checks': {}, 'measurements': {}}
    checks, metrics = report['checks'], report['measurements']
    before = stores()
    (OUT / 'trust-before.json').write_text(json.dumps(before))
    thumbprint = None
    command = environment = None
    project = 'stockflow-phase134-' + secrets.token_hex(5)
    volume = project + '_pgdata'
    compose_file = ROOT / 'docker-compose.production.yml'

    def require(label, condition):
        checks[label] = bool(condition)
        if not condition:
            raise RuntimeError('Verification failed: ' + label)

    def compose(*arguments, check=True, data=None):
        return run(command + list(arguments), environment=environment, check=check, data=data)

    def cid(service):
        return compose('ps', '-aq', service).stdout.decode().strip()

    def inspect(service):
        return json.loads(run(['docker', 'inspect', cid(service)]).stdout)[0]

    def port():
        with socket.socket() as sock:
            sock.bind(('127.0.0.1', 0))
            return sock.getsockname()[1]

    def openssl(command_text):
        return run(['docker', 'run', '--rm', '--network', 'none', '--user', '0:0',
                    '--entrypoint', 'sh', '--mount', f'type=bind,src={private},dst=/proof',
                    'stockflow-backend:phase131', '-c', command_text])

    try:
        for name in ('admin-password', 'migration-password', 'runtime-password', 'bootstrap-password'):
            (private / name).write_text('V134!' + secrets.token_urlsafe(24) + 'a9', encoding='ascii')
        (private / 'leaf.ext').write_text('basicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:localhost,IP:127.0.0.1\nsubjectKeyIdentifier=hash\nauthorityKeyIdentifier=keyid,issuer\n')
        openssl('set -eu; umask 077; '
                'openssl req -x509 -newkey rsa:3072 -nodes -sha256 -days 7 '
                '-subj /CN=StockFlow-Phase134-Verification-Root -addext basicConstraints=critical,CA:TRUE,pathlen:0 '
                '-addext keyUsage=critical,keyCertSign,cRLSign -keyout /proof/ca.key -out /proof/ca.crt 2>/dev/null; '
                'openssl req -new -newkey rsa:3072 -nodes -subj /CN=localhost -keyout /proof/tls.key -out /proof/tls.csr 2>/dev/null; '
                'openssl x509 -req -in /proof/tls.csr -CA /proof/ca.crt -CAkey /proof/ca.key -CAcreateserial '
                '-days 3 -sha256 -extfile /proof/leaf.ext -out /proof/tls.crt 2>/dev/null; '
                'openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out /proof/jwt-private.pem 2>/dev/null; '
                'openssl pkey -in /proof/jwt-private.pem -pubout -out /proof/jwt-public.pem 2>/dev/null; '
                'openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out /proof/wrong.key 2>/dev/null; '
                'chown 101:101 /proof/tls.key /proof/wrong.key; '
                'chown 10001:10001 /proof/jwt-private.pem /proof/jwt-public.pem; '
                'chmod 0400 /proof/*.key /proof/*private.pem; chmod 0444 /proof/*.crt /proof/jwt-public.pem; '
                'openssl x509 -in /proof/ca.crt -fingerprint -sha1 -noout')
        fingerprint = openssl('openssl x509 -in /proof/ca.crt -fingerprint -sha1 -noout').stdout.decode()
        thumbprint = fingerprint.split('=')[1].strip().replace(':', '').upper()
        require('new_unique_ca', thumbprint not in before['Root'] and thumbprint not in before['My'])
        http_port, https_port = port(), port()
        while http_port == https_port:
            https_port = port()
        subnet_octet = secrets.randbelow(180) + 30
        # Avoid choosing a subnet already used by another Docker project.
        networks = run(['docker', 'network', 'ls', '--format', '{{.ID}}']).stdout.decode().split()
        used = json.loads(run(['docker', 'network', 'inspect', *networks]).stdout) if networks else []
        while any(ipaddress.ip_network(f'172.28.{subnet_octet}.0/24').overlaps(ipaddress.ip_network(c['Subnet']))
                  for n in used for c in (n.get('IPAM', {}).get('Config') or []) if c.get('Subnet') and ':' not in c['Subnet']):
            subnet_octet = (subnet_octet + 1) % 200 + 20
        origin = f'https://localhost:{https_port}'
        text = (ROOT / 'deployment/.env.example').read_text()
        values = {'PROD_PROJECT_NAME': project, 'PROD_HTTP_PORT': str(http_port), 'PROD_HTTPS_PORT': str(https_port),
                  'PROD_BROWSER_ORIGIN': origin, 'PROD_JWT_ISSUER': 'urn:stockflow:phase134',
                  'PROD_JWT_AUDIENCE': 'stockflow-api-phase134', 'PROD_APP_SUBNET': f'172.28.{subnet_octet}.0/24',
                  'PROD_PROXY_APP_IP': f'172.28.{subnet_octet}.2', 'PROD_PROXY_CONFIG_DIR': (folder / 'config').as_posix(),
                  'PROD_DB_ADMIN_PASSWORD_FILE': (private / 'admin-password').as_posix(),
                  'PROD_DB_MIGRATION_PASSWORD_FILE': (private / 'migration-password').as_posix(),
                  'PROD_DB_RUNTIME_PASSWORD_FILE': (private / 'runtime-password').as_posix(),
                  'PROD_JWT_PRIVATE_KEY_FILE': (private / 'jwt-private.pem').as_posix(),
                  'PROD_JWT_PUBLIC_KEY_FILE': (private / 'jwt-public.pem').as_posix(),
                  'PROD_TLS_CERT_FILE': (private / 'tls.crt').as_posix(), 'PROD_TLS_KEY_FILE': (private / 'tls.key').as_posix(),
                  'PROD_TLS_CA_FILE': (private / 'ca.crt').as_posix()}
        for key, value in values.items():
            text = re.sub('^' + key + '=.*$', lambda match: key + '=' + value, text, flags=re.MULTILINE)
        env_file = folder / '.env.verification'
        env_file.write_text(text)
        command, environment = validate(env_file)
        # This overlay is a disposable bootstrap/test instrumentation fixture,
        # not a production provisioning workflow. No secret value appears here.
        overlay = folder / 'verification.override.json'
        overlay.write_text(json.dumps({'services': {'backend': {'environment': {
            'APP_ADMIN_BOOTSTRAP_ENABLED': 'true', 'APP_ADMIN_USERNAME': 'tls.verification.admin',
            'SPRING_CONFIG_IMPORT': 'configtree:/run/bootstrap/', 'SERVER_TOMCAT_ACCESSLOG_ENABLED': 'true',
            'SERVER_TOMCAT_ACCESSLOG_DIRECTORY': '/tmp/verified-access', 'SERVER_TOMCAT_ACCESSLOG_BUFFERED': 'false',
            'SERVER_TOMCAT_ACCESSLOG_REQUEST_ATTRIBUTES_ENABLED': 'true', 'SERVER_TOMCAT_ACCESSLOG_PATTERN': '%a %m %U %s'},
            'secrets': [{'source': 'verification_admin_password', 'target': '/run/bootstrap/app.admin.password'}]}},
            'secrets': {'verification_admin_password': {'file': str(private / 'bootstrap-password')}}}, indent=2))
        command += ['-f', str(overlay)]
        (OUT / 'verification-metadata.json').write_text(json.dumps({'project': project, 'ca_thumbprint': thumbprint, 'origin': origin, 'temporary_directory': str(folder)}, indent=2))
        start = time.monotonic()
        result = compose('up', '-d', '--no-build', '--wait', '--wait-timeout', '180', check=False)
        (OUT / 'startup.log').write_bytes(result.stdout + result.stderr)
        require('clean_https_stack_startup', result.returncode == 0)
        metrics['clean_stack_startup_seconds'] = round(time.monotonic() - start, 3)
        context = ssl.create_default_context(cafile=str(private / 'ca.crt'))

        def request(path, *, secure=True, ctx=context, method='GET', body=None, headers=None):
            connection = http.client.HTTPSConnection('localhost', https_port, context=ctx, timeout=15) if secure else http.client.HTTPConnection('localhost', http_port, timeout=15)
            connection.request(method, path, body=body, headers=headers or {})
            response = connection.getresponse()
            result = response.status, response.getheaders(), response.read()
            connection.close()
            return result

        rejected = False
        try:
            request('/healthz', ctx=ssl.create_default_context())
        except ssl.SSLCertVerificationError:
            rejected = True
        require('untrusted_test_ca_rejected_before_install', rejected)
        run(['certutil', '-user', '-addstore', '-f', 'Root', str(private / 'ca.crt')])
        require('temporary_ca_installed_only_current_user', thumbprint in stores()['Root'])
        require('system_trust_validates_chain_and_hostname', request('/healthz', ctx=ssl.create_default_context())[0] == 200)
        require('verification_context_requires_certificates', context.check_hostname and context.verify_mode == ssl.CERT_REQUIRED)
        redirect = request('/workspace/products?probe=1', secure=False)
        require('canonical_http_redirect', redirect[0] == 308 and dict(redirect[1]).get('Location') == origin + '/workspace/products?probe=1')
        require('unrecognized_http_host_rejected', request('/', secure=False, headers={'Host': 'wrong.invalid'})[0] == 421)
        require('unrecognized_https_host_rejected', request('/', headers={'Host': 'wrong.invalid'})[0] == 421)
        page = request('/login')
        names = [name.lower() for name, _ in page[1]]
        headers = {name.lower(): value for name, value in page[1]}
        require('single_csp_and_hsts', names.count('content-security-policy') == 1 and names.count('strict-transport-security') == 1)
        require('accepted_csp_preserved', headers.get('content-security-policy') == "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'")
        require('security_headers', headers.get('strict-transport-security') == 'max-age=86400' and headers.get('x-content-type-options') == 'nosniff' and headers.get('referrer-policy') == 'same-origin')
        require('https_spa_refresh', request('/workspace/products')[2] == page[2])
        require('management_denied', request('/actuator/health')[0] == 404)
        require('anonymous_real_api_401', request('/api/v1/auth/me')[0] == 401)
        require('request_body_limit_413', request('/api/v1/auth/browser/login', method='POST', body=b'x' * 1048577, headers={'Content-Type': 'application/json'})[0] == 413)
        for service in ('backend', 'postgres', 'frontend', 'migrator'):
            require('unpublished_' + service, not inspect(service)['HostConfig'].get('PortBindings'))
        require('proxy_only_loopback_ports', all(binding['HostIp'] == '127.0.0.1' for entries in inspect('proxy')['HostConfig']['PortBindings'].values() for binding in entries))
        require('frontend_static_only_network', set(inspect('frontend')['NetworkSettings']['Networks']) == {project + '_web'})
        require('proxy_not_database_network', project + '_database' not in inspect('proxy')['NetworkSettings']['Networks'])
        require('tls_private_key_mount_readonly', all(not item['RW'] for item in inspect('proxy')['Mounts'] if item['Destination'].startswith('/run/secrets/')))
        # External header injection must not influence the backend's observed IP.
        forged = '198.51.100.77'
        request('/api/v1/auth/me', headers={'X-Forwarded-For': forged, 'X-Forwarded-Proto': 'http', 'X-Forwarded-Host': 'wrong.invalid', 'X-Forwarded-Port': '80', 'Forwarded': 'for=' + forged})
        edge = compose('logs', '--no-log-prefix', 'proxy').stdout.decode(errors='replace')
        access = compose('exec', '-T', 'backend', 'sh', '-c', 'cat /tmp/verified-access/*').stdout.decode()
        edge_ip = [line.split()[0] for line in edge.splitlines() if ' GET /api/v1/auth/me 401 ' in line][-1]
        backend_ip = [line.split()[0] for line in access.splitlines() if ' GET /api/v1/auth/me 401' in line][-1]
        require('forwarded_ip_is_observed_client_not_injected', edge_ip == backend_ip and backend_ip != forged)
        proof_headers = ['--header', 'X-Forwarded-Proto: https', '--header', 'X-Forwarded-For: ' + forged,
                         '--header', 'X-Forwarded-Host: localhost', '--header', 'X-Forwarded-Port: ' + str(https_port)]
        # BusyBox wget exits before printing all headers on 401. Use the real
        # permitted health endpoint to observe both sides of the trust boundary.
        trusted = compose('exec', '-T', 'proxy', 'wget', '-S', '-O', '-', *proof_headers, 'http://backend:8080/actuator/health', check=False)
        untrusted = compose('exec', '-T', 'backend', 'wget', '-S', '-O', '-', *proof_headers, 'http://127.0.0.1:8080/actuator/health', check=False)
        metrics['forwarded_https_probe'] = {'trusted_source_hsts': b'strict-transport-security' in trusted.stderr.lower(),
                                           'untrusted_source_hsts': b'strict-transport-security' in untrusted.stderr.lower()}
        require('forwarded_https_trusted_only_from_exact_proxy', b'strict-transport-security' in trusted.stderr.lower() and b'strict-transport-security' not in untrusted.stderr.lower())
        time.sleep(10)
        ids = [cid(service) for service in ('postgres', 'backend', 'frontend', 'proxy')]
        samples = []
        units = {'B': 1, 'KiB': 1024, 'MiB': 1024**2, 'GiB': 1024**3}
        for _ in range(3):
            rows = [json.loads(line) for line in run(['docker', 'stats', '--no-stream', '--format', '{{json .}}', *ids]).stdout.decode().splitlines()]
            memories = [re.fullmatch(r'([0-9.]+)([A-Za-z]+)', row['MemUsage'].split('/')[0].strip()).groups() for row in rows]
            samples.append({'memory_bytes': round(sum(float(number) * units[unit] for number, unit in memories)), 'cpu_percent': round(sum(float(row['CPUPerc'].rstrip('%')) for row in rows), 3)})
        metrics['aggregate_idle_samples'] = samples
        timings = {}
        for path in ('/healthz', '/login', '/api/v1/auth/me'):
            durations = []
            for _ in range(5):
                start = time.monotonic()
                result = request(path)
                require('https_status_' + path, result[0] == (401 if path.endswith('/me') else 200))
                durations.append(round((time.monotonic() - start) * 1000, 3))
            timings[path] = {'samples_ms': durations, 'median_ms': statistics.median(durations), 'max_ms': max(durations)}
        metrics['fresh_connection_https_timings'] = timings
        browser_environment = dict(os.environ, STOCKFLOW_HTTPS_ORIGIN=origin,
                                   STOCKFLOW_HTTPS_PASSWORD_FILE=str(private / 'bootstrap-password'),
                                   NODE_EXTRA_CA_CERTS=str(private / 'ca.crt'))
        with (OUT / 'browser.log').open('wb') as log:
            browser = subprocess.run([args.node, 'node_modules/@playwright/test/cli.js', 'test', '--config', 'playwright.https.config.ts'],
                                     cwd=ROOT / 'frontend', env=browser_environment, stdout=log, stderr=subprocess.STDOUT, timeout=180)
        require('real_backend_edge_browser_acceptance', browser.returncode == 0)
        # Configuration failures are checked without changing the running stack.
        (private / 'invalid.crt').write_text('invalid certificate')
        cases = [('PROD_TLS_KEY_FILE', str(private / 'missing.key')), ('PROD_TLS_CERT_FILE', str(private / 'invalid.crt')),
                 ('PROD_TLS_KEY_FILE', str(private / 'wrong.key'))]
        for index, (key, value) in enumerate(cases):
            result = run(['python', 'deployment/preflight.py', '--env-file', str(env_file)],
                         environment=dict(os.environ, **{key: value}), check=False)
            require('tls_preflight_failure_' + str(index), result.returncode != 0)
        result = run(['python', 'deployment/preflight.py', '--env-file', str(env_file)],
                     environment=dict(os.environ, PROD_HOSTNAME='wrong.invalid', PROD_BROWSER_ORIGIN=f'https://wrong.invalid:{https_port}'), check=False)
        require('tls_hostname_mismatch_rejected', result.returncode != 0)
        report['verdict'] = 'PASS'
    except Exception as error:
        report['verdict'] = 'FAIL'
        report['error'] = str(error)
        raise
    finally:
        # A fixed production file/project command is used even if preflight failed.
        if command is not None:
            metadata = run(['docker', 'volume', 'inspect', volume], check=False)
            if metadata.returncode == 0 and json.loads(metadata.stdout)[0].get('Labels', {}).get('com.docker.compose.project') != project:
                raise RuntimeError('Verification volume ownership mismatch; deletion refused')
            compose('down', '--volumes', '--timeout', '30', check=False)
        if thumbprint and thumbprint not in before['Root']:
            run(['certutil', '-user', '-delstore', 'Root', thumbprint], check=False)
        after = stores()
        (OUT / 'trust-after.json').write_text(json.dumps(after))
        report['cleanup'] = {'trust_stores_restored': before == after,
                             'containers_removed': not run(['docker', 'ps', '-a', '--filter', 'label=com.docker.compose.project=' + project, '--format', '{{.Names}}']).stdout.strip(),
                             'volume_removed': run(['docker', 'volume', 'inspect', volume], check=False).returncode != 0,
                             'networks_removed': not run(['docker', 'network', 'ls', '--filter', 'label=com.docker.compose.project=' + project, '--format', '{{.Name}}']).stdout.strip()}
        # Remove only files in this newly generated, checked secret directory.
        require_directory = private.resolve()
        if not require_directory.is_relative_to(OUT.resolve()) or private.parent != folder:
            raise RuntimeError('Refusing unexpected secret cleanup target')
        removed = 0
        for file in private.iterdir():
            if file.is_symlink() or not file.is_file() or file.resolve().parent != require_directory:
                raise RuntimeError('Unexpected verification secret entry; deletion refused')
            file.chmod(0o600)
            file.unlink()
            removed += 1
        private.rmdir()
        report['cleanup']['generated_secret_files_removed'] = removed
        if not all(value for value in report['cleanup'].values()):
            report['verdict'] = 'FAIL'
        (OUT / 'verification.json').write_text(json.dumps(report, indent=2) + '\n')
        print(json.dumps({'verdict': report.get('verdict'), 'checks': len(checks), 'cleanup': report['cleanup']}))


if __name__ == '__main__':
    main()
