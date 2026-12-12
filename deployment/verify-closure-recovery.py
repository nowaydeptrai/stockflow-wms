"""Synthetic same-host restore on a NEW private cluster; never independent DR.
Retains the stopped uniquely owned cluster/volume for review; deletes no DB/volume.
"""
import argparse
import importlib.util
import json
from pathlib import Path
import secrets
import subprocess
import time

import operations_jobs as jobs
from image_policy import locked
from preflight import ROOT, load_configuration


def command(args, data=None):
    p = subprocess.run(args,input=data,capture_output=True,timeout=180)
    if p.returncode:
        raise RuntimeError('Recovery verification command failed; private output withheld')
    return p.stdout


def main():
    out = ROOT/'backend/logs/task13-closure'
    instance = json.loads((out/'operations-instance.local.json').read_text())
    c = jobs.configuration(instance['config'])
    value = jobs.ledger(c)
    entry = max(value['generations'],key=lambda e:e['snapshot_utc'])
    sealed, _ = jobs.encrypted_pair(c,entry)
    root = jobs.database.protected(Path(instance['root'])/('restore-drill-'+secrets.token_hex(6)),create=True)
    manifest = jobs.cms.unseal(sealed,root/'authenticated',c['key'],c['password_file'],c['certificate'])
    suffix=secrets.token_hex(6)
    project='stockflow-prodclosure-'+suffix
    name=project+'-postgres'
    volume=project+'-pgdata'
    private=jobs.database.protected(root/'private',create=True)
    for role in ['admin','runtime','migration']:
        (private/role).write_text(secrets.token_urlsafe(32))
    command(['docker','volume','create','--label','stockflow.closure='+suffix,volume])
    args=['docker','run','-d','--name',name,'--network','none','--label','com.docker.compose.project='+project,
          '--label','com.docker.compose.service=postgres','--mount','type=volume,src='+volume+',dst=/var/lib/postgresql/data',
          '-e','POSTGRES_DB=stockflow','-e','POSTGRES_PASSWORD_FILE=/run/secrets/db-admin-password',
          '-e','POSTGRES_INITDB_ARGS=--encoding=UTF8 --locale-provider=icu --icu-locale=und']
    for role in ['admin','runtime','migration']:
        args+=['--mount',f'type=bind,src={private/role},dst=/run/secrets/db-{role}-password,readonly']
    args+=['--mount',f'type=bind,src={ROOT/"deployment/postgres/init-roles.sh"},dst=/docker-entrypoint-initdb.d/10-stockflow-roles.sh,readonly',locked()['postgres']['image']]
    container=command(args).decode().strip()
    (out/('recovery-resource-'+suffix+'.local.json')).write_text(json.dumps({'container':container,'volume':volume,'project':project,'private_root':str(root)},indent=2))
    started=time.monotonic()
    try:
        for _ in range(60):
            ready=subprocess.run(['docker','exec',container,'pg_isready','-U','postgres','-d','stockflow'],capture_output=True)
            if ready.returncode==0:
                # Check init completion, not just temporary init-server readiness.
                try:
                    if jobs.database.sql(container,"SELECT count(*) FROM pg_roles WHERE rolname='stockflow_runtime'")=='1':
                        break
                except Exception:
                    pass
            time.sleep(1)
        else:
            raise RuntimeError('New cluster readiness timeout')
        target='sf_recovery_'+secrets.token_hex(8)
        restored=jobs.database.restore(container,manifest,target)
        source=jobs.database.sql(c['container'],"SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename")
        target_tables=jobs.database.sql(container,"SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename",target)
        if source!=target_tables:
            raise ValueError('Table inventory mismatch')
        matches=[]
        for table in source.splitlines():
            if table in ('users','refresh_tokens'):
                continue
            predicate=" WHERE action NOT LIKE 'AUTH_%'" if table=='audit_logs' else ''
            query='SELECT md5(coalesce(string_agg(row_to_json(t)::text,chr(10) ORDER BY row_to_json(t)::text),\'\')) FROM (SELECT * FROM public."'+table+'"'+predicate+') t'
            matches.append(jobs.database.sql(c['container'],query)==jobs.database.sql(container,query,target))
        checks={'same_host_only':True,'table_inventory_equal':True,'business_tables_equal':all(matches),
                'business_tables_compared':len(matches),'flyway_42':jobs.database.sql(container,'SELECT count(*) FROM flyway_schema_history WHERE success',target)=='42',
                'sessions_revoked':jobs.database.sql(container,'SELECT count(*) FROM refresh_tokens WHERE revoked_at IS NULL',target)=='0',
                'runtime_connect_quarantined':jobs.database.sql(container,"SELECT has_database_privilege('stockflow_runtime',current_database(),'CONNECT')",target)=='f',
                'validated_constraints':jobs.database.sql(container,"SELECT count(*) FROM pg_constraint WHERE connamespace='public'::regnamespace AND NOT convalidated",target)=='0',
                'valid_indexes':jobs.database.sql(container,"SELECT count(*) FROM pg_index WHERE indrelid IN (SELECT oid FROM pg_class WHERE relnamespace='public'::regnamespace) AND NOT indisvalid",target)=='0'}
        if not all(v for k,v in checks.items() if isinstance(v,bool)):
            raise ValueError('Recovery invariant failed')
        (out/('same-host-recovery-'+suffix+'.json')).write_text(json.dumps({'status':'PASS','checks':checks,'seconds':round(time.monotonic()-started,3),
            'scope':'source host remained available; not offline custody, independent-host DR or end-to-end RTO','restored':restored},indent=2))
        print(json.dumps({'status':'PASS','checks':checks,'scope':'same-host only; stopped isolated resource retained'}))
    finally:
        command(['docker','stop',container])


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--execute',action='store_true')
    if not parser.parse_args().execute:
        parser.error('Explicit synthetic same-host restore required')
    try:
        main()
    except Exception as error:
        raise SystemExit('Recovery verification failed: '+type(error).__name__+'; values withheld')
