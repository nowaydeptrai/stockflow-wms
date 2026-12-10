"""Negative secret-contract tests; no application startup or owner changes."""
import json
import os
from pathlib import Path
import secrets
from unittest.mock import patch
import secretctl
from preflight import ROOT, validate, load_configuration
from secretctl import provision, replace_paths

out = ROOT / 'backend/logs/phase135'
folder = out / ('guards-' + secrets.token_hex(5)); folder.mkdir()
config = folder / '.env.verification'
checks = {}


def refused(label, action):
    try:
        action()
    except ValueError:
        checks[label] = True
    else:
        raise RuntimeError('Expected refusal: ' + label)


try:
    provision(folder / 'generation-1', config, 'stockflow-phase135-' + secrets.token_hex(5))
    original = config.read_text()
    directory = folder / 'generation-1'
    for label, key, data in [('empty_file', 'PROD_DB_RUNTIME_PASSWORD_FILE', b''),
            ('default_file', 'PROD_DB_RUNTIME_PASSWORD_FILE', b'changeme-1234567890abcdefghijkLMNOP'),
            ('invalid_pem', 'PROD_JWT_PUBLIC_KEY_FILE', b'invalid-public-key'),
            ('mismatched_pair', 'PROD_JWT_PRIVATE_KEY_FILE', (directory / 'ca.key').read_bytes())]:
        file = directory / (label + '.secret'); file.write_bytes(data); file.chmod(0o444)
        config.write_text(original); replace_paths(config, {key: file.as_posix()})
        refused(label, lambda: validate(config))
    config.write_text(original)
    replace_paths(config, {'PROD_JWT_PRIVATE_KEY_FILE': str(directory / 'missing.pem')})
    refused('missing_key', lambda: validate(config))
    config.write_text(original)
    replace_paths(config, {'PROD_MIGRATOR_EXPECTED_ID': 'sha256:' + '0' * 64})
    refused('unaccepted_migrator', lambda: validate(config))
    config.write_text(original + '\nPROD_DB_PASSWORD=redacted-synthetic-default\n')
    refused('plaintext_environment_key', lambda: load_configuration(config))
    config.write_text(original)
    os.environ['PROD_UNDECLARED_OVERRIDE'] = 'synthetic'
    try:
        refused('undeclared_host_override', lambda: load_configuration(config))
    finally:
        del os.environ['PROD_UNDECLARED_OVERRIDE']
    refused('development_env_rejected', lambda: load_configuration(ROOT / '.env'))
    refused('frontend_env_rejected', lambda: load_configuration(ROOT / 'frontend/.env'))
    refused('provision_overwrite_rejected', lambda: provision(directory, config, 'stockflow-prodlocal'))
    config.write_text(original)
    calls = []
    def interrupted_sql(*args):
        calls.append(True)
        if len(calls) == 2:
            raise ValueError('Injected operator interruption')
    candidate = folder / 'generation-interrupted'
    with patch.object(secretctl, 'validate', return_value=(['docker', 'compose'], {})), patch.object(secretctl, 'run', return_value=b''), patch.object(secretctl, 'sql', side_effect=interrupted_sql):
        refused('interrupted_rotation_stops', lambda: secretctl.rotate(config, 'database', candidate))
    state = json.loads((candidate / 'rotation-state.json').read_text())
    checks['interrupted_candidates_retained'] = all(Path(path).is_file() for path in state['candidate_paths'].values())
    checks['interrupted_completed_role_recorded'] = state['applied_roles'] == ['postgres']
    checks['interrupted_config_not_activated'] = config.read_text() == original
    assert all(checks.values())
finally:
    for directory in folder.glob('generation-*'):
      if directory.exists() and directory.resolve().is_relative_to(out.resolve()):
        for file in directory.iterdir():
            if file.is_file() and not file.is_symlink():
                file.chmod(0o600); file.unlink()
        directory.rmdir()
    (out / 'guard-result.json').write_text(json.dumps(checks, indent=2))
print(json.dumps(checks))
