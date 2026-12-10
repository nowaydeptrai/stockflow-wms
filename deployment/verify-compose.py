"""Disposable Phase 13.3 verification. Requires an independently provisioned
verification env file and images; never accepts a production/development project.
Run from repository root. Finally removes only this test project's resources.
"""
import argparse
import hashlib
import http.client as http_client
import json
import os
from pathlib import Path
import re
import statistics
import subprocess
import tempfile
import time
import uuid
from preflight import validate


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--env-file', required=True)
    args = parser.parse_args()
    command, environment = validate(args.env_file)
    project = environment['PROD_PROJECT_NAME']
    if not re.fullmatch(r'stockflow-phase133-[a-f0-9]{8,}', project):
        raise SystemExit('Verification refuses non-disposable project names')
    out = Path('backend/logs/phase133')
    out.mkdir(parents=True, exist_ok=True)
    report = {'checks': {}, 'measurements': {}, 'project': project}
    checks, metrics = report['checks'], report['measurements']
    volume = project + '_pgdata'

    def run(arguments, data=None, check=True, extra=None):
        result = subprocess.run(arguments, input=data, env=dict(environment, **(extra or {})),
                                stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=240)
        if check and result.returncode:
            raise RuntimeError('Disposable operation failed; command/output withheld')
        return result

    def compose(*arguments, **kwargs):
        return run(command + list(arguments), **kwargs)

    def require(label, condition):
        checks[label] = bool(condition)
        if not condition:
            raise RuntimeError('Verification failed: ' + label)

    def container(service):
        return compose('ps', '-aq', service).stdout.decode().strip()

    def inspect(service):
        return json.loads(run(['docker', 'inspect', container(service)]).stdout)[0]

    def sql(query, runtime=False, check=True):
        arguments = ['exec', '-T']
        extra = None
        if runtime:
            arguments += ['-e', 'PGPASSWORD']
            extra = {'PGPASSWORD': Path(environment['PROD_DB_RUNTIME_PASSWORD_FILE']).read_text().rstrip('\r\n')}
        arguments += ['postgres', 'psql', '-X', '-qAt', '-v', 'ON_ERROR_STOP=1']
        if runtime:
            arguments += ['-h', '127.0.0.1']
        arguments += ['-U', 'stockflow_runtime' if runtime else 'postgres', '-d', 'stockflow']
        return compose(*arguments, data=query.encode(), extra=extra, check=check)

    def value(query):
        return sql(query).stdout.decode().strip()

    def http(path, method='GET', body=None, headers=None):
        connection = http_client.HTTPConnection('127.0.0.1', int(environment['PROD_HTTP_PORT']), timeout=15)
        connection.request(method, path, body=body, headers=headers or {})
        response = connection.getresponse()
        result = response.status, dict(response.getheaders()), response.read()
        connection.close()
        return result

    def fresh_backend_health(timeout=100):
        start = time.monotonic()
        while time.monotonic() - start < timeout:
            if compose('exec', '-T', 'backend', '/app/healthcheck.sh', check=False).returncode == 0:
                return round(time.monotonic() - start, 3)
            time.sleep(2)
        raise RuntimeError('Backend did not recover')

    def marker():
        return value('SELECT id::text FROM verification.persistence_probe;')

    def memory_bytes(text):
        amount, unit = re.fullmatch(r'([0-9.]+)([A-Za-z]+)', text.strip()).groups()
        return float(amount) * {'B': 1, 'KiB': 1024, 'MiB': 1024**2, 'GiB': 1024**3}[unit]

    try:
        require('fresh_disposable_volume', run(['docker', 'volume', 'inspect', volume], check=False).returncode != 0)
        start = time.monotonic()
        result = compose('up', '-d', '--no-build', '--wait', '--wait-timeout', '180', check=False)
        (out / 'verification-up.log').write_bytes(result.stdout + result.stderr)
        require('clean_compose_up', result.returncode == 0)
        metrics['clean_stack_startup_seconds'] = round(time.monotonic() - start, 3)
        state = {s: inspect(s) for s in ('postgres', 'migrator', 'backend', 'frontend', 'proxy')}
        require('migration_job_completed_zero', state['migrator']['State']['ExitCode'] == 0)
        require('long_running_services_healthy', all(state[s]['State']['Health']['Status'] == 'healthy' for s in ('postgres', 'backend', 'frontend', 'proxy')))
        require('startup_dependency_order', state['postgres']['State']['StartedAt'] < state['migrator']['State']['StartedAt'] < state['migrator']['State']['FinishedAt'] < state['backend']['State']['StartedAt'] < state['frontend']['State']['StartedAt'] < state['proxy']['State']['StartedAt'])
        require('no_backend_database_frontend_ports', all(not state[s]['HostConfig'].get('PortBindings') for s in ('backend', 'postgres', 'frontend', 'migrator')))
        binding = state['proxy']['HostConfig']['PortBindings']['8080/tcp']
        require('only_loopback_entry', len(binding) == 1 and binding[0]['HostIp'] == '127.0.0.1')
        expected = {'postgres': ['database'], 'migrator': ['database'], 'backend': ['application', 'database'], 'frontend': ['web', 'application'], 'proxy': ['edge', 'web']}
        for service, names in expected.items():
            require('networks_' + service, set(state[service]['NetworkSettings']['Networks']) == {project + '_' + n for n in names})
        nets = json.loads(run(['docker', 'network', 'inspect', *[project + '_' + n for n in ('edge', 'web', 'application', 'database')]]).stdout)
        require('private_networks_internal', all(n['Internal'] == (n['Name'] != project + '_edge') for n in nets))
        for service in ('migrator', 'backend', 'frontend', 'proxy'):
            require('readonly_and_caps_' + service, state[service]['HostConfig']['ReadonlyRootfs'] and state[service]['HostConfig']['CapDrop'] == ['ALL'] and 'no-new-privileges:true' in state[service]['HostConfig']['SecurityOpt'])
            require('resource_limits_' + service, state[service]['HostConfig']['Memory'] > 0 and state[service]['HostConfig']['NanoCpus'] > 0)
            require('readonly_secrets_' + service, all(not m['RW'] for m in state[service]['Mounts'] if m['Destination'].startswith('/run/secrets/')))
        require('runtime_restart_policies', all(state[s]['HostConfig']['RestartPolicy']['Name'] == 'unless-stopped' for s in ('postgres', 'backend', 'frontend', 'proxy')) and state['migrator']['HostConfig']['RestartPolicy']['Name'] == 'no')
        require('migrations_42', value('SELECT count(*) FROM flyway_schema_history WHERE success;') == '42')
        metrics['public_tables'] = int(value("SELECT count(*) FROM pg_tables WHERE schemaname='public';"))
        require('application_tables_48', value("SELECT count(*) FROM pg_tables WHERE schemaname='public' AND tablename <> 'flyway_schema_history';") == '48')
        require('runtime_role_limited', value("SELECT NOT rolsuper AND NOT rolcreatedb AND NOT rolcreaterole FROM pg_roles WHERE rolname='stockflow_runtime';") == 't')
        require('runtime_not_owner', value("SELECT NOT pg_has_role('stockflow_runtime','stockflow_owner','MEMBER') AND NOT has_schema_privilege('stockflow_runtime','public','CREATE');") == 't')
        require('schema_objects_owned_by_nologin_role', value("SELECT bool_and(tableowner='stockflow_owner') FROM pg_tables WHERE schemaname='public';") == 't')
        require('flyway_history_protected', value("SELECT has_table_privilege('stockflow_runtime','public.flyway_schema_history','SELECT') AND NOT has_table_privilege('stockflow_runtime','public.flyway_schema_history','INSERT,UPDATE,DELETE');") == 't')
        require('runtime_database_read', sql('SELECT count(*) FROM roles;', runtime=True).returncode == 0)
        require('runtime_ddl_denied', sql('CREATE TABLE public.forbidden_probe(id int);', runtime=True, check=False).returncode != 0)
        require('frontend_backend_dns_and_http', compose('exec', '-T', 'frontend', 'wget', '-q', '-T', '5', '-O', '-', 'http://backend:8080/actuator/health').returncode == 0)
        require('frontend_dns_positive_control', compose('exec', '-T', 'frontend', 'nslookup', 'backend').returncode == 0)
        require('frontend_cannot_reach_database_dns', compose('exec', '-T', 'frontend', 'nslookup', 'postgres', check=False).returncode != 0)
        require('proxy_dns_positive_control', compose('exec', '-T', 'proxy', 'nslookup', 'frontend').returncode == 0)
        require('proxy_cannot_reach_backend_dns', compose('exec', '-T', 'proxy', 'nslookup', 'backend', check=False).returncode != 0)
        require('ingress_static_and_real_api', http('/login')[0] == 200 and http('/api/v1/auth/me')[0] == 401)
        require('management_not_exposed', http('/actuator/health')[0] == 404)
        require('http_browser_auth_rejected', http('/api/v1/auth/browser/csrf', headers={'Origin': 'http://localhost:' + environment['PROD_HTTP_PORT'], 'Sec-Fetch-Site': 'same-origin'})[0] == 403)
        time.sleep(10)
        samples = []
        ids = [container(s) for s in ('postgres', 'backend', 'frontend', 'proxy')]
        mapping = {inspect(s)['Name'].lstrip('/'): s for s in ('postgres', 'backend', 'frontend', 'proxy')}
        for _ in range(3):
            rows = [json.loads(line) for line in run(['docker', 'stats', '--no-stream', '--format', '{{json .}}', *ids]).stdout.decode().splitlines()]
            sample = {mapping[r['Name']]: {'memory_bytes': round(memory_bytes(r['MemUsage'].split('/')[0])), 'cpu_percent': float(r['CPUPerc'].rstrip('%'))} for r in rows}
            sample['total_memory_bytes'] = sum(r['memory_bytes'] for r in sample.values())
            sample['total_cpu_percent'] = sum(r['cpu_percent'] for r in sample.values() if isinstance(r, dict))
            samples.append(sample)
        metrics['idle_stack_samples'] = samples
        timings = {}
        for path in ('/healthz', '/api/v1/auth/me', '/api/v1/auth/login'):
            durations = []
            for _ in range(5):
                start = time.monotonic()
                body = json.dumps({'username': 'nonexistent-compose-probe', 'password': 'synthetic-not-a-real-credential'}) if path.endswith('/login') else None
                response = http(path, 'POST' if body else 'GET', body, {'Content-Type': 'application/json'} if body else None)
                expected_status = 200 if path == '/healthz' else 401
                require('status_' + path, response[0] == expected_status)
                durations.append(round((time.monotonic() - start) * 1000, 3))
            timings[path] = {'status': expected_status, 'samples_ms': durations, 'median_ms': statistics.median(durations), 'max_ms': max(durations)}
        metrics['http_response_times'] = timings
        # Verification schema is outside application tables and accessible only
        # to the disposable PostgreSQL administrator.
        identity = str(uuid.uuid4())
        sql('CREATE SCHEMA verification; CREATE TABLE verification.persistence_probe(id uuid PRIMARY KEY); ' + f"INSERT INTO verification.persistence_probe VALUES ('{identity}');")
        system_id = value('SELECT system_identifier FROM pg_control_system();')
        flyway_hash = value("SELECT md5(string_agg(row_to_json(t)::text,'' ORDER BY installed_rank)) FROM flyway_schema_history t;")
        metrics['database_size_bytes'] = int(value("SELECT pg_database_size('stockflow');"))
        metrics['volume_allocated_kib'] = int(compose('exec', '-T', 'postgres', 'du', '-sk', '/var/lib/postgresql/data').stdout.decode().split()[0])
        # Verify process-failure recovery through the configured restart policy.
        old_restarts = inspect('backend')['RestartCount']
        # Signal the JVM from inside its container. Docker's container-kill API
        # marks an operator stop and intentionally suppresses restart policies.
        compose('exec', '-T', 'backend', 'sh', '-c', 'kill -TERM 1', check=False)
        restart_deadline = time.monotonic() + 30
        while inspect('backend')['RestartCount'] <= old_restarts and time.monotonic() < restart_deadline:
            time.sleep(.2)
        metrics['backend_process_failure_recovery_seconds'] = fresh_backend_health()
        require('backend_auto_restart', inspect('backend')['RestartCount'] > old_restarts)
        require('post_restart_api', http('/api/v1/auth/me')[0] == 401)
        compose('stop', '--timeout', '30', 'postgres')
        require('database_outage_health_failure', compose('exec', '-T', 'backend', '/app/healthcheck.sh', check=False).returncode != 0)
        compose('start', 'postgres')
        metrics['database_failure_recovery_seconds'] = fresh_backend_health()
        require('database_recovery_preserved_marker', marker() == identity)
        # Recreate all containers and refresh static Nginx upstream DNS in order.
        start = time.monotonic()
        compose('up', '-d', '--no-build', '--force-recreate', '--wait', '--wait-timeout', '180')
        metrics['full_recreation_seconds'] = round(time.monotonic() - start, 3)
        require('recreation_persistence', marker() == identity and value('SELECT system_identifier FROM pg_control_system();') == system_id)
        require('recreation_api_dns', http('/api/v1/auth/me')[0] == 401)
        require('migration_rerun_idempotent', value("SELECT md5(string_agg(row_to_json(t)::text,'' ORDER BY installed_rank)) FROM flyway_schema_history t;") == flyway_hash)
        start = time.monotonic()
        compose('stop', '--timeout', '30')
        metrics['graceful_stack_stop_seconds'] = round(time.monotonic() - start, 3)
        require('graceful_backend_stop', inspect('backend')['State']['ExitCode'] in (0, 143) and not inspect('backend')['State']['OOMKilled'] and b'Graceful shutdown complete' in compose('logs', '--no-log-prefix', 'backend').stdout)
        compose('down', '--timeout', '30')
        require('routine_down_keeps_volume', run(['docker', 'volume', 'inspect', volume], check=False).returncode == 0)
        start = time.monotonic()
        compose('up', '-d', '--no-build', '--wait', '--wait-timeout', '180')
        metrics['retained_volume_restart_seconds'] = round(time.monotonic() - start, 3)
        require('down_up_persistence', marker() == identity)
        require('down_up_api', http('/api/v1/auth/me')[0] == 401)
        # Bounded negative preflight cases do not create any Docker resources.
        for key, value_ in [('PROD_BROWSER_ORIGIN', 'http://localhost:8088'), ('PROD_JWT_PRIVATE_KEY_FILE', str(out.resolve() / 'nonexistent.pem')), ('PROD_PROJECT_NAME', 'stockflow-wms')]:
            result = run(['python', 'deployment/preflight.py', '--env-file', str(Path(args.env_file).resolve())], check=False, extra={key: value_})
            require('preflight_rejects_' + key, result.returncode != 0)
        # Disk evidence distinguishes logical image sizes from allocated volume
        # and writable-layer bytes; shared image layers must not be double-counted.
        images = {s: inspect(s)['Config']['Image'] for s in ('postgres', 'migrator', 'backend', 'frontend', 'proxy')}
        sizes = {s: json.loads(run(['docker', 'image', 'inspect', ident]).stdout)[0]['Size'] for s, ident in images.items()}
        metrics['logical_image_bytes_by_service'] = sizes
        metrics['sum_logical_image_bytes_not_deduplicated'] = sum(sizes.values())
        metrics['container_writable_bytes'] = {s: json.loads(run(['docker', 'inspect', '--size', container(s)]).stdout)[0]['SizeRw'] for s in images}
        report['verdict'] = 'PASS'
    except Exception as error:
        report['verdict'] = 'FAIL'
        report['error'] = str(error)
        raise
    finally:
        # Only the validated uniquely named project may be deleted by this test.
        existing = run(['docker', 'volume', 'inspect', volume], check=False)
        if existing.returncode == 0:
            metadata = json.loads(existing.stdout)[0]
            if metadata.get('Labels', {}).get('com.docker.compose.project') != project:
                raise RuntimeError('Disposable volume ownership mismatch; deletion refused')
        compose('down', '--volumes', '--timeout', '30', check=False)
        report['cleanup'] = {'volume_removed': run(['docker', 'volume', 'inspect', volume], check=False).returncode != 0,
                             'containers_removed': not run(['docker', 'ps', '-a', '--filter', 'label=com.docker.compose.project=' + project, '--format', '{{.Names}}']).stdout.strip(),
                             'networks_removed': not run(['docker', 'network', 'ls', '--filter', 'label=com.docker.compose.project=' + project, '--format', '{{.Name}}']).stdout.strip()}
        (out / 'verification.json').write_text(json.dumps(report, indent=2) + '\n')
        print(json.dumps({'verdict': report.get('verdict'), 'checks': len(checks), 'cleanup': report['cleanup']}))


if __name__ == '__main__':
    main()
