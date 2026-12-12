"""Local synthetic demo launcher. Never builds, pulls, bootstraps or deletes data.
The one-time verify-local-demo.py provisions the dedicated configuration first.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
from preflight import ROOT, validate, load_configuration

CONFIG = ROOT / 'deployment/.env.demo.local'


def run(args, *, env=None, data=None):
    p = subprocess.run([str(a) for a in args], input=data, env=env,
                       capture_output=True, timeout=240)
    if p.returncode:
        raise RuntimeError('Demo operation failed; private subprocess output withheld')
    return p.stdout


def selected(config=CONFIG, runtime=True):
    values = load_configuration(config)
    if not re.fullmatch(r'stockflow-prod-demo-[a-f0-9]{12}', values['PROD_PROJECT_NAME']):
        raise ValueError('Only the dedicated synthetic demo project is accepted')
    folder = Path(values['PROD_TLS_CA_FILE']).resolve().parent
    state_path = folder / 'demo-state.json'
    state = json.loads(state_path.read_text())
    if state['project'] != values['PROD_PROJECT_NAME'] or state['config'] != str(Path(config).resolve()):
        raise ValueError('Demo configuration identity mismatch')
    if hashlib.sha256(Path(values['PROD_TLS_CA_FILE']).read_bytes()).hexdigest() != state['ca_sha256']:
        raise ValueError('Demo CA identity mismatch')
    command, env = validate(config, runtime_inputs=runtime)
    return values, state, state_path, command, env


def trust(values, state, path, install):
    mode = state.get('trust_mode', 'current-user-root')
    if mode == 'application-files':
        # Owner selected file-scoped CA trust. Never touch either Windows store.
        return
    if mode != 'current-user-root':
        raise ValueError('Unknown demo trust mode')
    if os.name != 'nt':
        if install:
            raise ValueError('Install the dedicated CA through the documented platform trust process first')
        return
    # Read only the generated certificate. No secret value or shell interpolation.
    cert = str(Path(values['PROD_TLS_CA_FILE']).resolve()).replace("'", "''")
    thumb = state['ca_thumbprint']
    if not re.fullmatch('[A-F0-9]{40}', thumb):
        raise ValueError('Invalid exact CA thumbprint')
    script = "$ErrorActionPreference='Stop'; $certPath='" + cert + "'; $expected='" + thumb + "'; "
    script += "$c=[System.Security.Cryptography.X509Certificates.X509Certificate2]::new($certPath); if($c.Thumbprint -ne $expected){throw 'CA mismatch'}; "
    script += "$existing=Test-Path ('Cert:\\CurrentUser\\Root\\'+$expected); "
    if install:
        script += "if($existing){'existing'}else{'missing'}"
        result = run(['powershell', '-NoProfile', '-NonInteractive', '-Command', script]).decode().strip()
        if result == 'missing':
            # Same exact CurrentUser-only mechanism accepted in Phase13.4.
            run(['certutil', '-user', '-addstore', '-f', 'Root', str(Path(values['PROD_TLS_CA_FILE']).resolve())])
            state['trust_added_by_demo'] = True
    elif state.get('trust_added_by_demo'):
        run(['certutil', '-user', '-delstore', 'Root', thumb])
        state['trust_added_by_demo'] = False
    path.write_text(json.dumps(state, indent=2))


def operate(action, config=CONFIG):
    values, state, path, command, env = selected(config, runtime=action == 'start')
    if action == 'start':
        if not state.get('initialized'):
            raise ValueError('One-time demo verification/provisioning must complete before normal startup')
        trust(values, state, path, True)
        try:
            run(command + ['up', '-d', '--no-build', '--wait', '--wait-timeout', '180'], env=env)
        except Exception:
            trust(values, state, path, False)
            raise
        print('Local synthetic demo: ' + values['PROD_BROWSER_ORIGIN'])
    elif action == 'stop':
        run(command + ['stop', '--timeout', '60'], env=env)
        trust(values, state, path, False)
        print('Demo stopped; data/secrets retained; ' + ('application CA trust files retained; Windows stores unchanged'
              if state.get('trust_mode') == 'application-files' else 'demo-owned CA trust removed'))
    else:
        print(run(command + ['ps'], env=env).decode().strip())
        if state.get('initialized'):
            print('Local synthetic demo: ' + values['PROD_BROWSER_ORIGIN'])
            print('Viewer: demo.viewer; read its password privately from ' + state['viewer_password_file'])


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('action', choices=['start', 'stop', 'status'])
    p.add_argument('--env-file', default=str(CONFIG))
    args = p.parse_args()
    try:
        operate(args.action, args.env_file)
    except Exception as error:
        raise SystemExit('Demo refused/failed: ' + str(error))
