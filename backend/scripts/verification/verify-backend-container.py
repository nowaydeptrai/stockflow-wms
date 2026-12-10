"""Phase 13.1 disposable container verification; Python stdlib + Docker only.

Run from the repository root after building stockflow-backend:phase131.
Never connects to development PostgreSQL or reuses owner credentials/keys.
Only sanitized summaries are persisted; temporary secrets stay in Docker resources.
"""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import secrets
import subprocess
import tarfile
import tempfile
import time
import zipfile


def docker(*args, data=None, env=None, check=True):
    result = subprocess.run(
        ['docker', *args], input=data, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, env=env, timeout=300,
    )
    if check and result.returncode:
        # Commands/envs and daemon errors may include sensitive inputs.
        raise RuntimeError('Docker operation failed; command and output withheld')
    return result


def inspect(name):
    return json.loads(docker('inspect', name).stdout)[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--image', default='stockflow-backend:phase131')
    parser.add_argument('--output', default='backend/logs/phase131/runtime-verification.json')
    opts = parser.parse_args()
    out = Path(opts.output).resolve()
    # Evidence must stay under the existing ignored log directory.
    if not out.is_relative_to(Path('backend/logs').resolve()):
        raise SystemExit('Evidence output must be inside backend/logs')
    out.parent.mkdir(parents=True, exist_ok=True)
    prefix = 'stockflow-phase131-' + secrets.token_hex(5)
    network, volume = prefix + '-net', prefix + '-keys'
    db, migration, app = [prefix + suffix for suffix in ('-db', '-migration', '-api')]
    containers = []
    created_network = created_volume = False
    admin_password, migrator_password, runtime_password = [secrets.token_urlsafe(32) for _ in range(3)]
    report = {'phase': '13.1', 'image': opts.image, 'checks': {}, 'measurements': {}}
    checks, metrics = report['checks'], report['measurements']

    def require(name, condition):
        checks[name] = bool(condition)
        if not condition:
            raise RuntimeError('Verification failed: ' + name)

    def run_app(name, overrides=None, secret_mount=True):
        settings = {
            'DB_URL': f'jdbc:postgresql://{db}:5432/stockflow',
            'DB_USERNAME': 'sf_runtime', 'DB_PASSWORD_FILE': '/run/keys/db-password',
            'JWT_PRIVATE_KEY_PATH': '/run/keys/jwt-private.pem',
            'JWT_PUBLIC_KEY_PATH': '/run/keys/jwt-public.pem',
            'JWT_ISSUER': 'urn:stockflow:phase131', 'JWT_AUDIENCE': 'stockflow-phase131',
            'BROWSER_AUTH_ORIGIN': 'https://localhost:8443',
            'SPRING_FLYWAY_ENABLED': 'false',
        }
        settings.update(overrides or {})
        args = ['run', '-d', '--name', name, '--network', network,
                '--read-only', '--tmpfs', '/tmp:rw,noexec,nosuid,size=128m,mode=1777',
                '--cap-drop=ALL', '--security-opt=no-new-privileges:true',
                '--memory=1g', '--cpus=2', '--pids-limit=256']
        if secret_mount:
            args += ['--mount', f'type=volume,src={volume},dst=/run/keys,readonly']
        environment = os.environ.copy()
        for key, value in settings.items():
            if value is not None:
                environment[key] = value
                args += ['--env', key]
        containers.append(name)
        docker(*args, opts.image, env=environment)

    def wait_healthy(name, timeout=150):
        start = time.monotonic()
        while time.monotonic() - start < timeout:
            state = inspect(name)['State']
            if not state['Running']:
                raise RuntimeError('Container exited before readiness; logs withheld')
            if state.get('Health', {}).get('Status') == 'healthy':
                return round(time.monotonic() - start, 3)
            time.sleep(1)
        raise RuntimeError('Container did not become healthy')

    def sql(statement):
        return docker('exec', '-i', db, 'psql', '-X', '-qAt', '-v', 'ON_ERROR_STOP=1',
                      '-U', 'postgres', '-d', 'stockflow', data=statement.encode()).stdout.decode().strip()

    try:
        image = json.loads(docker('image', 'inspect', opts.image).stdout)[0]
        report['image_id'] = image['Id']
        metrics['image_size_bytes'] = image['Size']
        require('image_nonroot_default', image['Config']['User'] == '10001:10001')
        require('image_prod_default', 'SPRING_PROFILES_ACTIVE=prod' in image['Config']['Env'])
        require('image_healthcheck', image['Config']['Healthcheck']['Test'] == ['CMD', '/app/healthcheck.sh'])
        report['engine'] = json.loads(docker('info', '--format', '{{json .}}').stdout)
        # Retain only relevant host resource context, not daemon paths or identity.
        report['engine'] = {k: report['engine'].get(k) for k in ('OSType', 'Architecture', 'NCPU', 'MemTotal')}

        docker('network', 'create', '--internal', network)
        created_network = True
        docker('volume', 'create', volume)
        created_volume = True
        # New keys only, generated in an isolated volume. No owner key is read.
        docker('run', '--rm', '--network', 'none', '--user', '0:0', '--entrypoint', '/bin/sh',
               '--mount', f'type=volume,src={volume},dst=/proof', '-i', opts.image, '-c',
               'umask 077; cat > /proof/db-password; '
               'openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out /proof/jwt-private.pem 2>/dev/null && '
               'openssl pkey -in /proof/jwt-private.pem -pubout -out /proof/jwt-public.pem 2>/dev/null && '
               'openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out /proof/other-private.pem 2>/dev/null && '
               'openssl pkey -in /proof/other-private.pem -pubout -out /proof/other-public.pem 2>/dev/null && '
               'rm /proof/other-private.pem && chown -R 10001:10001 /proof && chmod 0500 /proof && chmod 0400 /proof/*',
               data=runtime_password.encode())
        env = dict(os.environ, POSTGRES_PASSWORD=admin_password)
        containers.append(db)
        docker('run', '-d', '--name', db, '--network', network,
               '--tmpfs', '/var/lib/postgresql/data:rw,nosuid,size=512m',
               '--memory=768m', '--env', 'POSTGRES_PASSWORD', '--env', 'POSTGRES_DB=stockflow',
               'postgres:16', env=env)
        for _ in range(60):
            if docker('exec', db, 'pg_isready', '-U', 'postgres', check=False).returncode == 0:
                break
            time.sleep(1)
        else:
            raise RuntimeError('Disposable PostgreSQL did not start')
        sql(f"CREATE ROLE sf_migrator LOGIN PASSWORD '{migrator_password}'; "
            f"CREATE ROLE sf_runtime LOGIN PASSWORD '{runtime_password}'; "
            'ALTER SCHEMA public OWNER TO sf_migrator; '
            'REVOKE CREATE ON SCHEMA public FROM PUBLIC; '
            'GRANT CONNECT ON DATABASE stockflow TO sf_migrator, sf_runtime;')

        # This is verification setup, not the later production migration-only job.
        run_app(migration, {'DB_USERNAME': 'sf_migrator', 'DB_PASSWORD': migrator_password,
                            'DB_PASSWORD_FILE': None, 'SPRING_FLYWAY_ENABLED': 'true'})
        metrics['fresh_database_migration_health_seconds'] = wait_healthy(migration)
        docker('stop', '--time', '30', migration)
        metrics['migration_stop_exit_code'] = inspect(migration)['State']['ExitCode']
        require('migration_graceful_stop', metrics['migration_stop_exit_code'] in (0, 143) and
                b'Graceful shutdown complete' in docker('logs', migration).stdout)
        sql('GRANT USAGE ON SCHEMA public TO sf_runtime; '
            'GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO sf_runtime; '
            'GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO sf_runtime; '
            'REVOKE ALL ON TABLE flyway_schema_history FROM sf_runtime; '
            'GRANT SELECT ON TABLE flyway_schema_history TO sf_runtime;')
        require('migrations_42', sql('SELECT count(*) FROM flyway_schema_history WHERE success;') == '42')

        start = time.monotonic()
        run_app(app)
        metrics['container_to_healthy_seconds'] = round(time.monotonic() - start + wait_healthy(app), 3)
        logs = docker('logs', app).stdout.decode(errors='replace')
        import re
        started = re.search(r'Started \S+ in ([0-9.]+) seconds', logs)
        metrics['spring_startup_seconds'] = float(started.group(1)) if started else None
        require('runtime_uid', docker('exec', app, 'id', '-u').stdout.strip() == b'10001')
        require('java_pid_one', b'java' in docker('exec', app, 'cat', '/proc/1/comm').stdout)
        require('no_published_ports', not inspect(app)['HostConfig']['PortBindings'] and not inspect(db)['HostConfig']['PortBindings'])
        require('internal_network', json.loads(docker('network', 'inspect', network).stdout)[0]['Internal'])
        require('readonly_secret_mount', all(not m['RW'] for m in inspect(app)['Mounts'] if m['Destination'] == '/run/keys'))
        require('no_extra_caps', inspect(app)['HostConfig']['CapDrop'] == ['ALL'])
        require('no_new_privileges', 'no-new-privileges:true' in inspect(app)['HostConfig']['SecurityOpt'])
        require('readonly_app', docker('exec', app, 'sh', '-c', 'test ! -w /app/app.jar && test ! -w /app/entrypoint.sh && test ! -w /app && test -w /tmp').returncode == 0)
        require('jar_permissions', docker('exec', app, 'stat', '-c', '%u:%g:%a', '/app/app.jar').stdout.strip() == b'0:0:444')
        require('no_build_tools', docker('exec', app, 'sh', '-c', '! command -v mvn && ! command -v javac').returncode == 0)

        # Probe over the internal network only, from the running container.
        def probe(path, headers=(), post=False):
            command = ['exec', app, 'wget', '-S', '-O', '-', '-T', '5']
            for header in headers:
                command += ['--header', header]
            if post:
                # Valid DTO shape lets the request reach the adapter CSRF guard;
                # an empty body is correctly rejected earlier by bean validation.
                command += ['--post-data', '{"username":"synthetic-operator","password":"synthetic-password"}']
            return docker(*command, 'http://127.0.0.1:8080' + path, check=False)

        health = json.loads(probe('/actuator/health').stdout)
        metrics['health_response_fields'] = sorted(health)
        # Boot may include non-sensitive probe-group names in container runtimes.
        require('health_no_component_details', health.get('status') == 'UP' and
                set(health).issubset({'status', 'groups'}))
        for label, path, headers in [
            ('anonymous_me_401', '/api/v1/auth/me', ()),
            ('invalid_bearer_401', '/api/v1/auth/me', ('Authorization: Bearer synthetic-invalid',)),
            ('sensitive_actuator_401', '/actuator/env', ()),
        ]:
            response = probe(path, headers)
            require(label, b'401' in response.stderr and response.returncode != 0)
        response = probe('/api/v1/auth/browser/csrf', ('Origin: https://wrong.invalid', 'Sec-Fetch-Site: same-origin'))
        require('wrong_origin_csrf_403', b'403' in response.stderr)
        response = probe('/api/v1/auth/browser/login', ('Content-Type: application/json', 'Origin: https://localhost:8443', 'Sec-Fetch-Site: same-origin'), True)
        require('missing_csrf_403', b'403' in response.stderr)
        response = probe('/api/v1/auth/browser/csrf', ('Origin: https://localhost:8443', 'Sec-Fetch-Site: same-origin'))
        require('csrf_cookie_security', b'HttpOnly' in response.stderr and b'Secure' in response.stderr and b'SameSite=Strict' in response.stderr and b'no-store' in response.stderr)
        # No credential values or cookie headers are persisted.
        response = None

        sql_env = dict(os.environ, PGPASSWORD=runtime_password)
        denied = docker('exec', '--env', 'PGPASSWORD', db, 'psql', '-h', '127.0.0.1', '-U', 'sf_runtime',
                        '-d', 'stockflow', '-v', 'ON_ERROR_STOP=1', '-c', 'CREATE TABLE public.forbidden_probe(id int)',
                        env=sql_env, check=False)
        require('runtime_database_ddl_denied', denied.returncode != 0)

        # Allow 15 seconds with no traffic before sampling; stats is Docker's
        # cache-adjusted container working set, not JVM heap or a load test.
        time.sleep(15)
        samples = []
        for _ in range(3):
            stat = json.loads(docker('stats', '--no-stream', '--format', '{{json .}}', app).stdout)
            cgroup = docker('exec', app, 'sh', '-c',
                            'if test -r /sys/fs/cgroup/memory.current; then cat /sys/fs/cgroup/memory.current; '
                            'elif test -r /sys/fs/cgroup/memory/memory.usage_in_bytes; then '
                            'cat /sys/fs/cgroup/memory/memory.usage_in_bytes; fi').stdout.decode().strip()
            samples.append({'docker_memory': stat['MemUsage'], 'cpu': stat['CPUPerc'],
                            'cgroup_bytes': int(cgroup) if cgroup else None})
        metrics['idle_samples'] = samples
        metrics['jvm_container_settings'] = docker('exec', app, 'java', '-XX:InitialRAMPercentage=15.0',
                                                  '-XX:MaxRAMPercentage=65.0', '-XshowSettings:vm', '-version').stderr.decode().strip()

        # Inspect the merged runtime filesystem and nested application archive.
        # Export goes to a temporary file and is removed on exit.
        with tempfile.TemporaryDirectory(prefix='stockflow-phase131-') as temporary:
            archive = Path(temporary) / 'rootfs.tar'
            clean = prefix + '-contents'
            containers.append(clean)
            docker('create', '--name', clean, opts.image)
            docker('export', '--output', str(archive), clean)
            with tarfile.open(archive) as tree:
                members = tree.getmembers()
                app_files = sorted(m.name for m in members if m.isfile() and m.name.startswith('app/'))
                require('runtime_app_allowlist', app_files == ['app/app.jar', 'app/entrypoint.sh', 'app/healthcheck.sh'])
                jar = tree.extractfile('app/app.jar').read()
                metrics['jar_sha256'] = hashlib.sha256(jar).hexdigest()
                with zipfile.ZipFile(io.BytesIO(jar)) as bundle:
                    names = bundle.namelist()
                    forbidden = [n for n in names if n.startswith('BOOT-INF/classes/') and
                                 (n.lower().endswith(('.pem', '.key', '.log', '.md', '.dump', '.backup', '.env')) or
                                  '/secrets/' in n.lower() or '/logs/' in n.lower() or '/test-classes/' in n.lower())]
                    require('jar_no_prohibited_files', not forbidden)
                    require('jar_no_test_dependencies', not any(
                        n.startswith('BOOT-INF/lib/') and any(part in n.lower() for part in
                            ('junit', 'mockito', 'testcontainers', 'assertj', 'spring-boot-test'))
                        for n in names))
                    require('jar_migrations_42', len([n for n in names if n.startswith('BOOT-INF/classes/db/migration/V') and n.endswith('.sql')]) == 42)
                    require('jar_no_private_key_or_generated_secrets', not any(
                        b'-----BEGIN PRIVATE KEY-----' in bundle.read(n) or
                        any(value.encode() in bundle.read(n) for value in (admin_password, migrator_password, runtime_password))
                        for n in names if not n.endswith('/') and n.startswith('BOOT-INF/classes/')))
                require('image_config_no_generated_credentials', not any(p in json.dumps(image) for p in (admin_password, migrator_password, runtime_password)))

        # Startup refusal cases are sequential to avoid distorting measurements.
        cases = [
            ('missing_database', {'DB_URL': ''}, True, 78),
            ('missing_key', {}, False, 78),
            ('missing_issuer', {'JWT_ISSUER': ''}, True, 78),
            ('insecure_origin', {'BROWSER_AUTH_ORIGIN': 'http://localhost'}, True, 78),
            ('mixed_profile', {'SPRING_PROFILES_ACTIVE': 'prod,dev'}, True, 78),
            ('mismatched_rsa', {'JWT_PUBLIC_KEY_PATH': '/run/keys/other-public.pem'}, True, None),
            ('wrong_database_password', {'DB_PASSWORD_FILE': None, 'DB_PASSWORD': secrets.token_urlsafe(32)}, True, None),
            ('database_unavailable', {'DB_URL': 'jdbc:postgresql://127.0.0.1:1/stockflow', 'SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT': '1000'}, True, None),
        ]
        for label, overrides, mount, expected in cases:
            name = prefix + '-' + label.replace('_', '-')
            run_app(name, overrides, mount)
            result = docker('wait', name)
            code = int(result.stdout.strip())
            require('fail_closed_' + label, code == expected if expected else code != 0)
            require('never_healthy_' + label, inspect(name)['State'].get('Health', {}).get('Status') != 'healthy')

        stop_start = time.monotonic()
        docker('stop', '--time', '30', app)
        metrics['graceful_stop_seconds'] = round(time.monotonic() - stop_start, 3)
        metrics['graceful_stop_exit_code'] = inspect(app)['State']['ExitCode']
        require('sigterm_no_forced_kill', metrics['graceful_stop_exit_code'] in (0, 143) and not inspect(app)['State']['OOMKilled'])
        stop_logs = docker('logs', app).stdout
        require('spring_graceful_shutdown', b'Graceful shutdown complete' in stop_logs)
        report['verdict'] = 'PASS'
    except Exception as error:
        report['verdict'] = 'FAIL'
        report['error'] = str(error)
        raise
    finally:
        # Exact unique names only; no Compose down, pruning or owner resources.
        for name in reversed(containers):
            docker('rm', '-f', name, check=False)
        if created_volume:
            docker('volume', 'rm', volume, check=False)
        if created_network:
            docker('network', 'rm', network, check=False)
        remaining = docker('ps', '-a', '--filter', 'name=' + prefix, '--format', '{{.Names}}').stdout.strip()
        report['cleanup'] = {
            'containers_removed': not remaining,
            'key_volume_removed': docker('volume', 'inspect', volume, check=False).returncode != 0,
            'network_removed': docker('network', 'inspect', network, check=False).returncode != 0,
        }
        out.write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
        print(json.dumps({'verdict': report.get('verdict'), 'checks': len(checks), 'cleanup': report['cleanup']}))


if __name__ == '__main__':
    main()
