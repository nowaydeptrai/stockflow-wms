"""Target only changed context filters; reuse accepted application layer scans."""
import json
from pathlib import Path
import secrets
import tempfile
from secretctl import run, ROOT

report = {}
for component, prefix, image in [('backend', 'src/main/resources', 'stockflow-backend:phase131'), ('frontend', 'public', 'stockflow-frontend:phase132')]:
    with tempfile.TemporaryDirectory(prefix='stockflow-phase135-context-') as temporary:
        folder = Path(temporary)
        (folder / '.dockerignore').write_bytes((ROOT / component / '.dockerignore').read_bytes())
        (folder / 'Dockerfile').write_text('FROM ' + image + '\nCOPY . /proof/\nENTRYPOINT ["sh","-c","find /proof -type f | sort"]\n')
        allowed = prefix + '/allowed.properties'
        forbidden = [prefix + '/' + name for name in ('private.env', 'private.env.local', 'token.secret', 'deploy.credentials', 'database.pgpass', 'key.keystore', 'secret-manifest.json', '.env', 'jwt.pem', 'tls.key', 'task13.md', 'trace.log')]
        for name in [allowed, *forbidden]:
            file = folder / name; file.parent.mkdir(parents=True, exist_ok=True); file.write_text('synthetic-canary')
        tag = 'stockflow-phase135-context-' + secrets.token_hex(5)
        try:
            run(['docker', 'build', '--pull=false', '-t', tag, str(folder)])
            paths = run(['docker', 'run', '--rm', '--network', 'none', tag]).decode().splitlines()
            assert paths == sorted(['/proof/Dockerfile', '/proof/.dockerignore', '/proof/' + allowed])
            report[component] = {'allowlist_exact': True, 'excluded_canaries': len(forbidden), 'application_rebuilt': False}
        finally:
            run(['docker', 'image', 'rm', tag])
(ROOT / 'backend/logs/phase135/context-result.json').write_text(json.dumps(report, indent=2))
print(json.dumps(report))
