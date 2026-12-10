"""Bounded, redacted publication/history review. No values or decoded JWT claims.
This is not a replacement for a full third-party scanner or missing historical evidence.
"""
import base64
import hashlib
import json
from pathlib import Path
import re
import subprocess

OUT = Path('backend/logs/phase135/secret-scan.json')
MAX_BYTES = 5 * 1024 * 1024
RULES = {
    'private-key-block': re.compile(rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----[\r\n]+[A-Za-z0-9+/=\r\n]{40,}-----END (?:RSA |EC |OPENSSH )?PRIVATE KEY-----'),
    'jwt-literal': re.compile(rb'eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+'),
    'provider-token': re.compile(rb'\b(?:ghp_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{40,}|AKIA[A-Z0-9]{16}|sk-proj-[A-Za-z0-9_-]{32,})\b'),
    'dotenv-password': re.compile(rb'(?m)^(?:DB_PASSWORD|APP_ADMIN_PASSWORD|POSTGRES_PASSWORD)[ \t]*=[ \t]*([^\r\n]+)'),
}


def git(*args):
    return subprocess.check_output(['git', *args])


def findings(data, source, path, oid=None):
    rows = []
    for rule, pattern in RULES.items():
        for match in pattern.finditer(data):
            if rule == 'dotenv-password' and (b'${' in match.group() or match.group(1).strip() in (b'', b'""', b"''")):
                continue
            classification = 'potential exposure; credential validity unverified'
            detail = {}
            if rule == 'jwt-literal':
                try:
                    parts = match.group().split(b'.')
                    decode = lambda value: base64.urlsafe_b64decode(value + b'=' * (-len(value) % 4))
                    header, claims = json.loads(decode(parts[0])), json.loads(decode(parts[1]))
                    detail = {'algorithm': header.get('alg'), 'claim_count': len(claims), 'signature_bytes': len(decode(parts[2]))}
                    if len(decode(parts[2])) < 64:
                        classification = 'synthetic/incomplete JWT signature; not an accepted RS256 credential'
                except Exception:
                    classification = 'malformed JWT-like fixture; not a decoded credential'
            rows.append({'scope': source, 'path': path, 'line': data.count(b'\n', 0, match.start()) + 1,
                         'rule': rule, 'classification': classification, 'blob': oid, **detail})
    return rows


report = {'limits': {'max_text_blob_bytes': MAX_BYTES, 'unreachable_objects_scanned': False}, 'findings': []}
paths = git('ls-files', '-z', '--cached', '--others', '--exclude-standard').decode().split('\0')
work_count = 0
for name in paths:
    if not name:
        continue
    path = Path(name)
    if not path.is_file() or path.stat().st_size > MAX_BYTES:
        continue
    data = path.read_bytes()
    if b'\x00' in data:
        continue
    work_count += 1
    report['findings'] += findings(data, 'publication-working-tree', name)
objects = []
for line in git('rev-list', '--objects', '--all').decode().splitlines():
    oid, _, path = line.partition(' ')
    objects.append((oid, path))
metadata = subprocess.check_output(['git', 'cat-file', '--batch-check=%(objectname) %(objecttype) %(objectsize)'],
                                   input='\n'.join(oid for oid, _ in objects).encode()).decode().splitlines()
blobs = [(oid, path) for (oid, path), meta in zip(objects, metadata)
         if len(meta.split()) == 3 and meta.split()[1] == 'blob' and int(meta.split()[2]) <= MAX_BYTES]
process = subprocess.Popen(['git', 'cat-file', '--batch'], stdin=subprocess.PIPE, stdout=subprocess.PIPE)
history_count = 0
try:
    for oid, path in blobs:
        process.stdin.write((oid + '\n').encode()); process.stdin.flush()
        header = process.stdout.readline().decode().split()
        size = int(header[2]); data = process.stdout.read(size); process.stdout.read(1)
        if b'\x00' not in data:
            history_count += 1
            report['findings'] += findings(data, 'reachable-history', path, oid)
finally:
    process.stdin.close(); process.wait()
blocked = '119c685e4df7080385c41e44f9b5681e31da2d7e'
report.update({'publication_text_files_scanned': work_count, 'reachable_text_blobs_scanned': history_count,
               'reachable_commits': int(git('rev-list', '--count', '--all')),
               'original_blocked_private_history_available': subprocess.run(['git', 'cat-file', '-e', blocked + '^{commit}'], capture_output=True).returncode == 0,
               'original_historical_scanner_report_available': False,
               'original_historical_findings_status': 'Unverified: original rule/path evidence and original private history are unavailable',
               'public_image_fixtures': 'Inherited exact GnuTLS binary/fingerprint classification from Phase 13.1; unchanged images only'})
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps({'publication_files': work_count, 'history_blobs': history_count, 'reachable_commits': report['reachable_commits'],
                  'findings': len(report['findings']), 'values_printed': False}))
