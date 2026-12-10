"""Read-only current owner baseline, accepted artifacts and image preservation."""
import hashlib
import json
from pathlib import Path
import subprocess
from secretctl import ROOT, run

out = ROOT / 'backend/logs/phase135'
query = (ROOT / 'backend/logs/phase133/fingerprint-query.sql').read_bytes()
data = run(['docker', 'exec', '-i', 'stockflow-db', 'sh', '-c', 'exec psql -X -q -t -A -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'], data=query)
rows = [line.strip() for line in data.decode().splitlines() if '|' in line]
(out / 'owner-after.txt').write_text('\n'.join(rows) + '\n')
baseline = (out / 'owner-before.txt').read_text().splitlines()
anchor = (ROOT / 'backend/logs/phase134/owner-after.txt').read_text().splitlines()
report = {'current_fingerprints': len(rows), 'current_owner_baseline_unchanged': rows == baseline == anchor,
          'audit_scope': 'established AUTH_% audit exclusion; all other table rows included'}
previous = json.loads((out / 'preserved-before.json').read_text())
intentional = {'backend/.dockerignore', 'frontend/.dockerignore'}
report['protected_files_checked'] = len(previous) - 1 - len(intentional)
report['protected_files_unchanged'] = all(hashlib.sha256((ROOT / name).read_bytes()).hexdigest() == digest for name, digest in previous.items() if name != '_images' and name not in intentional)
report['accepted_images_unchanged'] = all(json.loads(run(['docker', 'image', 'inspect', tag]))[0]['Id'] == identifier for tag, identifier in previous['_images'].items())
sources = json.loads((ROOT / 'backend/logs/phase1212/backend-source-after.json').read_text())
report['backend_source_entries'] = len(sources)
report['backend_sources_unchanged'] = all(hashlib.sha256((ROOT / item['path']).read_bytes()).hexdigest() == item['sha256'] for item in sources)
inventory = json.loads((ROOT / 'backend/logs/phase1212/release/checksums.json').read_text())
entries = [item for values in inventory.values() if isinstance(values, list) for item in values if isinstance(item, dict) and 'path' in item and 'sha256' in item]
report['release_inventory_entries'] = len(entries)
report['release_inventory_unchanged'] = all(hashlib.sha256((ROOT / item['path']).read_bytes()).hexdigest() == item['sha256'] for item in entries)
report['head_unchanged'] = run(['git', 'rev-parse', 'HEAD']).decode().strip() == '1f2aadee39918a4ca1543678ef86a7e23ce528ef'
report['disposable_containers_removed'] = not run(['docker', 'ps', '-aq', '--filter', 'name=stockflow-phase135-']).strip()
report['disposable_volumes_removed'] = not run(['docker', 'volume', 'ls', '-q', '--filter', 'name=stockflow-phase135-']).strip()
report['intentional_context_filter_changes'] = sorted(intentional)
(out / 'preservation-result.json').write_text(json.dumps(report, indent=2))
assert len(rows) == 47 and all(value for key, value in report.items() if isinstance(value, bool))
print(json.dumps(report, indent=2))
