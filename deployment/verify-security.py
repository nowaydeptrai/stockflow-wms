"""Reuse accepted transaction/recovery drill with new images and extra hardening.
All writable databases/keys/archives are fresh synthetic production fixtures.
"""
import hashlib
import http.client
from http.cookies import SimpleCookie
import importlib.util
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import ssl
import subprocess
import sys
import tempfile
import time
from backup import ROOT,backup,protected,restore,sql,provision_reader
from backup_crypto import keygen,seal,unseal,sha
from preflight import validate,load_configuration
from secretctl import provision,replace_paths
from image_policy import locked

OUT=ROOT/'backend/logs/phase139';FIXTURE_ROOTS=[]
spec=importlib.util.spec_from_file_location('retention',ROOT/'deployment/session-retention.py');retention=importlib.util.module_from_spec(spec);spec.loader.exec_module(retention)


def run(args,data=None,env=None,check=True):
    p=subprocess.run([str(a) for a in args],input=data,env=env,capture_output=True,timeout=240)
    if check and p.returncode:
        (OUT/'security-command-failure.log').write_bytes(p.stdout+p.stderr)
        raise RuntimeError('Security fixture operation failed; private output withheld')
    return p


def clean(folder):
    folder=Path(folder).resolve()
    if folder.parent!=Path(tempfile.gettempdir()).resolve() or not folder.name.startswith(('stockflow-security-fixture-','stockflow-dr-139-')):raise ValueError('Fixture cleanup guard')
    if os.name=='nt':
        for file in folder.rglob('*'):
            if file.is_file() and not file.is_symlink():file.chmod(0o600)
    shutil.rmtree(folder)


def raw(client,method,path,body=None,token=None,headers=None):
    connection=http.client.HTTPSConnection('localhost',int(client.values['PROD_HTTPS_PORT']),context=client.context,timeout=20)
    connection._create_connection=lambda address,timeout,source_address:socket.create_connection(('127.0.0.1',address[1]),timeout)
    h={'Origin':client.values['PROD_BROWSER_ORIGIN'],'Sec-Fetch-Site':'same-origin','Content-Type':'application/json','Cookie':'; '.join(k+'='+v for k,v in client.cookies.items())}
    if token:h['Authorization']='Bearer '+token
    h.update(headers or {});connection.request(method,path,json.dumps(body) if body is not None else None,h)
    response=connection.getresponse();payload=response.read();status=response.status;response_headers=response.getheaders();connection.close()
    for name,value in response_headers:
        if name.lower()=='set-cookie':
            values=SimpleCookie();values.load(value);client.cookies.update({k:v.value for k,v in values.items()})
    try:data=json.loads(payload)
    except ValueError:data={}
    return status,data,response_headers


def fingerprints(container,database):
    names=sql(container,"SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename",database).splitlines();values={}
    for name in names:
        if name in ('users','refresh_tokens'):continue
        values[name]=sql(container,f"SELECT count(*)::text||'|'||md5(coalesce(string_agg(row_to_json(t)::text,chr(10) ORDER BY row_to_json(t)::text),'')) FROM public.\"{name}\" t",database)
    values['_sequences']=sql(container,"SELECT sequencename,last_value FROM pg_sequences WHERE schemaname='public' ORDER BY sequencename",database)
    values['_constraints']=sql(container,"SELECT conname,contype,convalidated FROM pg_constraint WHERE connamespace='public'::regnamespace ORDER BY conname",database)
    values['_indexes']=sql(container,"SELECT indexname,indexdef FROM pg_indexes WHERE schemaname='public' ORDER BY indexname",database)
    return values


def security_extra(context):
    pg=context['pg'];db=context['target'];client=context['c'];token=context['token'];values=context['values'];Client=context['Client'] if 'Client' in context else type(client)
    compose=context['compose'];source_command=context['command'];source_env=context['environment'];report=context['report'];check=context['check'];metrics=report['measurements']
    def denied(name,callback):
        try:callback()
        except (ValueError,RuntimeError,FileNotFoundError,FileExistsError):check(name,True)
        else:check(name,False)
    check('unicode_database_compatibility',sql(pg,"SELECT lower('ĐIỆN')='điện' AND 'ĐIỆN' ILIKE '%điện%'",db)=='t')
    # Verify hardened execution on exact owned containers, never development.
    services=json.loads(run(['docker','inspect',*compose('ps','-aq').decode().split()]).stdout)
    check('all_services_readonly_no_new_privileges_bounded',all(s['HostConfig']['ReadonlyRootfs'] and 'no-new-privileges:true' in s['HostConfig']['SecurityOpt'] and s['HostConfig']['Memory']>0 and s['HostConfig']['PidsLimit']>0 for s in services))
    check('all_services_drop_capabilities',all('ALL' in s['HostConfig']['CapDrop'] for s in services))
    check('all_secret_mounts_readonly',all(not m['RW'] for s in services for m in s['Mounts'] if m['Destination'].startswith(('/run/secrets','/run/stockflow-db'))))
    for s in services:
        if s['Config']['Labels']['com.docker.compose.service'] in ('postgres','backend'):check(s['Config']['Labels']['com.docker.compose.service']+'_no_public_ports',not s['HostConfig']['PortBindings'])
    status=run(['docker','exec',pg,'sh','-c','grep -E "^(Uid|CapEff):" /proc/1/status']).stdout.decode()
    check('postgres_pid1_nonroot_no_effective_caps',not status.split('Uid:')[1].strip().startswith('0') and '0000000000000000' in status)
    check('runtime_and_migrator_not_superusers',sql(pg,"SELECT bool_and(NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolbypassrls)) FROM pg_roles WHERE rolname IN ('stockflow_runtime','stockflow_migrator')",db)=='t')
    check('runtime_cannot_ddl_or_edit_flyway',sql(pg,"SELECT NOT has_schema_privilege('stockflow_runtime','public','CREATE') AND NOT has_table_privilege('stockflow_runtime','flyway_schema_history','UPDATE')",db)=='t')
    protected_routes=('/actuator/env','/actuator/metrics','/actuator/heapdump','/actuator/loggers')
    check('operational_endpoints_private',all(raw(client,'GET',p,token=token)[0]==404 for p in protected_routes))
    _,_,headers=raw(client,'GET','/workspace/products');headers={k.lower():v for k,v in headers}
    check('security_headers_preserved',headers.get('x-content-type-options')=='nosniff' and bool(headers.get('content-security-policy')) and headers.get('strict-transport-security')=='max-age=86400')
    check('request_size_guard_413',raw(client,'POST','/api/v1/units',{'name':'x'*1048700},token=token)[0]==413)
    check('browser_csrf_guard_403',raw(client,'POST','/api/v1/auth/browser/refresh',{})[0]==403)
    check('foreign_origin_guard_403',raw(client,'GET','/api/v1/products',token=token,headers={'Origin':'https://invalid.example'})[0]==403)
    # Last-admin recovery protection remains enforced on the real HTTPS route.
    admin=int(sql(pg,"SELECT id FROM users WHERE username='recovery.admin'",db))
    check('last_admin_cannot_be_disabled',raw(client,'PATCH','/api/v1/users/'+str(admin)+'/status',{'status':'INACTIVE'},token=token)[0] in (409,422))
    for i in range(6):
        sql(pg,"INSERT INTO users(username,password_hash) SELECT 'security.viewer"+str(i)+"',password_hash FROM users WHERE id="+str(admin)+"; INSERT INTO user_roles(user_id,role_id) SELECT u.id,r.id FROM users u CROSS JOIN roles r WHERE u.username='security.viewer"+str(i)+"' AND r.code='VIEWER';",db)
    peers=[]
    for i in range(5):
        c=Client(values);status,body,headers=c.login('security.viewer'+str(i),values['PROD_BOOTSTRAP_PASSWORD_FILE']);check('shared_ip_login_'+str(i),status==200);peers.append((c,body['data']['accessToken']))
    viewer,view_token=peers[0]
    check('authorization_denies_viewer_write',raw(viewer,'POST','/api/v1/units',{'code':'FORBIDDEN','name':'Denied'},token=view_token)[0]==403)
    bad=Client(values);_,proof,_=bad.request('GET','/api/v1/auth/browser/csrf');proof=proof['data']['csrfToken']
    attempts=[]
    for _ in range(40):
        status,_,_=raw(bad,'POST','/api/v1/auth/browser/login',{'username':'security.viewer5','password':'incorrect-synthetic-value'},headers={'X-StockFlow-CSRF':proof,'X-Forwarded-For':'198.51.100.'+str(secrets.randbelow(250)+1)})
        attempts.append(status);time.sleep(0.08)
    (OUT/'login-flood-statuses.json').write_text(json.dumps({'statuses':attempts}))
    check('brute_force_rate_limited_not_spoofable',429 in attempts and all(s in (401,429) for s in attempts))
    check('account_bruteforce_lock_persisted',sql(pg,"SELECT locked_until>clock_timestamp() FROM users WHERE username='security.viewer5'",db)=='t')
    for i,(peer,_) in enumerate(peers):
        _,proof,_=peer.request('GET','/api/v1/auth/browser/csrf')
        check('legitimate_shared_ip_refresh_after_login_flood_'+str(i),peer.request('POST','/api/v1/auth/browser/refresh',{},proof=proof['data']['csrfToken'])[0]==200)
    # Expired history is kept through the replay-detection lifetime; no active
    # member or immutable audit row can be deleted by the bounded cleanup.
    family1=sql(pg,'SELECT gen_random_uuid()',db);family2=sql(pg,'SELECT gen_random_uuid()',db)
    sql(pg,"INSERT INTO refresh_tokens(user_id,token_hash,family_id,created_at,expires_at,revoked_at) VALUES ("+str(admin)+",'retention-old1','"+family1+"',now()-interval '60 days',now()-interval '45 days',now()-interval '44 days'),("+str(admin)+",'retention-old2','"+family1+"',now()-interval '60 days',now()-interval '45 days',now()-interval '44 days'),("+str(admin)+",'retention-mixed-old','"+family2+"',now()-interval '60 days',now()-interval '45 days',now()-interval '44 days'),("+str(admin)+",'retention-mixed-live','"+family2+"',now(),now()+interval '1 day',NULL)",db)
    audit=sql(pg,'SELECT count(*) FROM audit_logs',db)
    check('refresh_retention_preview_safe',retention.retain(pg,30,False,db)['rows']==2)
    check('refresh_retention_applies_only_expired_families',retention.retain(pg,30,True,db)['rows']==2 and sql(pg,"SELECT count(*) FROM refresh_tokens WHERE family_id='"+family2+"'",db)=='2' and sql(pg,'SELECT count(*) FROM audit_logs',db)==audit)
    # Encrypted copy / recovery uses a second fresh cluster, fresh secrets and
    # a new signing pair/issuer, with the source DB stopped and plaintext removed.
    dr=Path(tempfile.mkdtemp(prefix='stockflow-dr-139-'));dest_command=dest_env=None;dest_project='stockflow-prodsecurity-dest-'+secrets.token_hex(6)
    try:
        passdir=protected(dr/'passphrases',create=True);password_file=passdir/'key-passphrase';password_file.write_text(secrets.token_urlsafe(32));password_file.chmod(0o400)
        keydir=dr/'offline-keys';keygen(keydir,password_file)
        archive_dir=protected(dr/'source-backup',create=True);provision_reader(pg,db)
        before=fingerprints(pg,db);manifest,details=backup(pg,archive_dir,db)
        started=time.monotonic();sealed,envelope=seal(manifest,keydir/'recovery.crt',keydir/'recovery.key',password_file)
        metrics['encryption_seconds']=round(time.monotonic()-started,3);metrics['encrypted_archive_bytes']=envelope['bytes']
        offline=protected(dr/'offline-copy',create=True)
        shutil.copyfile(sealed,offline/sealed.name);shutil.copyfile(archive_dir/envelope['ciphertext'],offline/envelope['ciphertext'])
        offline_manifest=offline/sealed.name;original_metadata=offline_manifest.read_text();cipher=offline/envelope['ciphertext'];original_cipher=cipher.read_bytes()
        wrong_password=passdir/'wrong-passphrase';wrong_password.write_text(secrets.token_urlsafe(32));wrong_password.chmod(0o400)
        denied('wrong_passphrase_cannot_decrypt',lambda:unseal(offline_manifest,dr/'wrong-password',keydir/'recovery.key',wrong_password,keydir/'recovery.crt'))
        denied('missing_key_cannot_decrypt',lambda:unseal(offline_manifest,dr/'missing-key',keydir/'missing',password_file,keydir/'recovery.crt'))
        cipher.write_bytes(original_cipher[:-20]);denied('truncated_ciphertext_rejected',lambda:unseal(offline_manifest,dr/'truncated',keydir/'recovery.key',password_file,keydir/'recovery.crt'));cipher.write_bytes(original_cipher)
        cipher.write_bytes(original_cipher[:-1]+bytes([original_cipher[-1]^1]));tampered=dict(envelope,sha256=sha(cipher));offline_manifest.write_text(json.dumps(tampered))
        denied('aead_tamper_rejected_even_with_updated_checksum',lambda:unseal(offline_manifest,dr/'tampered',keydir/'recovery.key',password_file,keydir/'recovery.crt'))
        cipher.write_bytes(original_cipher);offline_manifest.write_text(original_metadata)
        changed=json.loads(original_metadata);changed['backup_manifest']['postgres_major']=17;offline_manifest.write_text(json.dumps(changed))
        denied('signed_manifest_tamper_rejected',lambda:unseal(offline_manifest,dr/'metadata-tamper',keydir/'recovery.key',password_file,keydir/'recovery.crt'));offline_manifest.write_text(original_metadata)
        # Remove only this newly generated synthetic plaintext pair, never any
        # pre-existing/owner backup. Generic crypto tooling never deletes sources.
        (archive_dir/details['archive']).unlink();manifest.unlink()
        compose('stop','backend','postgres')
        started=time.monotonic();decrypted=unseal(offline_manifest,dr/'decrypted',keydir/'recovery.key',password_file,keydir/'recovery.crt')
        metrics['decryption_verification_seconds']=round(time.monotonic()-started,3)
        check('signed_authenticated_offline_decryption',sha(decrypted.with_name(details['archive']))==details['sha256'])
        dest_config=dr/'.env.destination';provision(dr/'destination-secrets',dest_config,dest_project)
        with socket.socket() as p:p.bind(('127.0.0.1',0));hp=p.getsockname()[1]
        with socket.socket() as p:p.bind(('127.0.0.1',0));sp=p.getsockname()[1]
        dest_subnet='172.28.239.0/24'
        replace_paths(dest_config,{'PROD_HTTP_PORT':hp,'PROD_HTTPS_PORT':sp,'PROD_BROWSER_ORIGIN':f'https://localhost:{sp}','PROD_APP_SUBNET':dest_subnet,'PROD_PROXY_APP_IP':'172.28.239.2','PROD_JWT_ISSUER':'urn:stockflow:security-recovered','PROD_JWT_AUDIENCE':'stockflow-security-recovered'})
        dest_command,dest_env=validate(dest_config);dest_values=load_configuration(dest_config)
        run(dest_command+['up','-d','--no-build','--wait','--wait-timeout','90','postgres'],env=dest_env)
        dest_pg=run(dest_command+['ps','-q','postgres'],env=dest_env).stdout.decode().strip();dest_db='sf_recovery_'+secrets.token_hex(8)
        started=time.monotonic();restored=restore(dest_pg,decrypted,dest_db);metrics['encrypted_copy_restore_seconds']=restored['restore_seconds']
        check('encrypted_copy_restored_business_sequences_constraints_indexes_flyway',fingerprints(dest_pg,dest_db)==before)
        check('encrypted_restore_all_refresh_revoked',sql(dest_pg,'SELECT count(*) FROM refresh_tokens WHERE revoked_at IS NULL',dest_db)=='0')
        sql(dest_pg,'GRANT CONNECT ON DATABASE '+dest_db+' TO stockflow_runtime','postgres')
        overlay=dr/'destination.override.json';overlay.write_text(json.dumps({'services':{'backend':{'environment':{'DB_URL':'jdbc:postgresql://postgres:5432/'+dest_db}}}}))
        run(dest_command+['-f',overlay,'up','-d','--no-build','--no-deps','--wait','--wait-timeout','120','backend','frontend','proxy'],env=dest_env)
        dest_client=Client(dest_values)
        check('source_access_not_revived_on_new_keys_and_db',raw(dest_client,'GET','/api/v1/products',token=token)[0]==401)
        status,body,_=dest_client.login('recovery.admin',values['PROD_BOOTSTRAP_PASSWORD_FILE']);check('encrypted_recovery_trusted_https_login',status==200)
        dest_token=body['data']['accessToken'];metrics['encrypted_restore_to_authenticated_seconds']=round(time.monotonic()-started,3)
        for path,key,result in [(context['rp'],context['receipt_key'],context['receipt_result']),(context['ip'],context['issue_key'],context['issue_result'])]:
            status,reply,_=raw(dest_client,'POST','/api/v1'+path+'/post',{'version':2},token=dest_token,headers={'Idempotency-Key':key})
            check('encrypted_restore_idempotent_replay_'+path.split('/')[1],status==200 and reply.get('data')==result)
        check('encrypted_restore_inventory_remains_15_reserved3_value150',sql(dest_pg,"SELECT quantity_on_hand=15 AND quantity_reserved=3 FROM stock_balances",dest_db)=='t' and sql(dest_pg,'SELECT inventory_value=150 FROM inventory_valuations',dest_db)=='t')
        check('no_decrypted_output_published_on_failures',all(not list(p.glob('*.dump')) for p in (dr/'tampered',dr/'metadata-tamper',dr/'truncated',dr/'wrong-password',dr/'missing-key') if p.exists()))
        metrics['physical_replacement_host_verified']=False;metrics['physically_disconnected_backup_media_verified']=False
    finally:
        if dest_command:
            run(dest_command+['down','--timeout','35'],env=dest_env,check=False)
            name=dest_project+'_pgdata';p=run(['docker','volume','inspect',name],check=False)
            if p.returncode==0 and json.loads(p.stdout)[0].get('Labels',{}).get('com.docker.compose.project')==dest_project:run(['docker','volume','rm',name])
        clean(dr)


def main():
    # Reuse established workflow assertions, not another duplicated business test.
    source=(ROOT/'deployment/verify-backup.py').read_text()
    edits={"OUT = ROOT / 'backend/logs/phase136'":"OUT = ROOT / 'backend/logs/phase139/runtime'",
        "folder = ROOT / 'backend/logs/phase135' / ('recovery-' + unique); folder.mkdir()":"folder = Path(tempfile.mkdtemp(prefix='stockflow-security-fixture-')); FIXTURE_ROOTS.append(folder)",
        "project = 'stockflow-phase135-' + unique":"project = 'stockflow-prodsecurity-' + unique",
        "storage = OUT / ('archives-' + unique)":"storage = folder / ('archives-' + unique)",
        "check('all_309_backend_sources_preserved',len(sources)==309 and all(hashlib.sha256((ROOT/item['path']).read_bytes()).hexdigest()==item['sha256'] for item in sources))":"check('business_sources_preserved_except_authorized_prod_and_test_config',len(sources)==309 and all(hashlib.sha256((ROOT/item['path']).read_bytes()).hexdigest()==item['sha256'] for item in sources if item['path'] not in ('backend/src/main/resources/application-prod.yml','backend/src/test/java/com/nguyentandung/stockflow/wms/TestcontainersConfiguration.java')))",
        "report['verdict']='PASS'":"security_extra(locals()); report['verdict']='PASS'"}
    for old,new in edits.items():
        if source.count(old)!=1:raise RuntimeError('Accepted workflow checkpoint changed; review adapter')
        source=source.replace(old,new)
    namespace={'__file__':str(ROOT/'deployment/verify-backup.py'),'__name__':'security_recovery_adapter','tempfile':tempfile,'FIXTURE_ROOTS':FIXTURE_ROOTS,'security_extra':security_extra}
    # Persist a checkpoint even if a later cleanup/preservation assertion fails.
    source=source.replace("    finally:\n        if command:","    finally:\n        (OUT/'pre-cleanup-result.json').write_text(json.dumps(report,indent=2))\n        if command:")
    try:exec(compile(source,str(ROOT/'deployment/verify-backup.py'),'exec'),namespace);namespace['main']()
    finally:
        for folder in FIXTURE_ROOTS:
            if folder.exists():clean(folder)


if __name__=='__main__':main()
