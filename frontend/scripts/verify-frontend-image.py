"""Synthetic context exclusion checks and all-layer frontend content inspection.
Run from repository root after building stockflow-frontend:phase132.
"""
import hashlib
import argparse
import json
from pathlib import Path
import re
import secrets
import subprocess
import tarfile
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--image', default='stockflow-frontend:phase132')
parser.add_argument('--output', type=Path, default=Path('backend/logs/phase132/image-verification.json'))
parser.add_argument('--keep-test-image', action='store_true')
args = parser.parse_args()
IMAGE = args.image
OUTPUT = args.output


def docker(*args):
    result = subprocess.run(['docker', *args], stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=300)
    if result.returncode:
        raise RuntimeError('Docker content check failed; output withheld')
    return result.stdout


report = {'image_id': json.loads(docker('image', 'inspect', IMAGE))[0]['Id']}
with tempfile.TemporaryDirectory(prefix='stockflow-phase132-context-') as temporary:
    root = Path(temporary)
    (root / '.dockerignore').write_bytes(Path('frontend/.dockerignore').read_bytes())
    (root / 'Dockerfile').write_text('FROM ' + IMAGE + '\nCOPY . /proof/\nENTRYPOINT ["sh","-c","find /proof -type f | sort"]\n')
    allowed = ['Dockerfile.production', 'package.json', 'package-lock.json', 'pnpm-lock.yaml', 'pnpm-workspace.yaml',
               'docker/install-pnpm.cjs', 'docker/pnpm-toolchain.json', 'index.html', 'vite.config.ts',
               'vitest.config.ts', 'playwright.config.ts', 'tsconfig.json', 'tsconfig.app.json',
               'tsconfig.node.json', 'nginx.conf', 'src/main.tsx', 'public/allowed.svg', 'docker/nginx.production.conf']
    forbidden = ['.env', '.env.production', '.npmrc', 'credentials.pem', 'secrets/jwt-private.pem',
                 'logs/proof.log', 'task13.md', 'scripts/private.mjs', 'container-tests/private.spec.ts',
                 'e2e/private.spec.ts', 'node_modules/private.js', 'dist/private.js', 'public/private.env',
                 'public/.env.local', 'public/task13.md', 'public/backup.sql', 'public/secrets/hidden.json',
                 'src/keys/private.key', 'src/module.test.ts', 'public/data.dump', 'public/proof.zip',
                 'public/private.yaml', 'public/private.yml', 'public/pnpm-lock.yaml',
                 'public/logs/trace.log', 'docker/.env', '.git/config']
    for name in allowed + forbidden:
        target = root / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text('synthetic-exclusion-canary' if name in forbidden else 'allowed')
    tag = 'stockflow-frontend:phase132-context-' + secrets.token_hex(4)
    try:
        docker('build', '--tag', tag, str(root))
        actual = docker('run', '--rm', '--network', 'none', tag).decode().splitlines()
        assert actual == sorted('/proof/' + name for name in ['Dockerfile', '.dockerignore', *allowed]), 'Context allowlist mismatch'
        report['excluded_canary_paths'] = len(forbidden)
        report['context_allowlist_exact'] = True
    finally:
        if not args.keep_test_image:
            docker('image', 'rm', tag)

with tempfile.TemporaryDirectory(prefix='stockflow-phase132-layers-') as temporary:
    archive = Path(temporary) / 'image.tar'
    docker('image', 'save', '--output', str(archive), IMAGE)
    count = 0
    private_files, forbidden_files = [], []
    public_fixtures = []
    with tarfile.open(archive) as outer:
        manifest = json.load(outer.extractfile('manifest.json'))[0]
        for layer_name in manifest['Layers']:
            count += 1
            with tarfile.open(fileobj=outer.extractfile(layer_name)) as layer:
                for item in layer:
                    if not item.isfile():
                        continue
                    name = item.name
                    data = layer.extractfile(item).read()
                    if re.search(rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----[\r\n]+[A-Za-z0-9+/=\r\n]{40,}-----END (?:RSA |EC |OPENSSH )?PRIVATE KEY-----', data):
                        # Reuse the exact Phase 13.1 binary classification only.
                        if name == 'usr/lib/libgnutls.so.30.43.0' and hashlib.sha256(data).hexdigest() == '4dcb228b35420782a16bc520e9f006436d370dabf7578506973b5a6823a6c6db':
                            public_fixtures.append(name)
                        else:
                            private_files.append(name)
                    if name.startswith(('build/', 'root/.npm/', 'app/', 'usr/local/bin/node', 'usr/bin/node',
                                        'opt/pnpm', 'root/.local/share/pnpm/', 'usr/local/bin/pnpm')) or (
                        name.startswith('usr/share/nginx/html/') and re.search(r'(?:^|/)(?:\.env|secrets|logs|node_modules|src)(?:/|$)|\.(?:pem|key|log|md|map|dump|env|yaml|yml)$', name)):
                        forbidden_files.append(name)
    report.update({'runtime_layers': count, 'unexpected_private_key_files': private_files,
                   'known_public_fixture_libraries': public_fixtures, 'forbidden_build_or_static_files': forbidden_files})
    report['verdict'] = 'PASS' if not private_files and not forbidden_files else 'FAIL'
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_text(json.dumps(report, indent=2) + '\n')
    assert report['verdict'] == 'PASS', 'Runtime layer content violation; values withheld'
print(json.dumps(report))
