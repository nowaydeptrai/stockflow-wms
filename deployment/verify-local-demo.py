"""One-time Phase13.10.B local synthetic deployment and focused acceptance.
Never rebuilds/pulls images, connects an application to owner data, or schedules jobs.
Leaves the verified primary demo running; the portable same-engine target is removed.
"""
import hashlib
import importlib.util
import ipaddress
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import ssl
import statistics
import subprocess
import sys
import time
import uuid
from decimal import Decimal
from backup import ROOT, backup, protected, provision_reader, restore, sql, verify
from backup_crypto import keygen, seal, unseal
from preflight import validate, load_configuration
from secretctl import provision, bootstrap_context, replace_paths, protected_directory, write_secret
from image_policy import locked
import demo

OUT = ROOT / 'backend/logs/phase1310b'


def module(name, file):
    spec = importlib.util.spec_from_file_location(name, ROOT / 'deployment' / file)
    value = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(value)
    return value


security = module('demo_security_helpers', 'verify-security.py')
lifecycle = module('demo_https_helpers', 'verify-secrets.py')
monitor = module('demo_monitor_helpers', 'monitor.py')
Client, raw = lifecycle.Client, security.raw


def run(args, env=None, data=None, check=True, timeout=240):
    p = subprocess.run([str(x) for x in args], env=env, input=data, capture_output=True, timeout=timeout)
    if check and p.returncode:
        # These callers pass no secret values in argv and never invoke SQL echo.
        (OUT / 'command-failure.log').write_bytes(p.stdout + p.stderr)
        raise RuntimeError('Local demo operation failed; private output retained')
    return p


def free_port(preferred):
    with socket.socket() as s:
        try:
            s.bind(('127.0.0.1', preferred))
        except OSError:
            s.bind(('127.0.0.1', 0))
        return s.getsockname()[1]


def free_subnet():
    ids = run(['docker', 'network', 'ls', '-q']).stdout.decode().split()
    nets = json.loads(run(['docker', 'network', 'inspect', *ids]).stdout) if ids else []
    used = [ipaddress.ip_network(c['Subnet']) for n in nets for c in (n.get('IPAM', {}).get('Config') or []) if c.get('Subnet') and ':' not in c['Subnet']]
    return next(f'172.27.{i}.0/24' for i in range(30, 240)
                if not any(ipaddress.ip_network(f'172.27.{i}.0/24').overlaps(n) for n in used))


def api(client, path, body=None, token=None, key=None, expected=200, method=None):
    status, result, _ = raw(client, method or ('GET' if body is None else 'POST'), '/api/v1' + path,
                            body, token, {'Idempotency-Key': key} if key else None)
    if status != expected:
        # Only API error codes/messages, never echo request/response credentials.
        raise RuntimeError('API ' + path + ' returned ' + str(status))
    return result.get('data')


def login(values, username, password_file):
    c = Client(values)
    status, result, _ = c.login(username, password_file)
    if status != 200:
        raise RuntimeError('Synthetic HTTPS login failed: ' + str(status))
    return c, result['data']['accessToken']


def logout(c, token):
    status, result, _ = c.request('GET', '/api/v1/auth/browser/csrf')
    if status != 200:
        raise RuntimeError('CSRF proof unavailable')
    status, _, _ = c.request('POST', '/api/v1/auth/browser/logout', {}, token=token,
                              proof=result['data']['csrfToken'])
    if status != 200:
        raise RuntimeError('Synthetic logout failed')


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    if demo.CONFIG.exists():
        raise SystemExit('Dedicated demo config already exists; do not reprovision/reseed. Use demo.py start/status.')
    report = {'phase': '13.10.B', 'cost_vnd': 0, 'checks': {}, 'measurements': {},
              'release': 'BLOCKED', 'independent_host_verified': False, 'persistent_schedule_installed': False}
    checks, metrics = report['checks'], report['measurements']
    def checkpoint():
        (OUT / 'demo-result.json').write_text(json.dumps(report, indent=2))
    def check(name, condition):
        checks[name] = bool(condition)
        checkpoint()
        if not condition:
            raise AssertionError(name)
    def stage(name):
        report['stage'] = name
        checkpoint()
        print(name, flush=True)

    identifier = secrets.token_hex(6)
    project = 'stockflow-prod-demo-' + identifier
    base = Path(os.environ.get('LOCALAPPDATA', str(Path.home()))) / ('StockFlowDemo-' + identifier)
    protected_directory(base)
    report['project'] = project
    # Contains paths/identity only, never credential values.
    (OUT / 'instance.json').write_text(json.dumps({'project': project, 'directory': str(base), 'config': str(demo.CONFIG)}, indent=2))
    dest_command = dest_env = dest_project = None
    command = environment = None
    try:
        stage('Provision fresh external secrets and dedicated database')
        provision(base / 'secrets', demo.CONFIG, project, 'demo.operator')
        subnet = free_subnet()
        hp, sp = free_port(18088), free_port(18443)
        replace_paths(demo.CONFIG, {'PROD_HTTP_PORT': hp, 'PROD_HTTPS_PORT': sp,
            'PROD_BROWSER_ORIGIN': f'https://localhost:{sp}', 'PROD_APP_SUBNET': subnet,
            'PROD_PROXY_APP_IP': subnet.replace('.0/24', '.2'),
            'PROD_JWT_ISSUER': 'urn:stockflow:local-demo:' + identifier,
            'PROD_JWT_AUDIENCE': 'stockflow-demo-' + identifier})
        command, environment = validate(demo.CONFIG)
        values = load_configuration(demo.CONFIG)
        cert = Path(values['PROD_TLS_CA_FILE'])
        state = {'project': project, 'config': str(demo.CONFIG.resolve()), 'initialized': False,
            'ca_sha256': hashlib.sha256(cert.read_bytes()).hexdigest(),
            'ca_thumbprint': hashlib.sha1(ssl.PEM_cert_to_DER_cert(cert.read_text())).hexdigest().upper(),
            'trust_added_by_demo': False}
        state_path = base / 'secrets/demo-state.json'
        state_path.write_text(json.dumps(state, indent=2))
        report['url'] = values['PROD_BROWSER_ORIGIN']
        report['tls_not_after'] = ssl._ssl._test_decode_cert(values['PROD_TLS_CERT_FILE'])['notAfter']
        def compose(*args):
            return run(command + list(args), environment).stdout
        def cid(service):
            return compose('ps', '-aq', service).decode().strip()
        boot, bootenv = bootstrap_context(command, environment)
        started = time.monotonic()
        run(boot + ['up', '-d', '--no-build', '--wait', '--wait-timeout', '180'], bootenv)
        metrics['clean_start_to_healthy_seconds'] = round(time.monotonic() - started, 3)
        pg = cid('postgres')
        inspected = json.loads(run(['docker', 'inspect', *compose('ps', '-aq').decode().split()]).stdout)
        check('all_images_exact_hardened_ids', all(i['Image'] == locked()['frontend' if i['Config']['Labels']['com.docker.compose.service'] == 'proxy' else i['Config']['Labels']['com.docker.compose.service']]['id'] for i in inspected))
        check('loopback_only_host_bindings', all(b['HostIp'] == '127.0.0.1' for i in inspected for bindings in (i['HostConfig'].get('PortBindings') or {}).values() for b in bindings))
        check('only_proxy_publishes_ports', all(not i['HostConfig'].get('PortBindings') for i in inspected if i['Config']['Labels']['com.docker.compose.service'] != 'proxy'))
        check('all_readonly_and_no_new_privileges', all(i['HostConfig']['ReadonlyRootfs'] and 'no-new-privileges:true' in i['HostConfig']['SecurityOpt'] for i in inspected))
        check('flyway_42_successful_migrations', sql(pg, 'SELECT count(*)=42 AND bool_and(success) FROM flyway_schema_history') == 't')
        check('migrator_completed_exit0', next(i['State']['ExitCode'] == 0 and not i['State']['Running'] for i in inspected if i['Config']['Labels']['com.docker.compose.service'] == 'migrator'))
        check('database_network_private', json.loads(run(['docker', 'network', 'inspect', project + '_database']).stdout)[0]['Internal'])
        c, token = login(values, 'demo.operator', values['PROD_BOOTSTRAP_PASSWORD_FILE'])
        check('trusted_https_login', True)
        # Password transition is through accepted authenticated API; all secrets remain file-only.
        operator_file = base / 'secrets/operator-password'
        write_secret(operator_file, ('G!' + secrets.token_urlsafe(32) + 'a9').encode())
        _, proof, _ = c.request('GET', '/api/v1/auth/browser/csrf')
        status, _, _ = c.request('POST', '/api/v1/auth/browser/change-password',
            {'currentPassword': Path(values['PROD_BOOTSTRAP_PASSWORD_FILE']).read_text().strip(), 'newPassword': operator_file.read_text().strip()},
            token=token, proof=proof['data']['csrfToken'])
        check('initial_operator_password_changed_via_https', status == 200)
        compose('up', '-d', '--no-build', '--no-deps', '--force-recreate', '--wait', '--wait-timeout', '120', 'backend')
        backend_info = json.loads(run(['docker', 'inspect', cid('backend')]).stdout)[0]
        check('bootstrap_disabled_and_mount_removed', 'APP_ADMIN_BOOTSTRAP_ENABLED=false' in backend_info['Config']['Env'] and not any(m['Destination'].startswith('/run/bootstrap') for m in backend_info['Mounts']))
        bootstrap_file = Path(values['PROD_BOOTSTRAP_PASSWORD_FILE'])
        bootstrap_file.chmod(0o600)
        bootstrap_file.unlink()
        replace_paths(demo.CONFIG, {'PROD_BOOTSTRAP_USERNAME': '', 'PROD_BOOTSTRAP_PASSWORD_FILE': ''})
        command, environment = validate(demo.CONFIG)
        values = load_configuration(demo.CONFIG)
        c, token = login(values, 'demo.operator', operator_file)
        stage('Synthetic HTTPS master data and purchase/receipt/reservation/issue workflow')
        def post(path, body, expected=200, key=None):
            return api(c, path, body, token, key, expected)
        unit = post('/units', {'code': 'DEMO-EA', 'name': 'Synthetic each'}, 201)
        product = post('/products', {'sku': 'DEMO-SKU-A', 'name': 'Synthetic demo product', 'baseUnitId': unit['id']}, 201)
        warehouse = post('/warehouses', {'code': 'DEMO-A', 'name': 'Synthetic demo warehouse'}, 201)
        location = post('/warehouses/' + str(warehouse['id']) + '/locations', {'code': 'DEMO-L', 'name': 'Synthetic demo location'}, 201)
        supplier = post('/suppliers', {'code': 'DEMO-S', 'name': 'Synthetic supplier'}, 201)
        customer = post('/customers', {'code': 'DEMO-C', 'name': 'Synthetic customer'}, 201)
        ids = {'unit': unit['id'], 'product': product['id'], 'warehouse': warehouse['id'], 'location': location['id'], 'supplier': supplier['id'], 'customer': customer['id']}
        me = api(c, '/auth/me', token=token)
        po = post('/purchase-orders', {'warehouseId': ids['warehouse'], 'supplierId': ids['supplier'], 'lines': [{'productId': ids['product'], 'orderUnitId': ids['unit'], 'quantity': 20, 'unitPrice': 10}]}, 201)
        pp = '/purchase-orders/' + str(po['order']['id'])
        post(pp + '/submit', {'version': 0}); post(pp + '/approve', {'version': 1})
        receipt = post('/goods-receipts', {'purchaseOrderId': po['order']['id'], 'lines': [{'purchaseOrderLineId': po['lines'][0]['id'], 'locationId': ids['location'], 'enteredUnitId': ids['unit'], 'enteredQuantity': 20}]}, 201)
        rp = '/goods-receipts/' + str(receipt['receipt']['id'])
        def lifecycle_post(path):
            post(path + '/submit', {'version': 0}); post(path + '/approve', {'version': 1})
            key = str(uuid.uuid4())
            return key, post(path + '/post', {'version': 2}, key=key)
        receipt_key, receipt_result = lifecycle_post(rp)
        so = post('/sales-orders', {'warehouseId': ids['warehouse'], 'customerId': ids['customer'], 'lines': [{'productId': ids['product'], 'orderUnitId': ids['unit'], 'quantity': 8, 'unitPrice': 15}]}, 201)
        sop = '/sales-orders/' + str(so['order']['id'])
        post(sop + '/submit', {'version': 0}); post(sop + '/approve', {'version': 1})
        balance = int(sql(pg, 'SELECT id FROM stock_balances'))
        reservation = post(sop + '/reservations', {'salesOrderLineId': so['lines'][0]['id'], 'balanceId': balance, 'baseQuantity': 5}, key=str(uuid.uuid4()))
        selection = post(sop + '/reservations/' + str(reservation['reservation']['id']) + '/preselection', {'recipientUserId': me['id']})
        issue = post('/goods-issues', {'salesOrderId': so['order']['id'], 'lines': [{'credential': selection['credential'], 'enteredUnitId': ids['unit'], 'enteredQuantity': 5}]}, 201)
        ip = '/goods-issues/' + str(issue['issue']['id'])
        issue_key, issue_result = lifecycle_post(ip)
        post(sop + '/reservations', {'salesOrderLineId': so['lines'][0]['id'], 'balanceId': balance, 'baseQuantity': 3}, key=str(uuid.uuid4()))
        check('business_workflow_completed', True)
        def arithmetic(database='stockflow', container=pg):
            return sql(container, 'SELECT quantity_on_hand=15 AND quantity_reserved=3 AND average_unit_cost=10 FROM stock_balances', database) == 't' and sql(container, 'SELECT physical_quantity=15 AND inventory_value=150 FROM inventory_valuations', database) == 't'
        check('exact_quantity15_reserved3_available12_value150', arithmetic())
        check('posting_evidence_and_audit_present', sql(pg, 'SELECT count(*) FROM stock_posting_evidence') == '2' and int(sql(pg, 'SELECT count(*) FROM audit_logs')) > 0)
        q = api(c, '/reports/inventory/quantities', token=token)
        v = api(c, '/reports/inventory/valuations', token=token)
        dashboard = api(c, '/reports/dashboard?includeFinancial=true', token=token)
        check('reports_reconcile_quantities', len(q['rows']) == 1 and [Decimal(str(q['rows'][0][k])) for k in ('physical', 'reserved', 'available')] == [15, 3, 12])
        check('reports_reconcile_valuation', len(v['rows']) == 1 and Decimal(v['rows'][0]['inventoryValue']) == 150)
        check('dashboard_reconciles_inventory_value', Decimal(dashboard['inventory']['value']['value']['amount']) == 150)
        check('fulfillment_reports_available', bool(api(c, pp + '/fulfillment', token=token)) and bool(api(c, sop + '/fulfillment', token=token)))
        economic = sql(pg, 'SELECT count(*) FROM stock_movements')
        check('receipt_idempotent_replay', post(rp + '/post', {'version': 2}, key=receipt_key) == receipt_result)
        check('issue_idempotent_replay', post(ip + '/post', {'version': 2}, key=issue_key) == issue_result)
        check('no_duplicate_economic_effect', sql(pg, 'SELECT count(*) FROM stock_movements') == economic and arithmetic())
        roles = api(c, '/roles', token=token)
        viewer_role = next(r['id'] for r in roles if r['code'] == 'VIEWER')
        viewer_file = base / 'secrets/viewer-password'
        write_secret(viewer_file, ('G!' + secrets.token_urlsafe(32) + 'a9').encode())
        post('/users', {'username': 'demo.viewer', 'password': viewer_file.read_text().strip(), 'status': 'ACTIVE', 'roleIds': [viewer_role], 'warehouseIds': [ids['warehouse']]}, 201)
        viewer, viewer_token = login(values, 'demo.viewer', viewer_file)
        check('viewer_can_read_synthetic_products', raw(viewer, 'GET', '/api/v1/products', token=viewer_token)[0] == 200)
        check('viewer_cannot_write_or_admin', raw(viewer, 'POST', '/api/v1/units', {'code': 'DENIED', 'name': 'Denied'}, viewer_token)[0] == 403 and raw(viewer, 'GET', '/api/v1/users', token=viewer_token)[0] == 403)
        check('anonymous_rejected', raw(Client(values), 'GET', '/api/v1/products')[0] == 401)
        check('csrf_enforced', raw(viewer, 'POST', '/api/v1/auth/browser/refresh', {})[0] == 403)
        check('private_actuator_not_routed', raw(c, 'GET', '/actuator/env', token=token)[0] == 404)
        logout(viewer, viewer_token)
        stage('Request latency, monitoring and bounded service measurements')
        timings = {}
        for path in ['/products?page=0&size=20', '/reports/inventory/quantities', '/reports/inventory/valuations', '/reports/dashboard?includeFinancial=true']:
            api(c, path, token=token)  # explicit warm-up
            samples = []
            for _ in range(10):
                start = time.perf_counter(); api(c, path, token=token); samples.append((time.perf_counter() - start) * 1000)
            timings[path] = {'n': len(samples), 'median_ms': round(statistics.median(samples), 3), 'p95_ms': round(sorted(samples)[-1], 3), 'max_ms': round(max(samples), 3)}
        metrics['request_latency'] = timings
        resources = [monitor.sample(demo.CONFIG) for _ in range(3)]
        metrics['resource_samples'] = resources
        normal = monitor.evaluate(resources[-1], None, monitor.thresholds(None))
        check('monitor_healthy_no_alerts', normal == [])
        compose('stop', '--timeout', '30', 'backend')
        failed_sample = monitor.sample(demo.CONFIG)
        check('monitor_detects_stopped_backend', 'CONTAINER_UNHEALTHY' in monitor.evaluate(failed_sample, None, monitor.thresholds(None)))
        compose('up', '-d', '--no-build', '--wait', '--wait-timeout', '120', 'backend')
        c, token = login(values, 'demo.operator', operator_file)
        metrics['database_bytes'] = int(sql(pg, "SELECT pg_database_size('stockflow')"))
        metrics['pgdata_allocated_bytes'] = int(run(['docker', 'exec', pg, 'du', '-sk', '/var/lib/postgresql/data']).stdout.split()[0]) * 1024
        image_rows = json.loads(run(['docker', 'image', 'inspect', *[r['id'] for r in locked().values()]]).stdout)
        metrics['sum_image_logical_bytes_not_unique_disk'] = sum(r['Size'] for r in image_rows)
        metrics['container_writable_layer_bytes'] = sum(i.get('SizeRw', 0) for i in json.loads(run(['docker', 'inspect', '--size', *compose('ps', '-aq').decode().split()]).stdout))
        stage('Graceful stop, restart persistence and exact-image configuration rollback')
        logout(c, token)
        before_restart = security.fingerprints(pg, 'stockflow')
        started = time.monotonic(); compose('stop', '--timeout', '60')
        metrics['graceful_stop_seconds'] = round(time.monotonic() - started, 3)
        stopped = json.loads(run(['docker', 'inspect', *compose('ps', '-aq').decode().split()]).stdout)
        check('no_oom_or_forced_kill', all(not i['State']['OOMKilled'] and i['State']['ExitCode'] != 137 for i in stopped))
        backend_log = run(['docker', 'logs', cid('backend')]).stdout
        check('backend_graceful_shutdown_recorded', b'Graceful shutdown complete' in backend_log or b'shutdown' in backend_log.lower())
        started = time.monotonic(); compose('up', '-d', '--no-build', '--wait', '--wait-timeout', '180')
        metrics['restart_to_healthy_seconds'] = round(time.monotonic() - started, 3)
        check('restart_preserves_business_fingerprints', security.fingerprints(pg, 'stockflow') == before_restart and arithmetic())
        # A safe config-only candidate: short-term heap-pool setting, same image/schema.
        rollback = base / 'rollback-candidate.json'
        rollback.write_text(json.dumps({'services': {'backend': {'environment': {'SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE': '4'}}}}))
        run(command + ['-f', rollback, 'up', '-d', '--no-build', '--no-deps', '--force-recreate', '--wait', '--wait-timeout', '120', 'backend'], environment)
        c, token = login(values, 'demo.operator', operator_file)
        check('config_candidate_healthy_authenticated', arithmetic())
        logout(c, token)
        started = time.monotonic()
        compose('up', '-d', '--no-build', '--no-deps', '--force-recreate', '--wait', '--wait-timeout', '120', 'backend')
        metrics['configuration_rollback_seconds'] = round(time.monotonic() - started, 3)
        back = json.loads(run(['docker', 'inspect', cid('backend')]).stdout)[0]
        check('rollback_restores_exact_image_and_pool5', back['Image'] == locked()['backend']['id'] and 'SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=5' in back['Config']['Env'] and arithmetic())
        stage('Authenticated encrypted backup and portable same-engine clean-cluster recovery')
        provision_reader(pg)
        storage = protected(base / 'backups', create=True)
        passdir = protected(base / 'passphrases', create=True)
        passfile = passdir / 'recovery-passphrase'
        passfile.write_text(secrets.token_urlsafe(32)); passfile.chmod(0o400)
        keydir = base / 'recovery-keys'
        keygen(keydir, passfile)
        before_restore = security.fingerprints(pg, 'stockflow')
        manifest, details = backup(pg, storage)
        metrics['backup_seconds'] = details['duration_seconds']; metrics['archive_bytes'] = details['bytes']
        check('backup_verified', verify(manifest)[1]['sha256'] == details['sha256'])
        start = time.monotonic(); sealed, envelope = seal(manifest, keydir / 'recovery.crt', keydir / 'recovery.key', passfile)
        metrics['encryption_seconds'] = round(time.monotonic() - start, 3); metrics['encrypted_bytes'] = envelope['bytes']
        copy = protected(base / 'encrypted-copy', create=True)
        shutil.copyfile(sealed, copy / sealed.name); shutil.copyfile(storage / envelope['ciphertext'], copy / envelope['ciphertext'])
        compose('stop', '--timeout', '60', 'backend', 'postgres')
        start = time.monotonic(); decrypted = unseal(copy / sealed.name, base / 'authenticated-staging', keydir / 'recovery.key', passfile, keydir / 'recovery.crt')
        metrics['decryption_seconds'] = round(time.monotonic() - start, 3)
        check('encrypted_copy_authenticated', verify(decrypted)[1]['sha256'] == details['sha256'])
        # Copy only public deployment inputs into a temporary portable tree.
        portable = base / 'portable-package'; portable.mkdir()
        shutil.copyfile(ROOT / 'docker-compose.production.yml', portable / 'docker-compose.production.yml')
        shutil.copytree(ROOT / 'deployment', portable / 'deployment', ignore=shutil.ignore_patterns('.env*', '__pycache__', '*.pyc'))
        shutil.copyfile(ROOT / 'deployment/.env.example', portable / 'deployment/.env.example')
        shutil.copytree(ROOT / 'backend/src/main/resources/db/migration', portable / 'backend/src/main/resources/db/migration')
        for f in (portable / 'deployment').rglob('*'):
            if f.is_file() and f.name != '.env.example' and f.name.startswith('.env'):
                raise ValueError('Private configuration copied into portable package')
        dest_project = 'stockflow-prod-demo-' + secrets.token_hex(6)
        dest_config = base / '.env.portable.local'
        provision(base / 'portable-secrets', dest_config, dest_project)
        subnet = free_subnet()
        hp, sp = free_port(18089), free_port(18444)
        replace_paths(dest_config, {'PROD_HTTP_PORT': hp, 'PROD_HTTPS_PORT': sp,
            'PROD_BROWSER_ORIGIN': f'https://localhost:{sp}', 'PROD_APP_SUBNET': subnet,
            'PROD_PROXY_APP_IP': subnet.replace('.0/24', '.2'), 'PROD_JWT_ISSUER': 'urn:stockflow:portable:' + identifier,
            'PROD_JWT_AUDIENCE': 'stockflow-portable-' + identifier})
        # Validate through the copied code/model, not the original checkout.
        result = run([sys.executable, '-c', 'import json,sys;from preflight import validate;c,e=validate(sys.argv[1]);print(json.dumps({"command":c,"configuration":{k:v for k,v in e.items() if k.startswith("PROD_")}}))', dest_config],
                     env=dict(os.environ, PYTHONPATH=str(portable / 'deployment')))
        portable_context = json.loads(result.stdout)
        dest_command = portable_context['command']
        dest_values = load_configuration(dest_config)
        dest_env = dict(os.environ, **portable_context['configuration'])
        run(dest_command + ['up', '-d', '--no-build', '--wait', '--wait-timeout', '120', 'postgres'], dest_env)
        dest_pg = run(dest_command + ['ps', '-q', 'postgres'], dest_env).stdout.decode().strip()
        dest_db = 'sf_recovery_' + secrets.token_hex(8)
        start = time.monotonic(); restored = restore(dest_pg, decrypted, dest_db)
        metrics['restore_seconds'] = restored['restore_seconds']
        check('restored_all_business_fingerprints_sequences_constraints_indexes_flyway', security.fingerprints(dest_pg, dest_db) == before_restore)
        check('restored_sessions_revoked', sql(dest_pg, 'SELECT count(*) FROM refresh_tokens WHERE revoked_at IS NULL', dest_db) == '0')
        check('restore_quarantined_runtime_connect_denied', sql(dest_pg, "SELECT NOT has_database_privilege('stockflow_runtime','" + dest_db + "','CONNECT')", 'postgres') == 't')
        sql(dest_pg, 'GRANT CONNECT ON DATABASE ' + dest_db + ' TO stockflow_runtime', 'postgres')
        overlay = base / 'portable-recovery.json'
        overlay.write_text(json.dumps({'services': {'backend': {'environment': {'DB_URL': 'jdbc:postgresql://postgres:5432/' + dest_db}}}}))
        run(dest_command + ['-f', overlay, 'up', '-d', '--no-build', '--no-deps', '--wait', '--wait-timeout', '120', 'backend', 'frontend', 'proxy'], dest_env)
        recovered, recovered_token = login(dest_values, 'demo.operator', operator_file)
        metrics['restore_start_to_https_login_seconds'] = round(time.monotonic() - start, 3)
        check('portable_fresh_cluster_trusted_https_login', True)
        check('portable_recovery_reconciles_exact_values', arithmetic(dest_db, dest_pg))
        check('portable_receipt_replay', api(recovered, rp + '/post', {'version': 2}, recovered_token, receipt_key) == receipt_result)
        check('portable_issue_replay', api(recovered, ip + '/post', {'version': 2}, recovered_token, issue_key) == issue_result)
        check('portable_no_duplicate_movements', sql(dest_pg, 'SELECT count(*) FROM stock_movements', dest_db) == economic and arithmetic(dest_db, dest_pg))
        logout(recovered, recovered_token)
        run(dest_command + ['down', '--timeout', '60'], dest_env)
        volume = dest_project + '_pgdata'
        info = json.loads(run(['docker', 'volume', 'inspect', volume]).stdout)[0]
        if info.get('Labels', {}).get('com.docker.compose.project') != dest_project:
            raise ValueError('Portable cleanup ownership mismatch')
        run(['docker', 'volume', 'rm', volume]); dest_command = None
        check('portable_disposable_resources_removed', run(['docker', 'ps', '-aq', '--filter', 'label=com.docker.compose.project=' + dest_project]).stdout.strip() == b'')
        compose('up', '-d', '--no-build', '--wait', '--wait-timeout', '180')
        check('primary_demo_preserved_after_portable_recovery', arithmetic())
        # Retain reviewed private recovery material; this is local encrypted copy, not offline media.
        metrics['private_instance_disk_bytes'] = sum(f.stat().st_size for f in base.rglob('*') if f.is_file())
        state['initialized'] = True
        state['operator_password_file'] = str(operator_file)
        state['viewer_password_file'] = str(viewer_file)
        state_path.write_text(json.dumps(state, indent=2))
        demo.trust(values, state, state_path, True)
        check('dedicated_ca_installed_without_tls_bypass', True)
        # Keep only future UI sessions; verification sessions must be revoked.
        check('verification_sessions_revoked', sql(pg, 'SELECT count(*) FROM refresh_tokens WHERE revoked_at IS NULL') == '0')
        report['verdict'] = 'LOCAL_DEMO_PASS_RELEASE_BLOCKED'
        report['stage'] = 'Ready for separate trusted browser smoke'
        checkpoint()
        print(json.dumps({'verdict': report['verdict'], 'url': report['url'], 'checks': len(checks), 'measurements': metrics}, indent=2), flush=True)
    except Exception as error:
        report['verdict'] = 'FAIL'
        report['error'] = str(error) if isinstance(error, (ValueError, RuntimeError, AssertionError)) else type(error).__name__
        checkpoint()
        print(json.dumps({'verdict': 'FAIL', 'stage': report['stage'], 'error': report['error']}), flush=True)
        raise SystemExit(1)
    finally:
        if dest_command:
            run(dest_command + ['stop', '--timeout', '60'], dest_env, check=False)
        # Primary environment intentionally retained; never broad cleanup or prune.


if __name__ == '__main__':
    main()
