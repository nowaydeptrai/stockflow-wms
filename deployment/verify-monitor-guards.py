"""Pure operational alert/threshold checks; no Docker, owner DB or network calls."""
import json
from pathlib import Path
import tempfile
from monitor import ROOT,thresholds,evaluate

limits=thresholds(None);checks={}
good={'readiness':'UP','liveness':'UP','unhealthy_services':0,'metrics_available':True,'disk_metric_available':True,
      'aggregate_memory_bytes':400*1024**2,'aggregate_cpu_percent':1,'max_memory_percent':40,
      'disk_free_bytes':10*1024**3,'hikari_max':5,'hikari_active':0,'hikari_pending':0,
      'http_count':100,'http_total_seconds':1,'http_error_count':0,'process_start_seconds':1}


def check(name,value):
    checks[name]=bool(value)
    if not value:raise AssertionError(name)


check('healthy_sample_no_alert',evaluate(good,None,limits)==[])
for name,changes,expected in [
    ('readiness_failure',{'readiness':'DOWN'},'READINESS_DOWN'),
    ('liveness_failure',{'liveness':'DOWN'},'LIVENESS_DOWN'),
    ('container_failure',{'unhealthy_services':1},'CONTAINER_UNHEALTHY'),
    ('metrics_failure',{'metrics_available':False},'METRICS_UNAVAILABLE'),
    ('disk_metric_failure',{'disk_metric_available':False},'DISK_METRIC_UNAVAILABLE'),
    ('memory_pressure',{'max_memory_percent':99},'MEMORY_HIGH'),
    ('cpu_pressure',{'aggregate_cpu_percent':200},'CPU_HIGH'),
    ('disk_pressure',{'disk_free_bytes':1024**3},'DISK_LOW'),
    ('pool_pressure',{'hikari_pending':1},'DB_POOL_PRESSURE')]:
    check(name,expected in evaluate(dict(good,**changes),None,limits))
later=dict(good,http_count=120,http_total_seconds=41,http_error_count=4)
check('interval_latency_and_error_alerts',set(evaluate(later,good,limits))=={'HTTP_LATENCY_HIGH','HTTP_ERRORS_HIGH'})
check('counter_reset_has_no_false_rate_alert',evaluate(dict(good,http_count=1,http_total_seconds=0.1),later,limits)==[])
check('new_jvm_resets_rate_baseline',evaluate(dict(later,process_start_seconds=2),good,limits)==[])
check('low_volume_does_not_trigger_rate_alert',evaluate(dict(good,http_count=101,http_total_seconds=100,http_error_count=1),good,limits)==[])
with tempfile.TemporaryDirectory(prefix='stockflow-monitor-guards-') as directory:
    file=Path(directory)/'thresholds.json'
    for name,changes in [('unknown_key',{'unexpected':1}),('fast_interval',{'interval_seconds':0.1}),('invalid_ratio',{'http_error_rate':2}),('nan_limit',{'aggregate_memory_mib':float('nan')}),('unbounded_failures',{'consecutive_failures':999})]:
        file.write_text(json.dumps(dict(limits,**changes)))
        try:thresholds(file)
        except ValueError:check(name+'_refused',True)
        else:check(name+'_refused',False)
out=ROOT/'backend/logs/phase138';out.mkdir(parents=True,exist_ok=True)
(out/'monitor-guard-result.json').write_text(json.dumps(checks,indent=2));print(json.dumps(checks,indent=2))
