"""Opt-in read-only local production monitor; no service, socket sidecar or sender.
One JSON sample by default. --watch keeps a fixed-size prior sample/failure count
in memory only. Exit 2 signals a threshold alert for an OS scheduler.
"""
import argparse
from datetime import datetime,timezone
import json
import math
from pathlib import Path
import shutil
import subprocess
import time
from preflight import ROOT,validate

METRICS=('http.server.requests','http.server.requests?tag=outcome:SERVER_ERROR',
         'jvm.memory.used','jvm.memory.max','process.cpu.usage','system.cpu.usage','process.start.time',
         'hikaricp.connections.active','hikaricp.connections.max','hikaricp.connections.pending')


def peak_rss():
    import os
    if os.name!='nt':
        import resource
        return resource.getrusage(resource.RUSAGE_SELF).ru_maxrss*1024
    import ctypes
    from ctypes import wintypes
    class Counters(ctypes.Structure):
        _fields_=[('cb',wintypes.DWORD),('faults',wintypes.DWORD)]+[(n,ctypes.c_size_t) for n in ('peak','working','peak_paged','paged','peak_nonpaged','nonpaged','pagefile','peak_pagefile')]
    value=Counters();value.cb=ctypes.sizeof(value)
    ctypes.windll.psapi.GetProcessMemoryInfo(wintypes.HANDLE(-1),ctypes.byref(value),value.cb)
    return value.peak


def run(args,env=None,check=True):
    p=subprocess.run(args,env=env,capture_output=True,timeout=30)
    if check and p.returncode:raise RuntimeError('Operational sample failed; private output withheld')
    return p


def thresholds(path):
    defaults=json.loads((ROOT/'deployment/monitoring.example.json').read_text())
    values=json.loads(Path(path).read_text()) if path else defaults
    if set(values)!=set(defaults) or any(not isinstance(v,(int,float)) or isinstance(v,bool) or not math.isfinite(v) or v<=0 for v in values.values()):raise ValueError('Invalid monitor thresholds')
    if values['interval_seconds']<5 or values['interval_seconds']>3600 or values['consecutive_failures']>20 or int(values['consecutive_failures'])!=values['consecutive_failures']:raise ValueError('Unbounded polling/failure count refused')
    if not 0<values['http_error_rate']<=1 or not 0<values['hikari_utilization']<=1 or values['memory_limit_percent']>100:raise ValueError('Invalid ratio threshold')
    return values


def number(metric,stat='VALUE'):
    return next((x['value'] for x in metric.get('measurements',[]) if x['statistic']==stat),0)


def sample(env_file):
    command,env=validate(env_file,runtime_inputs=False)
    ids=run(command+['ps','-aq'],env).stdout.decode().split()
    if not ids:raise RuntimeError('No production services running')
    inspected=json.loads(run(['docker','inspect',*ids]).stdout)
    containers={i['Config']['Labels']['com.docker.compose.service']:i for i in inspected}
    if any(i.get('Config',{}).get('Labels',{}).get('com.docker.compose.project')!=env['PROD_PROJECT_NAME'] for i in inspected):raise ValueError('Container project ownership mismatch')
    backend=containers.get('backend');postgres=containers.get('postgres')
    if not backend or not postgres:raise RuntimeError('Required services missing')
    def get(path):
        p=run(['docker','exec',backend['Id'],'wget','-q','-T','3','-O','-', 'http://127.0.0.1:9090/actuator/'+path],check=False)
        if p.returncode:return {}
        return json.loads(p.stdout)
    readiness=get('health/readiness').get('status','DOWN');liveness=get('health/liveness').get('status','DOWN')
    metrics={name:get('metrics/'+name) for name in METRICS}
    # docker stats JSON gives bounded public resource counters, no process args.
    usage=[]
    services=[i for name,i in containers.items() if name!='migrator']
    running=[i['Id'] for i in services if i['State']['Running']]
    if not running:raise RuntimeError('No running production containers')
    raw=run(['docker','stats','--no-stream','--format','{{json .}}',*running]).stdout.decode().splitlines()
    for line in raw:
        row=json.loads(line)
        def size(value):
            import re
            amount,unit=re.fullmatch(r'([0-9.]+)([A-Za-z]+)',value.strip()).groups()
            return float(amount)*{'B':1,'kB':1000,'MB':1000**2,'GB':1000**3,'KiB':1024,'MiB':1024**2,'GiB':1024**3}[unit]
        used,limit=row['MemUsage'].split('/')
        usage.append({'working_set_bytes':round(size(used)),'limit_bytes':round(size(limit)),'cpu_percent':float(row['CPUPerc'].rstrip('%'))})
    free=shutil.disk_usage(ROOT).free
    disk_sample=run(['docker','exec',postgres['Id'],'df','-Pk','/var/lib/postgresql/data'],check=False)
    if disk_sample.returncode==0:
        filesystem=disk_sample.stdout.decode().splitlines()[-1].split();free=min(free,int(filesystem[3])*1024)
    http=metrics['http.server.requests'];errors=metrics['http.server.requests?tag=outcome:SERVER_ERROR']
    return {'time':datetime.now(timezone.utc).isoformat(),'readiness':readiness,'liveness':liveness,
            'unhealthy_services':sum(not i['State']['Running'] or i.get('State',{}).get('Health',{}).get('Status')!='healthy' for i in services),
            'aggregate_memory_bytes':sum(i['working_set_bytes'] for i in usage),'aggregate_cpu_percent':round(sum(i['cpu_percent'] for i in usage),3),
            'max_memory_percent':max(100*i['working_set_bytes']/i['limit_bytes'] if i['limit_bytes'] else 0 for i in usage),
            'jvm_memory_used_bytes':number(metrics['jvm.memory.used']),'process_cpu_ratio':number(metrics['process.cpu.usage']),
            'process_start_seconds':number(metrics['process.start.time']),
            'hikari_active':number(metrics['hikaricp.connections.active']),'hikari_max':number(metrics['hikaricp.connections.max']),
            'hikari_pending':number(metrics['hikaricp.connections.pending']),
            'http_count':number(http,'COUNT'),'http_total_seconds':number(http,'TOTAL_TIME'),'http_error_count':number(errors,'COUNT'),
            'disk_free_bytes':free,'disk_metric_available':disk_sample.returncode==0,
            'metrics_available':all(bool(metrics[n]) for n in METRICS if not n.startswith('http.server.requests'))}


def evaluate(current,previous,limits):
    alerts=[]
    if current['readiness']!='UP':alerts.append('READINESS_DOWN')
    if current['liveness']!='UP':alerts.append('LIVENESS_DOWN')
    if current['unhealthy_services']:alerts.append('CONTAINER_UNHEALTHY')
    if not current['metrics_available']:alerts.append('METRICS_UNAVAILABLE')
    if not current['disk_metric_available']:alerts.append('DISK_METRIC_UNAVAILABLE')
    if current['aggregate_memory_bytes']/1024**2>limits['aggregate_memory_mib'] or current['max_memory_percent']>limits['memory_limit_percent']:alerts.append('MEMORY_HIGH')
    if current['aggregate_cpu_percent']>limits['aggregate_cpu_percent']:alerts.append('CPU_HIGH')
    if current['disk_free_bytes']/1024**3<limits['disk_free_gib']:alerts.append('DISK_LOW')
    if current['hikari_max'] and current['hikari_active']/current['hikari_max']>=limits['hikari_utilization'] or current['hikari_pending']>0:alerts.append('DB_POOL_PRESSURE')
    # Rates are interval deltas, not diluted lifetime averages. Reset baseline
    # after JVM restart/counter reset; first sample has no rate alert.
    if previous and current['process_start_seconds']==previous['process_start_seconds']:
        count=current['http_count']-previous['http_count'];seconds=current['http_total_seconds']-previous['http_total_seconds'];errors=current['http_error_count']-previous['http_error_count']
        if count>=limits['minimum_requests'] and seconds>=0 and errors>=0:
            if seconds/count*1000>limits['http_mean_ms']:alerts.append('HTTP_LATENCY_HIGH')
            if errors/count>limits['http_error_rate']:alerts.append('HTTP_ERRORS_HIGH')
    return alerts


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--env-file',required=True);p.add_argument('--thresholds');p.add_argument('--watch',action='store_true');a=p.parse_args()
    limits=thresholds(a.thresholds);previous=None;failures=0
    while True:
        started=time.monotonic();cpu_started=time.process_time()
        try:
            current=sample(a.env_file);alerts=evaluate(current,previous,limits);previous=current
        except Exception:
            current={'time':datetime.now(timezone.utc).isoformat()};alerts=['MONITOR_SAMPLE_FAILED']
        failures=failures+1 if alerts else 0
        print(json.dumps({'sample':current,'alerts':alerts,'consecutive_failures':failures,'firing':bool(alerts) and (not a.watch or failures>=limits['consecutive_failures']),
                          'monitor_wall_seconds':round(time.monotonic()-started,3),'monitor_python_cpu_seconds':round(time.process_time()-cpu_started,3),'monitor_peak_rss_bytes':peak_rss()}),flush=True)
        if not a.watch:raise SystemExit(2 if alerts else 0)
        time.sleep(limits['interval_seconds'])


if __name__=='__main__':main()
