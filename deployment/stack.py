"""Guarded entry point for the separate production Compose file.
Example: python deployment/stack.py --env-file deployment/.env.production.local up -d --no-build --wait
"""
import argparse
import subprocess
from preflight import validate

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--env-file', required=True)
parser.add_argument('--bootstrap', action='store_true', help='Explicit one-time administrator provisioning overlay')
parser.add_argument('compose_arguments', nargs=argparse.REMAINDER)
args = parser.parse_args()
arguments = args.compose_arguments
if not arguments or arguments[0] not in ('config', 'build', 'up', 'down', 'start', 'stop', 'restart', 'ps', 'logs', 'images'):
    raise SystemExit('Choose a supported Compose operation')
if any(a in ('-v', '--volumes', '--rmi', '-p', '--project-name', '-f', '--file', '--env-file', '--project-directory')
       or a.startswith(('--volumes=', '--rmi=', '--project-name=', '--file=', '--env-file=', '--project-directory=')) for a in arguments):
    raise SystemExit('Refused: project/context overrides and destructive cleanup are not routine deployment operations')
try:
    command, environment = validate(args.env_file, runtime_inputs=arguments[0] not in ('down', 'stop', 'ps', 'logs', 'images'))
    if args.bootstrap:
        from secretctl import bootstrap_context
        command, environment = bootstrap_context(command, environment)
except Exception as error:
    raise SystemExit('Preflight refused: ' + str(error))
raise SystemExit(subprocess.run(command + arguments, env=environment).returncode)
