"""Safe failure/success counts only; never dump raw scanner/test/log payloads."""
import json
import os
from pathlib import Path

folder=Path(__file__).resolve().parent.parent/'backend/logs/phase137/pipeline/bundle'
summary={}
for name in ('maven-bootstrap-configuration', 'maven-bootstrap-cold', 'maven-bootstrap-warm', 'maven-bootstrap', 'maven-cache-size', 'pipeline'):
    path=folder.parent/'diagnostics'/(name+'.json')
    if path.is_file():
        try:summary[name]=json.loads(path.read_text(encoding='utf-8'))
        except (ValueError,OSError):summary[name]={'status':'unavailable','reason':'invalid_diagnostics'}
diagnostics=folder.parent/'diagnostics/backend.json'
if diagnostics.is_file():
    try:summary['backend-diagnostics']=json.loads(diagnostics.read_text(encoding='utf-8'))
    except (ValueError,OSError):summary['backend-diagnostics']={'status':'unavailable','reason':'invalid_diagnostics'}
for name in ('backend','frontend','secrets','container-audit','npm-audit','audit-status','smoke'):
    path=folder/(name+'.json')
    if not path.is_file():summary[name]='not completed';continue
    data=json.loads(path.read_text())
    if name=='backend':summary[name]={k:data.get(k) for k in ('tests','failures','errors','skipped')}
    elif name=='frontend':summary[name]={'completed_stages':len(data.get('stages',{}))}
    elif name=='secrets':summary[name]={'findings':len(data.get('findings',[])),'historical_original_report':'unresolved'}
    elif name=='container-audit':summary[name]={s:sum(v['severity']==s for v in data.get('vulnerabilities',[])) for s in ('UNKNOWN','LOW','MEDIUM','HIGH','CRITICAL')}
    elif name=='npm-audit':summary[name]=data.get('counts',{})
    elif name=='audit-status':summary[name]={k:data.get(k) for k in ('status','reason','component','blocked_components','counts','scans',
        'blocking_findings_total','blocking_findings_preview','blocking_findings_preview_truncated',
        'npm_blocking_packages_total','npm_blocking_packages_preview')}
    else:summary[name]={'passed_checks':sum(data.get('checks',{}).values())}
text=json.dumps(summary,indent=2)
print(text)
if os.environ.get('GITHUB_STEP_SUMMARY'):
    with open(os.environ['GITHUB_STEP_SUMMARY'],'a') as stream:stream.write('CI validation counts (no raw logs)\n\n```json\n'+text+'\n```\n')
