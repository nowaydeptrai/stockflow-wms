"""Disposable Phase13.8 operational acceptance. No owner connections or writes."""
import hashlib
import http.client
import importlib.util
import ipaddress
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import ssl
import statistics
import subprocess
import sys
import tempfile
import time
import traceback
from preflight import ROOT,validate,load_configuration
import secretctl
from secretctl import provision,replace_paths,bootstrap_context
import monitor

OUT=ROOT/'backend/logs/phase138'


def run(args,env=None,data=None,check=True,timeout=240):
    p=subprocess.run([str(a) for a in args],env=env,input=data,capture_output=True,timeout=timeout)
    if check and p.returncode:
        (OUT/'last-command-failure.log').write_bytes(p.stdout+p.stderr)
        raise RuntimeError('Disposable operational command failed; private output withheld')
    return p


def port():
    with socket.socket() as s:s.bind(('127.0.0.1',0));return s.getsockname()[1]


def main():
    build=json.loads((OUT/'build-result.json').read_text());assert build['exit_code']==0
    image=build['image'];project='stockflow-prodops-'+secrets.token_hex(6)
    folder=Path(tempfile.mkdtemp(prefix='stockflow-operations-')).resolve();config=folder/'.env.ops'
    report={'checks':{},'measurements':{},'cost_vnd':0};checks=report['checks'];measure=report['measurements']
    command=env=values=None;known=[]
    def check(name,value):
        checks[name]=bool(value)
        if not value:raise RuntimeError('Check failed: '+name)
    def compose(*args,**kw):return run(command+list(args),env=env,**kw)
    def cid(service):return compose('ps','-aq',service).stdout.decode().strip()
    def logs(service):
        p=run(['docker','logs',cid(service)]);return p.stdout+p.stderr
    def sql(query):
        return compose('exec','-T','postgres','psql','-X','-qAt','-v','ON_ERROR_STOP=1','-U','postgres','-d','stockflow',data=query.encode()).stdout.decode().strip()
    def refresh():
        nonlocal command,env,values
        command,env=validate(config);values=load_configuration(config)
        command+=['-f',str(folder/'logging.override.json')]
    def request(method,path,data=None,token=None,headers=None):
        connection=http.client.HTTPSConnection('localhost',int(values['PROD_HTTPS_PORT']),context=ssl.create_default_context(cafile=values['PROD_TLS_CA_FILE']),timeout=15)
        connection._create_connection=lambda address,timeout,source_address:socket.create_connection(('127.0.0.1',address[1]),timeout)
        h={'Origin':values['PROD_BROWSER_ORIGIN'],'Content-Type':'application/json'}
        if token:h['Authorization']='Bearer '+token
        h.update(headers or {});connection.request(method,path,json.dumps(data) if data is not None else None,h)
        response=connection.getresponse();body=response.read();status=response.status;result=dict((k.lower(),v) for k,v in response.getheaders());connection.close()
        return status,body,result
    def local(path):
        p=compose('exec','-T','backend','wget','-S','-T','5','-O','-', 'http://127.0.0.1:9090/actuator/'+path,check=False)
        matches=re.findall(rb'HTTP/\d(?:\.\d)? ([0-9]{3})',p.stderr)
        return int(matches[-1]) if matches else 0,p.stdout
    def resources():
        ids=compose('ps','-q').stdout.decode().split()
        p=run(['docker','stats','--no-stream','--format','{{json .}}',*ids]);rows=[json.loads(x) for x in p.stdout.decode().splitlines()]
        def size(text):
            amount,unit=re.fullmatch(r'([0-9.]+)([A-Za-z]+)',text.strip()).groups()
            return float(amount)*{'B':1,'KiB':1024,'MiB':1024**2,'GiB':1024**3}[unit]
        return {'memory_mib':sum(size(r['MemUsage'].split('/')[0]) for r in rows)/1024**2,'cpu_percent':sum(float(r['CPUPerc'].strip('%')) for r in rows)}
    def phase_resource(label):
        samples=[resources() for _ in range(3)]
        measure[label]={'samples':samples,'mean_memory_mib':round(statistics.mean(x['memory_mib'] for x in samples),3),'mean_cpu_percent':round(statistics.mean(x['cpu_percent'] for x in samples),3)}
    try:
        metadata=json.loads(run(['docker','image','inspect',image]).stdout)[0];secretctl.CRYPTO_IMAGE=metadata['Id']
        provision(folder/'generation-1',config,project,'operations.synthetic.admin')
        nets=run(['docker','network','ls','-q']).stdout.decode().split();records=json.loads(run(['docker','network','inspect',*nets]).stdout) if nets else []
        subnet=next(f'172.29.{i}.0/24' for i in range(30,240) if not any(ipaddress.ip_network(f'172.29.{i}.0/24').overlaps(ipaddress.ip_network(c['Subnet'])) for n in records for c in (n.get('IPAM',{}).get('Config') or []) if c.get('Subnet') and ':' not in c['Subnet']))
        hp,sp=port(),port()
        while hp==sp:sp=port()
        replace_paths(config,{'PROD_HTTP_PORT':hp,'PROD_HTTPS_PORT':sp,'PROD_BROWSER_ORIGIN':f'https://localhost:{sp}','PROD_APP_SUBNET':subnet,'PROD_PROXY_APP_IP':subnet.replace('.0/24','.2'),'PROD_JWT_ISSUER':'urn:stockflow:operations','PROD_JWT_AUDIENCE':'stockflow-operations'})
        base,environment=validate(config)
        model=json.loads(run(base+['config','--format','json'],env=environment).stdout)
        check('production_log_limits_5m_three_files',all(s['logging']['driver']=='json-file' and s['logging']['options']=={'max-size':'5m','max-file':'3'} for s in model['services'].values()))
        (folder/'logging.override.json').write_text(json.dumps({'services':{s:{'logging':{'driver':'json-file','options':{'max-size':'16k','max-file':'2'}}} for s in model['services']}}))
        refresh()
        boot,bootenv=bootstrap_context(command,env);run(boot+['up','-d','--no-build','--wait','--wait-timeout','180'],env=bootenv)
        check('fresh_production_stack_healthy',True)
        spec=importlib.util.spec_from_file_location('ops_client',ROOT/'deployment/verify-secrets.py');module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
        client=module.Client(values);status,body,_=client.login('operations.synthetic.admin',values['PROD_BOOTSTRAP_PASSWORD_FILE']);check('baseline_https_auth',status==200);token=body['data']['accessToken']
        # Same DB, keys, network and limits; only backend image changes below.
        time.sleep(5);phase_resource('accepted_backend_baseline')
        replace_paths(config,{'PROD_BACKEND_IMAGE':image,'PROD_BACKEND_EXPECTED_ID':metadata['Id']});refresh()
        started=time.monotonic();compose('up','-d','--no-build','--no-deps','--force-recreate','--wait','--wait-timeout','120','backend')
        measure['candidate_restart_to_healthy_seconds']=round(time.monotonic()-started,3)
        check('candidate_healthy',True)
        nonce=secrets.token_hex(6);personal='person-'+nonce+'@example.invalid';financial='9876543.123456';sensitive='OPS_PRIVATE_'+secrets.token_urlsafe(24)
        known.extend(x.encode() for x in (personal,financial,sensitive,token))
        for file in (folder/'generation-1').iterdir():
            if file.is_file() and file.name in ('admin-password','migration-password','runtime-password','bootstrap-password','jwt-private.pem','tls.key','ca.key'):
                known.append(file.read_bytes().strip())
        sql("SET ROLE stockflow_owner;INSERT INTO units(code,name) VALUES('OPS-EA','Each');INSERT INTO products(sku,name,base_unit_id,cost_price) SELECT 'OPS-P', '"+personal+"',id,"+financial+" FROM units WHERE code='OPS-EA';")
        status,payload,headers=request('GET','/api/v1/products?page=0&size=1',token=token,headers={'Cookie':'private='+sensitive,'X-Request-ID':'1'*32})
        rid=headers.get('x-request-id','')
        check('normal_business_request',status==200 and personal.encode() in payload)
        check('proxy_replaces_supplied_correlation',bool(re.fullmatch('[a-f0-9]{32}',rid)) and rid!='1'*32)
        check('unsupported_sensitive_query_rejected',request('GET','/api/v1/products?password='+sensitive,token=token)[0]==400)
        status,_,static_headers=request('GET','/workspace/products?personal='+personal);static_id=static_headers.get('x-request-id')
        check('frontend_normal_request',status==200)
        for path in ('health','health/readiness','health/liveness'):
            code,payload=local(path);health=json.loads(payload) if payload else {}
            report.setdefault('probe_shapes',{})[path]={'http_status':code,'keys':sorted(health)}
            check(path.replace('/','_')+'_up',code==200 and health.get('status')=='UP' and set(health)<={'status','groups'})
        check('public_operational_routes_blocked',all(request('GET',p,token=token)[0]==404 for p in ('/actuator/health','/actuator/metrics','/actuator/env','/actuator/loggers','/actuator/heapdump')))
        check('sensitive_management_endpoints_unexposed',all(local(p)[0] in (401,403,404) for p in ('env','loggers','configprops','heapdump','threaddump')))
        p=run(['docker','run','--rm','--network',project+'_database','--entrypoint','sh',image,'-c','! wget -q -T 2 -O /dev/null http://backend:9090/actuator/metrics'],check=False)
        check('management_listener_unreachable_from_peer',p.returncode==0)
        backend_state=json.loads(run(['docker','inspect',cid('backend')]).stdout)[0]
        check('backend_has_no_published_port',not backend_state['HostConfig']['PortBindings'])
        client=module.Client(values);status,_,_=client.login(personal,values['PROD_BOOTSTRAP_PASSWORD_FILE']);check('authentication_failure_401',status==401)
        status,_,_=request('GET','/api/v1/products',headers={'Authorization':'Bearer '+sensitive});check('invalid_bearer_401',status==401)
        status,_,_=request('POST','/api/v1/units',{'code':'OPS-EA','name':sensitive},token=token);check('business_error_safe',status in (409,422))
        status,_,_=request('GET','/api/v1/products/'+sensitive,token=token);check('invalid_application_request',status in (400,404))
        request('PRIVATE_'+nonce,'/api/'+sensitive,token=token)
        check('micrometer_required_meters_present',all(local('metrics/'+n)[0]==200 for n in ('http.server.requests','jvm.memory.used','jvm.gc.pause','process.cpu.usage','system.cpu.usage','hikaricp.connections.active','hikaricp.connections.max')))
        code,payload=local('metrics/http.server.requests');metric=json.loads(payload)
        check('metric_tags_do_not_contain_request_values',all(v not in payload for v in known))
        check('http_timer_records_requests',monitor.number(metric,'COUNT')>0)
        data={s:logs(s) for s in ('backend','proxy','frontend','postgres','migrator')}
        check('no_secret_personal_or_financial_values_in_logs',all(v not in content for v in known for content in data.values()))
        parsed={s:[json.loads(line) for line in data[s].decode().splitlines() if line.strip()] for s in ('backend','proxy','frontend')}
        check('structured_json_logs_all_request_services',all(parsed.values()))
        check('correlation_proxy_to_backend',any(x.get('request_id')==rid for x in parsed['backend']) and any(x.get('request_id')==rid for x in parsed['proxy']))
        check('correlation_proxy_to_frontend',any(x.get('request_id')==static_id for x in parsed['frontend']) and any(x.get('request_id')==static_id for x in parsed['proxy']))
        (OUT/'sanitized-log-sample.json').write_text(json.dumps({s:rows[-5:] for s,rows in parsed.items()},indent=2))
        time.sleep(5);phase_resource('candidate_monitor_idle')
        polls=[]
        for _ in range(3):
            started=time.monotonic();p=run([sys.executable,ROOT/'deployment/monitor.py','--env-file',config],check=False);value=json.loads(p.stdout)
            polls.append(value);check('monitor_sample_'+str(len(polls)),p.returncode==0)
        (OUT/'monitor-samples.json').write_text(json.dumps(polls,indent=2))
        frequent=monitor.thresholds(None);frequent['interval_seconds']=5
        thresholds_file=folder/'frequent-monitor.json';thresholds_file.write_text(json.dumps(frequent))
        with (OUT/'watch-samples.jsonl').open('wb') as output:
            watcher=subprocess.Popen([sys.executable,str(ROOT/'deployment/monitor.py'),'--env-file',str(config),'--watch','--thresholds',str(thresholds_file)],stdout=output,stderr=output)
            try:
                time.sleep(1);phase_resource('candidate_during_5s_monitoring');time.sleep(2)
            finally:
                watcher.terminate();watcher.wait(timeout=10)
        watch_rows=[json.loads(line) for line in (OUT/'watch-samples.jsonl').read_text().splitlines() if line.startswith('{')]
        check('optional_watch_polling_sampled',len(watch_rows)>0)
        measure['frequent_watch_completed_samples']=len(watch_rows)
        measure['monitor_mean_wall_seconds']=round(statistics.mean(p['monitor_wall_seconds'] for p in polls),3)
        measure['monitor_mean_python_cpu_seconds']=round(statistics.mean(p['monitor_python_cpu_seconds'] for p in polls),3)
        measure['monitor_peak_rss_mib']=round(max(p['monitor_peak_rss_bytes'] for p in polls)/1024**2,3)
        before={s:len(logs(s)) for s in ('backend','proxy','frontend')};started=time.monotonic()
        for _ in range(10):request('GET','/api/v1/products?page=0&size=1',token=token)
        elapsed=time.monotonic()-started;after={s:len(logs(s)) for s in before}
        measure['normal_ten_requests_log_bytes_delta']={s:after[s]-before[s] for s in before};measure['normal_ten_requests_seconds']=round(elapsed,3)
        compose('stop','postgres')
        code,_=local('health/readiness');check('db_outage_readiness_503',code==503)
        code,_=local('health/liveness');check('db_outage_liveness_stays_up',code==200)
        status,_,_=request('GET','/api/v1/products',token=token);check('db_outage_application_fails_closed',status in (401,500,503))
        p=run([sys.executable,ROOT/'deployment/monitor.py','--env-file',config],check=False);outage=json.loads(p.stdout)
        check('monitor_reports_db_outage',p.returncode==2 and 'READINESS_DOWN' in outage['alerts'])
        deadline=time.monotonic()+45
        while time.monotonic()<deadline:
            state=json.loads(run(['docker','inspect',cid('backend')]).stdout)[0]['State']['Health']['Status']
            if state=='unhealthy':break
            time.sleep(2)
        check('docker_readiness_health_becomes_unhealthy',state=='unhealthy')
        started=time.monotonic();compose('start','postgres')
        deadline=started+60
        while time.monotonic()<deadline:
            if local('health/readiness')[0]==200:break
            time.sleep(2)
        check('db_service_recovery',local('health/readiness')[0]==200 and request('GET','/api/v1/products',token=token)[0]==200)
        measure['observed_database_recovery_seconds']=round(time.monotonic()-started,3)
        check('exception_and_failure_logs_sanitized',all(v not in logs(s) for s in ('backend','proxy','frontend','postgres') for v in known))
        combined=logs('backend');check('application_500_logged_without_payload',b'"status":"500"' in combined)
        # Force real json-file rotation at smaller verification-only limits.
        first_id=request('GET','/api/v1/products',token=token)[2].get('x-request-id')
        for i in range(360):request('GET','/api/v1/products' if i%2 else '/workspace/products')
        time.sleep(2)
        final_id=request('GET','/api/v1/products',token=token)[2].get('x-request-id');last_static=request('GET','/workspace/products')[2].get('x-request-id')
        retained={s:logs(s) for s in ('backend','proxy','frontend')}
        check('real_rotation_retention_is_bounded',all(len(v)<32768 for v in retained.values()))
        check('rotation_removes_old_keeps_new_backend_events',first_id.encode() not in retained['backend'] and final_id.encode() in retained['backend'])
        check('rotation_keeps_recent_frontend_events',last_static.encode() in retained['frontend'])
        measure['post_rotation_retained_payload_bytes']={s:len(v) for s,v in retained.items()}
        check('sanitization_after_rotation',all(v not in content for v in known for content in retained.values()))
        report['verdict']='PASS'
    except Exception as error:
        report['verdict']='FAIL';report['error']=str(error) if isinstance(error,RuntimeError) else type(error).__name__
        report['failure_frames']=[{'file':Path(f.filename).name,'line':f.lineno} for f in traceback.extract_tb(error.__traceback__)]
    finally:
        if command:
            compose('down','--timeout','35');name=project+'_pgdata';p=run(['docker','volume','inspect',name],check=False)
            if p.returncode==0 and json.loads(p.stdout)[0].get('Labels',{}).get('com.docker.compose.project')==project:run(['docker','volume','rm',name])
        if os.name=='nt':
            for file in folder.rglob('*'):
                if file.is_file() and not file.is_symlink():file.chmod(0o600)
        shutil.rmtree(folder)
        checks['disposable_secrets_removed']=not folder.exists()
        (OUT/'runtime-result.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
    if report['verdict']!='PASS':raise SystemExit(1)


if __name__=='__main__':main()
