"""Verify Phase 13.2 on an isolated network; requires Docker, Python and Node 24.
Run from repo root with --node pointing to an existing Node 24 executable.
No TLS, production Compose, owner credentials or development service is used.
"""
import argparse
import gzip
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import secrets
import socket
import subprocess
import tarfile
import tempfile
import time

NODE_IMAGE = 'node:24.23.0-alpine@sha256:c20202e30389495313c0525dea9595a486ff2b09dda6bdf40bf95706e2498a54'


def docker(*args, check=True):
    result = subprocess.run(['docker', *args], stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=300)
    if check and result.returncode:
        raise RuntimeError('Docker verification operation failed; output withheld')
    return result


def inspect(name):
    return json.loads(docker('inspect', name).stdout)[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--node', default='node')
    opts = parser.parse_args()
    assert subprocess.check_output([opts.node, '--version']).startswith(b'v24.'), 'Use existing Node 24'
    output = Path('backend/logs/phase132')
    output.mkdir(parents=True, exist_ok=True)
    name = 'stockflow-phase132-' + secrets.token_hex(5)
    network, api, frontend, contents = [name + suffix for suffix in ('-net', '-api', '-web', '-contents')]
    image = 'stockflow-frontend:phase132'
    containers = []
    network_created = False
    report = {'checks': {}, 'measurements': {}}
    checks, metrics = report['checks'], report['measurements']

    def require(label, condition):
        checks[label] = bool(condition)
        if not condition:
            raise RuntimeError('Verification failed: ' + label)

    try:
        meta = json.loads(docker('image', 'inspect', image).stdout)[0]
        report['image_id'] = meta['Id']
        metrics['image_size_bytes'] = meta['Size']
        require('nonroot_default', meta['Config']['User'] == '101:101')
        require('nginx_entrypoint', meta['Config']['Entrypoint'] == ['nginx'])
        # Dedicated bridge with only frontend loopback publishing. On this
        # Docker engine an --internal-only bridge suppresses host port mapping.
        docker('network', 'create', network)
        network_created = True
        # Ask the host for a free loopback port; Docker refuses a collision.
        with socket.socket() as reservation:
            reservation.bind(('127.0.0.1', 0))
            port = reservation.getsockname()[1]
        fixture = Path('frontend/scripts/container-api-fixture.mjs').resolve()
        containers.append(api)
        docker('run', '-d', '--name', api, '--network', network, '--network-alias', 'backend',
               '--read-only', '--cap-drop=ALL', '--security-opt=no-new-privileges:true',
               '--mount', f'type=bind,src={fixture},dst=/fixture.mjs,readonly',
               '--env', f'FIXTURE_ORIGIN=http://localhost:{port}',
               '--entrypoint', 'node', NODE_IMAGE, '/fixture.mjs')
        containers.append(frontend)
        docker('create', '--name', frontend, '--network', network,
               '--publish', f'127.0.0.1:{port}:8080', '--read-only',
               '--tmpfs', '/tmp:rw,noexec,nosuid,size=32m,mode=1777',
               '--cap-drop=ALL', '--security-opt=no-new-privileges:true',
               '--memory=128m', '--cpus=1', '--pids-limit=64', image)
        # Measure frontend startup only after disposable fixture readiness.
        for _ in range(50):
            if docker('exec', api, 'wget', '-q', '-O', '-', 'http://127.0.0.1:8080/api/v1/drops', check=False).returncode == 0:
                break
            time.sleep(.1)
        start = time.monotonic()
        docker('start', frontend)

        def get(path, headers=None, method='GET'):
            connection = http.client.HTTPConnection('127.0.0.1', port, timeout=10)
            connection.request(method, path, headers=headers or {})
            response = connection.getresponse()
            body = response.read()
            result = response.status, {k.lower(): v for k, v in response.getheaders()}, body
            connection.close()
            return result

        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            try:
                if get('/healthz')[0] == 200:
                    break
            except (OSError, http.client.HTTPException):
                pass
            time.sleep(.05)
        else:
            raise RuntimeError('Nginx did not start')
        metrics['start_to_http_ready_seconds'] = round(time.monotonic() - start, 3)
        index_status, index_headers, index = get('/index.html')
        require('html_revalidates', index_status == 200 and index_headers.get('cache-control') == 'no-cache, must-revalidate')
        require('accepted_csp', index_headers.get('content-security-policy') == "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'")
        require('security_headers', index_headers.get('x-content-type-options') == 'nosniff' and index_headers.get('referrer-policy') == 'same-origin')
        require('server_version_hidden', '/' not in index_headers.get('server', ''))
        asset = re.search(rb'src="(/assets/[^\"]+\.js)"', index).group(1).decode()
        status, headers, raw = get(asset)
        require('hashed_js_cache', status == 200 and headers.get('cache-control') == 'public, max-age=31536000, immutable')
        require('asset_security_headers', headers.get('content-security-policy') == index_headers.get('content-security-policy'))
        require('js_mime', 'javascript' in headers.get('content-type', ''))
        zipped_status, zipped_headers, zipped = get(asset, {'Accept-Encoding': 'gzip'})
        require('gzip_content', zipped_status == 200 and zipped_headers.get('content-encoding') == 'gzip' and gzip.decompress(zipped) == raw)
        require('gzip_vary', 'accept-encoding' in zipped_headers.get('vary', '').lower())
        require('etag_revalidation', get(asset, {'If-None-Match': headers['etag']})[0] == 304)
        require('index_revalidation', get('/index.html', {'If-None-Match': index_headers['etag']})[0] == 304)
        missing = get('/assets/missing-12345678.js')
        require('missing_asset_not_spa_or_immutable', missing[0] == 404 and 'immutable' not in missing[1].get('cache-control', '') and missing[2] != index)
        require('error_security_headers', missing[1].get('content-security-policy') == index_headers.get('content-security-policy'))
        for path in ('/login', '/workspace/inventory-balances', '/workspace/purchase-orders', '/workspace/stocktaking', '/workspace/reports', '/account/change-password'):
            response = get(path)
            require('spa_' + path, response[0] == 200 and response[2] == index and 'immutable' not in response[1].get('cache-control', ''))
        require('management_denied', get('/actuator/health')[0] == 404)
        require('dotfiles_denied', get('/.env')[0] == 404)
        failure = get('/api/v1/failure')
        require('api_error_not_spa', failure[0] == 503 and 'application/json' in failure[1].get('content-type', '') and failure[1].get('cache-control') == 'no-store')
        proof = {'Authorization': 'Bearer synthetic-proxy-proof', 'X-StockFlow-CSRF': 'synthetic-csrf-proof', 'Cookie': 'synthetic=proof', 'Origin': 'https://localhost:8443', 'Forwarded': 'for=evil', 'X-Forwarded-For': 'untrusted'}
        business = json.loads(get('/api/v1/probe?exact=1', proof)[2])
        require('business_origin_only_exact_match_stripped', business['origin'] is None)
        require('proxy_auth_proofs_and_uri', all(business[k] for k in ('authorizationPreserved', 'csrfPreserved', 'cookiePreserved', 'forwardedAbsent')) and business['uri'] == '/api/v1/probe?exact=1')
        browser = json.loads(get('/api/v1/auth/browser/probe', proof)[2])
        require('browser_origin_preserved', browser['origin'] == 'https://localhost:8443')
        proof['Origin'] = 'https://wrong.invalid'
        require('cross_origin_not_stripped', json.loads(get('/api/v1/probe', proof)[2])['origin'] == proof['Origin'])
        get('/api/v1/drop', method='POST')
        require('no_proxy_write_retry', json.loads(get('/api/v1/drops')[2])['drops'] == 1)
        metrics['static_entry'] = {'path': asset, 'raw_bytes': len(raw), 'gzip_bytes': len(zipped), 'cache_control': headers['cache-control'], 'html_cache_control': index_headers['cache-control']}
        require('readonly_nonroot_files', docker('exec', frontend, 'sh', '-c', 'test "$(id -u)" = 101 && test ! -w /usr/share/nginx/html/index.html && test ! -w /etc/nginx/nginx.conf && test -w /tmp').returncode == 0)
        require('no_node_runtime', docker('exec', frontend, 'sh', '-c', '! command -v node && ! command -v npm').returncode == 0)
        time.sleep(10)
        metrics['idle_samples'] = [json.loads(docker('stats', '--no-stream', '--format', '{{json .}}', frontend).stdout) for _ in range(3)]
        metrics['idle_samples'] = [{k: row[k] for k in ('MemUsage', 'CPUPerc')} for row in metrics['idle_samples']]

        environment = dict(os.environ, STOCKFLOW_CONTAINER_PORT=str(port))
        with (output / 'browser.log').open('wb') as log:
            result = subprocess.run([opts.node, 'node_modules/@playwright/test/cli.js', 'test', '--config', 'playwright.container.config.ts'], cwd='frontend', env=environment, stdout=log, stderr=subprocess.STDOUT, timeout=240)
        require('production_edge_tests', result.returncode == 0)

        with tempfile.TemporaryDirectory(prefix='stockflow-phase132-') as temporary:
            containers.append(contents)
            docker('create', '--name', contents, image)
            archive = str(Path(temporary) / 'rootfs.tar')
            docker('export', '--output', archive, contents)
            with tarfile.open(archive) as tree:
                members = tree.getmembers()
                public = {m.name.removeprefix('usr/share/nginx/html/'): hashlib.sha256(tree.extractfile(m).read()).hexdigest() for m in members if m.isfile() and m.name.startswith('usr/share/nginx/html/')}
                accepted = json.loads(Path('backend/logs/phase1212/release/checksums.json').read_text(encoding='utf-8-sig'))['dist']
                require('all_29_dist_files_match_accepted', public == {e['path'].removeprefix('frontend/dist/'): e['sha256'] for e in accepted})
                metrics['dist_files'] = len(public)
                (output / 'image-dist-hashes.json').write_text(json.dumps(public, indent=2))
                require('no_prohibited_static_files', not any(re.search(r'(?:^|/)(?:\.env|secrets|logs|node_modules|src)(?:/|$)|\.(?:pem|key|log|md|map|dump|env)$', n) for n in public))
        report['verdict'] = 'PASS'
    except Exception as error:
        report['verdict'] = 'FAIL'
        report['error'] = str(error)
        raise
    finally:
        for container in reversed(containers):
            docker('rm', '-f', container, check=False)
        if network_created:
            docker('network', 'rm', network, check=False)
        report['cleanup'] = {'containers_removed': not docker('ps', '-a', '--filter', 'name=' + name, '--format', '{{.Names}}').stdout.strip(), 'network_removed': docker('network', 'inspect', network, check=False).returncode != 0}
        (output / 'runtime-verification.json').write_text(json.dumps(report, indent=2) + '\n')
        print(json.dumps({'verdict': report.get('verdict'), 'checks': len(checks), 'cleanup': report['cleanup']}))


if __name__ == '__main__':
    main()
