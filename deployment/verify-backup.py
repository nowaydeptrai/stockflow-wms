"""Phase 13.6 focused recovery drill; only synthetic production Compose data.
Reuses accepted images, TLS client, secret provisioner and preservation anchors.
"""
import hashlib
import importlib.util
import ipaddress
import json
from pathlib import Path
import secrets
import subprocess
import time
import traceback
from backup import ROOT, PG, backup, guard, protected, provision_reader, restore, retain, sql, verify, run
from preflight import validate, load_configuration
from secretctl import provision, bootstrap_context, replace_paths

spec = importlib.util.spec_from_file_location('lifecycle', ROOT / 'deployment/verify-secrets.py')
client_module = importlib.util.module_from_spec(spec); spec.loader.exec_module(client_module)
Client, port = client_module.Client, client_module.port
OUT = ROOT / 'backend/logs/phase136'


def owner():
    query = (ROOT / 'backend/logs/phase133/fingerprint-query.sql').read_bytes()
    return run(['docker', 'exec', '-i', 'stockflow-db', 'sh', '-c',
                'exec psql -X -qAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'], query).decode().strip()


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    unique = secrets.token_hex(6)
    # The existing provisioner deliberately restricts disposable paths/project
    # names. Retain that contract rather than widening production secret policy.
    folder = ROOT / 'backend/logs/phase135' / ('recovery-' + unique); folder.mkdir()
    config = folder / '.env.verification'
    project = 'stockflow-phase135-' + unique
    storage = OUT / ('archives-' + unique)
    report = {'checks': {}, 'measurements': {}, 'cost_vnd': 0}
    command = environment = None
    before = owner(); (OUT / 'owner-before.txt').write_text(before)
    anchors = (ROOT / 'backend/logs/phase135/owner-after.txt').read_text().strip()
    preserved = json.loads((ROOT / 'backend/logs/phase135/preserved-before.json').read_text())
    protected_hashes = {name: hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in preserved if name != '_images'}
    stores_before=client_module.stores()

    def check(name, value):
        report['checks'][name] = bool(value)
        if not value: raise AssertionError(name)

    def rejected(name, operation):
        try: operation()
        except (ValueError, RuntimeError, FileNotFoundError): check(name, True)
        else: check(name, False)

    def compose(*args):
        p = subprocess.run(command + list(args), env=environment, capture_output=True, timeout=240)
        if p.returncode: raise RuntimeError('Disposable Compose operation failed')
        return p.stdout

    def call(client, path, body=None, token=None, key=None, expected=200):
        # Client supports standard headers; add an idempotency header for posts.
        if key:
            original = client.context
            import http.client
            import socket
            conn = http.client.HTTPSConnection('localhost', int(client.values['PROD_HTTPS_PORT']), context=original, timeout=20)
            conn._create_connection = lambda address, timeout, source_address: socket.create_connection(('127.0.0.1', address[1]), timeout)
            conn.request('POST', '/api/v1'+path, json.dumps(body), {'Authorization':'Bearer '+token,'Content-Type':'application/json','Idempotency-Key':key,'Origin':client.values['PROD_BROWSER_ORIGIN']})
            response=conn.getresponse(); status=response.status; raw=response.read(); conn.close(); result=json.loads(raw)
        else:
            status,result,_=client.request('GET' if body is None else 'POST','/api/v1'+path,body,token=token)
        if status != expected: raise RuntimeError('API check '+path+' status '+str(status))
        return result.get('data')

    def snapshot(database):
        tables = sql(pg, "SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename", database).splitlines()
        hashes = {}
        for table in tables:
            if table in ('users','refresh_tokens'): continue  # intentional session invalidation
            value=sql(pg, f'SELECT md5(coalesce(string_agg(row_to_json(t)::text,chr(10) ORDER BY row_to_json(t)::text),\'\')) FROM public."{table}" t',database)
            hashes[table]=value
        hashes['_sequences']=sql(pg,"SELECT schemaname,sequencename,last_value FROM pg_sequences WHERE schemaname='public' ORDER BY sequencename",database)
        hashes['_user_facts']=sql(pg,"SELECT md5(string_agg((to_jsonb(t)-'security_version')::text,chr(10) ORDER BY id)) FROM users t",database)
        hashes['_refresh_history']=sql(pg,"SELECT md5(string_agg((to_jsonb(t)-'revoked_at')::text,chr(10) ORDER BY id)) FROM refresh_tokens t",database)
        # PostgreSQL reparses CHECK expressions during pg_restore (array casts
        # and nested ANDs deparse differently). Reparse both through temporary
        # views, then compare canonical SQL and all constraint enforcement flags.
        hashes['_constraints']=sql(pg,"""CREATE TEMP TABLE canonical_checks(name text, definition text);
          DO $$ DECLARE c record; BEGIN
            FOR c IN SELECT * FROM pg_constraint WHERE connamespace='public'::regnamespace AND contype='c' LOOP
              EXECUTE format('CREATE TEMP VIEW check_probe AS SELECT %s AS ok FROM %s',pg_get_expr(c.conbin,c.conrelid),c.conrelid::regclass);
              INSERT INTO canonical_checks VALUES(c.conname,pg_get_viewdef('check_probe'::regclass));
              DROP VIEW check_probe;
            END LOOP;
          END $$;
          SELECT c.conname,c.contype,c.convalidated,c.condeferrable,c.condeferred,
            CASE WHEN c.contype='c' THEN v.definition ELSE pg_get_constraintdef(c.oid) END
          FROM pg_constraint c LEFT JOIN canonical_checks v ON v.name=c.conname
          WHERE c.connamespace='public'::regnamespace ORDER BY c.conname;
        """,database)
        hashes['_indexes']=sql(pg,"SELECT indexname,indexdef FROM pg_indexes WHERE schemaname='public' ORDER BY indexname",database)
        return hashes

    try:
        check('owner_47_anchor_before',len(before.splitlines())==47 and before==anchors)
        provision(folder/'generation-1',config,project,'recovery.admin')
        nets=run(['docker','network','ls','-q']).decode().split()
        used=json.loads(run(['docker','network','inspect',*nets])) if nets else []
        subnet=next(f'172.29.{i}.0/24' for i in range(30,240) if not any(ipaddress.ip_network(f'172.29.{i}.0/24').overlaps(ipaddress.ip_network(c['Subnet'])) for n in used for c in (n.get('IPAM',{}).get('Config') or []) if c.get('Subnet') and ':' not in c['Subnet']))
        hp,sp=port(),port()
        replace_paths(config,{'PROD_HTTP_PORT':hp,'PROD_HTTPS_PORT':sp,'PROD_BROWSER_ORIGIN':f'https://localhost:{sp}','PROD_APP_SUBNET':subnet,'PROD_PROXY_APP_IP':subnet.replace('.0/24','.2'),'PROD_JWT_ISSUER':'urn:stockflow:recovery','PROD_JWT_AUDIENCE':'stockflow-recovery'})
        command,environment=validate(config); values=load_configuration(config)
        boot,bootenv=bootstrap_context(command,environment)
        p=subprocess.run(boot+['up','-d','--no-build','--wait','--wait-timeout','180'],env=bootenv,capture_output=True,timeout=240)
        check('accepted_images_stack_healthy',p.returncode==0)
        pg=compose('ps','-q','postgres').decode().strip()
        sql(pg,"""BEGIN;
          SET ROLE stockflow_owner;
          INSERT INTO units(code,name) VALUES ('DR-EA','Each');
          INSERT INTO products(sku,name,base_unit_id) SELECT 'DR-P','Recovery product',id FROM units WHERE code='DR-EA';
          INSERT INTO warehouses(code,name) VALUES ('DR-W','Recovery warehouse');
          INSERT INTO locations(warehouse_id,code,name) SELECT id,'DR-L','Recovery location' FROM warehouses WHERE code='DR-W';
          INSERT INTO suppliers(code,name) VALUES ('DR-S','Recovery supplier');
          INSERT INTO customers(code,name) VALUES ('DR-C','Recovery customer');
          COMMIT;""")
        ids=json.loads(sql(pg,"SELECT json_build_object('unit',(SELECT id FROM units),'product',(SELECT id FROM products),'warehouse',(SELECT id FROM warehouses),'location',(SELECT id FROM locations),'supplier',(SELECT id FROM suppliers),'customer',(SELECT id FROM customers))"))
        c=Client(values); status,body,_=c.login('recovery.admin',values['PROD_BOOTSTRAP_PASSWORD_FILE']); check('source_https_auth',status==200)
        token=body['data']['accessToken']
        me=call(c,'/auth/me',token=token)
        def post(path,body,expected=200,key=None): return call(c,path,body,token,key,expected)
        po=post('/purchase-orders',{'warehouseId':ids['warehouse'],'supplierId':ids['supplier'],'lines':[{'productId':ids['product'],'orderUnitId':ids['unit'],'quantity':20,'unitPrice':10}]},201)
        pp='/purchase-orders/'+str(po['order']['id'])
        post(pp+'/submit',{'version':0}); post(pp+'/approve',{'version':1})
        receipt=post('/goods-receipts',{'purchaseOrderId':po['order']['id'],'lines':[{'purchaseOrderLineId':po['lines'][0]['id'],'locationId':ids['location'],'enteredUnitId':ids['unit'],'enteredQuantity':20}]},201)
        rp='/goods-receipts/'+str(receipt['receipt']['id'])
        def lifecycle(path):
            post(path+'/submit',{'version':0}); post(path+'/approve',{'version':1})
            key=secrets.token_hex(16)
            # UUID header required by economic posting.
            import uuid
            key=str(uuid.UUID(key)); result=post(path+'/post',{'version':2},key=key)
            return key,result
        receipt_key,receipt_result=lifecycle(rp)
        so=post('/sales-orders',{'warehouseId':ids['warehouse'],'customerId':ids['customer'],'lines':[{'productId':ids['product'],'orderUnitId':ids['unit'],'quantity':8,'unitPrice':15}]},201)
        sop='/sales-orders/'+str(so['order']['id'])
        post(sop+'/submit',{'version':0});post(sop+'/approve',{'version':1})
        balance=int(sql(pg,'SELECT id FROM stock_balances'))
        import uuid
        reservation=post(sop+'/reservations',{'salesOrderLineId':so['lines'][0]['id'],'balanceId':balance,'baseQuantity':5},key=str(uuid.uuid4()))
        selection=post(sop+'/reservations/'+str(reservation['reservation']['id'])+'/preselection',{'recipientUserId':me['id']})
        issue=post('/goods-issues',{'salesOrderId':so['order']['id'],'lines':[{'credential':selection['credential'],'enteredUnitId':ids['unit'],'enteredQuantity':5}]},201)
        ip='/goods-issues/'+str(issue['issue']['id']); issue_key,issue_result=lifecycle(ip)
        post(sop+'/reservations',{'salesOrderLineId':so['lines'][0]['id'],'balanceId':balance,'baseQuantity':3},key=str(uuid.uuid4()))
        purchase_view=call(c,pp+'/fulfillment',token=token);sales_view=call(c,sop+'/fulfillment',token=token)
        def arithmetic(db):
            return sql(pg,"SELECT quantity_on_hand::text||'|'||quantity_reserved::text||'|'||average_unit_cost::text FROM stock_balances",db),sql(pg,"SELECT physical_quantity::text||'|'||inventory_value::text FROM inventory_valuations",db)
        arithmetic_before=arithmetic('stockflow')
        check('independent_quantity_reserved_cost',arithmetic_before[0]=='15.000000|3.000000|10.000000')
        check('independent_valuation',arithmetic_before[1]=='15.000000|150.000000000000')
        check('posting_evidence_and_audit_exist',sql(pg,'SELECT count(*) FROM stock_posting_evidence')=='2' and int(sql(pg,'SELECT count(*) FROM audit_logs'))>0)
        provision_reader(pg)
        check('reader_no_write_no_ddl',sql(pg,"SELECT NOT has_table_privilege('stockflow_backup','products','INSERT') AND NOT has_schema_privilege('stockflow_backup','public','CREATE') AND has_table_privilege('stockflow_backup','products','SELECT')")=='t')
        protected(storage,create=True)
        source=snapshot('stockflow')
        manifest,metrics=backup(pg,storage)
        report['measurements'].update({'backup_seconds':metrics['duration_seconds'],'archive_bytes':metrics['bytes']})
        check('archive_sha256_valid',verify(manifest)[1]['sha256']==metrics['sha256'])
        check('sanitized_manifest',set(metrics)=={'format','postgres_major','migration_sha256','archive','sha256','bytes','snapshot_started_utc','completed_utc','duration_seconds','encryption'})
        # Revocation happens AFTER backup: snapshot contains a formerly live family.
        sql(pg,'UPDATE refresh_tokens SET revoked_at=greatest(clock_timestamp(),created_at) WHERE revoked_at IS NULL')
        sql(pg,'UPDATE users SET security_version=security_version+1')
        later_client=Client(values)
        later_status,later_body,_=later_client.login('recovery.admin',values['PROD_BOOTSTRAP_PASSWORD_FILE'])
        check('post_snapshot_version_token_created',later_status==200)
        later_token=later_body['data']['accessToken']
        sql(pg,'UPDATE users SET security_version=security_version+1;UPDATE refresh_tokens SET revoked_at=greatest(clock_timestamp(),created_at) WHERE revoked_at IS NULL')
        rejected('owner_container_refused',lambda:guard('stockflow-db'))
        target='sf_recovery_'+secrets.token_hex(8)
        rejected('stockflow_target_refused',lambda:restore(pg,manifest,'stockflow'))
        rejected('missing_manifest_refused',lambda:verify(storage/'missing.json'))
        archive=storage/metrics['archive']; data=archive.read_bytes()
        archive.write_bytes(data[:-15]); rejected('incomplete_refused',lambda:verify(manifest));archive.write_bytes(data)
        archive.write_bytes(bytes([data[0]^1])+data[1:]);rejected('corruption_refused',lambda:verify(manifest));archive.write_bytes(data)
        original=manifest.read_text();bad=dict(metrics,postgres_major=17);manifest.write_text(json.dumps(bad));rejected('incompatible_refused',lambda:verify(manifest));manifest.write_text(original)
        # A syntactically invalid archive with internally matching checksum must
        # also fail in pg_restore, leaving no committed schema and no app access.
        invalid=b'not a PostgreSQL archive'
        archive.write_bytes(invalid)
        manifest.write_text(json.dumps(dict(metrics,bytes=len(invalid),sha256=hashlib.sha256(invalid).hexdigest())))
        failed_target='sf_recovery_'+secrets.token_hex(8)
        rejected('invalid_archive_restore_fails',lambda:restore(pg,manifest,failed_target))
        check('failed_import_quarantined_and_empty',sql(pg,"SELECT count(*) FROM pg_tables WHERE schemaname='public'",failed_target)=='0' and sql(pg,f"SELECT NOT has_database_privilege('stockflow_runtime','{failed_target}','CONNECT')",'postgres')=='t')
        archive.write_bytes(data);manifest.write_text(original)
        started=time.monotonic(); recovered=restore(pg,manifest,target)
        report['measurements']['restore_seconds']=recovered['restore_seconds']
        recovered_snapshot=snapshot(target)
        report['snapshot_mismatches']=[k for k in source if source[k]!=recovered_snapshot.get(k)]
        check('all_business_tables_sequences_constraints_indexes_flyway_equal',recovered_snapshot==source)
        check('restored_independent_balances_values',arithmetic(target)==arithmetic_before)
        check('no_restored_refresh_sessions_active',sql(pg,'SELECT count(*) FROM refresh_tokens WHERE revoked_at IS NULL',target)=='0')
        rejected('existing_target_refused',lambda:restore(pg,manifest,target))
        check('quarantine_connect_denied',sql(pg,f"SELECT NOT has_database_privilege('stockflow_runtime','{target}','CONNECT')",'postgres')=='t')
        check('recovered_runtime_no_ddl_or_flyway_write',sql(pg,"SELECT NOT has_schema_privilege('stockflow_runtime','public','CREATE') AND NOT has_table_privilege('stockflow_runtime','flyway_schema_history','UPDATE') AND has_table_privilege('stockflow_runtime','products','INSERT')",target)=='t')
        # Deliberate test-only cutover overlay, no modification to production files.
        sql(pg,f'GRANT CONNECT ON DATABASE {target} TO stockflow_runtime', 'postgres')
        overlay=folder/'recovery.override.json'
        overlay.write_text(json.dumps({'services':{'backend':{'environment':{'DB_URL':'jdbc:postgresql://postgres:5432/'+target}}}}))
        recovered_command=command+['-f',str(overlay)]
        p=subprocess.run(recovered_command+['up','-d','--no-build','--no-deps','--force-recreate','--wait','--wait-timeout','120','backend'],env=environment,capture_output=True,timeout=180)
        check('restored_app_healthy',p.returncode==0)
        check('old_access_token_rejected',c.request('GET','/api/v1/products?page=0&size=1',token=token)[0]==401)
        check('post_snapshot_revoked_version_not_reactivated',later_client.request('GET','/api/v1/products?page=0&size=1',token=later_token)[0]==401)
        _,csrf,_=c.request('GET','/api/v1/auth/browser/csrf')
        check('revoked_after_snapshot_refresh_rejected',c.request('POST','/api/v1/auth/browser/refresh',{},proof=csrf['data']['csrfToken'])[0]==401)
        c=Client(values);status,body,_=c.login('recovery.admin',values['PROD_BOOTSTRAP_PASSWORD_FILE']);check('restored_https_login',status==200);token=body['data']['accessToken']
        report['measurements']['observed_recovery_to_authenticated_seconds']=round(time.monotonic()-started,3)
        check('purchase_fulfillment_equal',call(c,pp+'/fulfillment',token=token)==purchase_view)
        check('sales_fulfillment_equal',call(c,sop+'/fulfillment',token=token)==sales_view)
        economic=snapshot(target)
        check('receipt_exact_idempotent_replay',post(rp+'/post',{'version':2},key=receipt_key)==receipt_result)
        check('issue_exact_idempotent_replay',post(ip+'/post',{'version':2},key=issue_key)==issue_result)
        # Auth/audit may add AUTH records; economic tables must remain identical.
        after_replay=snapshot(target)
        check('replay_no_duplicate_economic_effect',all(economic[k]==after_replay[k] for k in economic if k not in ('audit_logs','_sequences')) and arithmetic(target)==arithmetic_before)
        post('/purchase-orders',{'warehouseId':ids['warehouse'],'supplierId':ids['supplier'],'lines':[{'productId':ids['product'],'orderUnitId':ids['unit'],'quantity':1,'unitPrice':10}]},201)
        check('new_business_write_and_sequence_work',sql(pg,'SELECT count(*) FROM purchase_orders',target)=='2')
        # Retention only removes validated completed generations after new success.
        backup(pg,storage)
        import sys
        run([sys.executable,str(ROOT/'deployment/backup-scheduled.py'),'--container',pg,'--storage',str(storage),'--keep','2'])
        check('retention_keeps_two_valid_generations',len(list(storage.glob('*.json')))==2)
        lock=storage/'.scheduled-backup.lock';lock.write_text('simulated existing job')
        rejected('schedule_overlap_refused',lambda:run([sys.executable,str(ROOT/'deployment/backup-scheduled.py'),'--container',pg,'--storage',str(storage)]))
        lock.unlink()
        # Prove one MVCC snapshot cannot expose half a multi-table transaction.
        sql(pg,'CREATE TABLE public.dr_probe_a(value integer);CREATE TABLE public.dr_probe_b(value integer);INSERT INTO dr_probe_a VALUES(0);INSERT INTO dr_probe_b VALUES(0);GRANT SELECT ON dr_probe_a,dr_probe_b TO stockflow_backup;')
        writer=subprocess.Popen(['docker','exec','-i',pg,'psql','-X','-qAt','-v','ON_ERROR_STOP=1','-U','postgres','-d','stockflow'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
        writer.stdin.write(b'BEGIN;UPDATE dr_probe_a SET value=1;SELECT pg_sleep(1);UPDATE dr_probe_b SET value=1;COMMIT;');writer.stdin.close()
        consistent_manifest,_=backup(pg,storage)
        writer.wait(timeout=15);check('concurrent_transaction_committed',writer.returncode==0)
        consistent_target='sf_recovery_'+secrets.token_hex(8)
        restore(pg,consistent_manifest,consistent_target)
        check('transaction_snapshot_no_half_commit',sql(pg,'SELECT a.value=b.value FROM dr_probe_a a CROSS JOIN dr_probe_b b',consistent_target)=='t')
        provision_reader(pg,target)
        followup, _=backup(pg,storage,target)
        followup_target='sf_recovery_'+secrets.token_hex(8)
        restore(pg,followup,followup_target)
        check('recovered_database_next_backup_and_restore',arithmetic(followup_target)==arithmetic_before and sql(pg,'SELECT count(*) FROM purchase_orders',followup_target)=='2')
        report['verdict']='PASS'
    except Exception as error:
        report['verdict']='FAIL';report['error']=str(error) if isinstance(error,(ValueError,RuntimeError,AssertionError)) else type(error).__name__
        report['failure_frames']=[{'file':Path(f.filename).name,'line':f.lineno} for f in traceback.extract_tb(error.__traceback__)]
    finally:
        if command:
            compose('down','--timeout','35')
            volume=project+'_pgdata'
            item=json.loads(run(['docker','volume','inspect',volume]))[0]
            if item.get('Labels',{}).get('com.docker.compose.project')==project:run(['docker','volume','rm',volume])
        after=owner();(OUT/'owner-after.txt').write_text(after)
        check('owner_47_fingerprints_preserved',before==after==anchors)
        check('protected_owner_and_dev_files_preserved',all(hashlib.sha256((ROOT/n).read_bytes()).hexdigest()==h for n,h in protected_hashes.items()))
        check('accepted_images_preserved',all(json.loads(run(['docker','image','inspect',tag]))[0]['Id']==h for tag,h in preserved['_images'].items()))
        sources=json.loads((ROOT/'backend/logs/phase1212/backend-source-after.json').read_text())
        inventory=json.loads((ROOT/'backend/logs/phase1212/release/checksums.json').read_text())
        entries=[item for values in inventory.values() if isinstance(values,list) for item in values if isinstance(item,dict) and 'path' in item and 'sha256' in item]
        check('all_309_backend_sources_preserved',len(sources)==309 and all(hashlib.sha256((ROOT/item['path']).read_bytes()).hexdigest()==item['sha256'] for item in sources))
        check('all_111_release_artifacts_preserved',len(entries)==111 and all(hashlib.sha256((ROOT/item['path']).read_bytes()).hexdigest()==item['sha256'] for item in entries))
        check('windows_certificate_stores_preserved',client_module.stores()==stores_before)
        # Remove only this run's generated secret files and synthetic archives.
        for directory in folder.glob('generation-*'):
            for file in directory.iterdir():
                if file.is_file() and not file.is_symlink():file.chmod(0o600);file.unlink()
            directory.rmdir()
        if storage.is_dir():
            for file in storage.iterdir():
                if file.is_file() and not file.is_symlink():file.chmod(0o600);file.unlink()
            storage.rmdir()
        check('synthetic_archives_and_secrets_removed',not storage.exists() and not list(folder.glob('generation-*')))
        (OUT/'recovery-result.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
    if report['verdict']!='PASS':raise SystemExit(1)


if __name__=='__main__':main()
