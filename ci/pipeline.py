"""Bounded CI stages; only allowlisted sanitized JSON is eligible for upload.
No production credentials, publication, deployment or owner database access.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import shutil
import tempfile
import tarfile
import zipfile
import time
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'backend/logs/phase137/pipeline'
BUNDLE=OUT/'bundle'


def write(name,data):
    BUNDLE.mkdir(parents=True,exist_ok=True)
    (BUNDLE/name).write_text(json.dumps(data,indent=2)+'\n')


def run(args,cwd=ROOT,allowed=(0,),timeout=1800):
    started=time.monotonic()
    p=subprocess.run([str(a) for a in args],cwd=cwd,capture_output=True,timeout=timeout)
    # Never echo raw build/test/scanner output. Retain only private ignored logs.
    OUT.mkdir(parents=True,exist_ok=True)
    (OUT/('command-'+str(time.time_ns())+'.log')).write_bytes(p.stdout+p.stderr)
    if p.returncode not in allowed:raise RuntimeError('Stage failed; private log withheld: '+Path(str(args[0])).name)
    return p,round(time.monotonic()-started,3)


def tool(name):
    return Path(os.environ.get('CI_TOOLS_DIR',str(ROOT/'.temp/ci-tools')))/(name+('.exe' if os.name=='nt' else ''))


def reviewed_marker_fixture(row,file,history_repo=None):
    expected='backend/scripts/verification/verify-backend-image.py'
    if row.get('RuleID')!='private-key' or file!=expected or row.get('StartLine')!=39 or row.get('EndLine')!=39:return False
    if history_repo and row.get('Commit'):
        p=subprocess.run(['git','-C',str(history_repo),'show',row['Commit']+':'+expected],capture_output=True)
        if p.returncode:return False
        data=p.stdout
    else:
        data=(ROOT/expected).read_bytes()
    # Reviewed Phase13.1 verifier: four header-only marker literals on line39,
    # no key body. Any byte change requires review; no path-wide key suppression.
    return hashlib.sha256(data.replace(b'\r\n',b'\n')).hexdigest()=='eec36faac35ea2a1a7941757ec87a2154e2155ff12e46c90031d7271acdd90fa'


def backend(tests=None):
    wrapper=str(ROOT/'backend/mvnw.cmd') if os.name=='nt' else './mvnw'
    args=[wrapper,'-B','-ntp','verify','-DargLine=-Duser.timezone=UTC -Xmx1024m']
    if os.environ.get('CI_TEST_POSTGRES_IMAGE'):args.append('-Dstockflow.test.postgres-image='+os.environ['CI_TEST_POSTGRES_IMAGE'])
    if tests:args.append('-Dtest='+tests)
    _,duration=run(args,ROOT/'backend')
    counts={k:0 for k in ('tests','failures','errors','skipped')}
    for path in (ROOT/'backend/target/surefire-reports').glob('TEST-*.xml'):
        if tests and path.stem.rsplit('.',1)[-1] not in tests.split(','):continue
        suite=ET.parse(path).getroot()
        for key in counts:counts[key]+=int(suite.get(key,'0'))
    write('backend.json',dict(counts,seconds=duration,scope=tests or 'full regression including PostgreSQL Testcontainers'))
    if not counts['tests'] or any(counts[k] for k in ('failures','errors','skipped')):raise RuntimeError('Missing, skipped or failed backend tests')


def frontend(installed=False):
    node='node'
    steps=[('install',['npm','ci','--no-audit','--no-fund']),
           ('typecheck',[node,'node_modules/typescript/bin/tsc','-b']),
           ('lint',[node,'node_modules/eslint/bin/eslint.js','.']),
           ('unit',[node,'node_modules/vitest/vitest.mjs','run']),
           ('build',[node,'node_modules/vite/bin/vite.js','build']),
           ('browser-install',[node,'node_modules/@playwright/test/cli.js','install','chromium']),
           ('browser',[node,'node_modules/@playwright/test/cli.js','test','--config=playwright.ci.config.ts'])]
    measurements={}
    for name,args in steps:
        if installed and name=='install':continue
        if os.name=='nt' and args[0]=='npm':args[0]='npm.cmd'
        _,measurements[name]=run(args,ROOT/'frontend')
    write('frontend.json',{'stages':measurements,'browser':'Chromium; session/workspace/posting recovery fixtures; no production TLS bypass'})


def secrets_scan(history_repo):
    findings=[];statuses=[];reviewed=[]
    # Scan source, never generated private logs, dependencies or test output.
    # Git history is independently scanned without path exclusions.
    with tempfile.TemporaryDirectory(prefix='stockflow-source-scan-') as directory:
        source=Path(directory)
        ignored={'.git','.temp','node_modules','target','dist','logs','test-results','playwright-report','__pycache__'}
        for current,dirs,files in os.walk(ROOT):
            dirs[:]=[d for d in dirs if d not in ignored and not (Path(current)/d).is_symlink()]
            for name in files:
                file=Path(current)/name
                if file.is_symlink():continue
                destination=source/file.relative_to(ROOT);destination.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(file,destination)
        for mode,extra in [('history',['git',str(history_repo),'--log-opts=--all']),('current',['dir',str(source)])]:
            report=OUT/('gitleaks-'+mode+'.json');OUT.mkdir(parents=True,exist_ok=True)
            p,_=run([tool('gitleaks'),*extra,'--config',ROOT/'ci/gitleaks.toml','--redact=100','--ignore-gitleaks-allow','--no-banner','--report-format=json','--report-path',report],allowed=(0,1))
            rows=json.loads(report.read_text()) if report.exists() else []
            if p.returncode==1 and not rows:raise RuntimeError('Unexplained secret scanner failure')
            for row in rows:
                file=row.get('File','').replace('\\','/')
                prefix=str(source).replace('\\','/')+'/'
                if file.startswith(prefix):file=file[len(prefix):]
                metadata={'scope':mode,'File':file,**{k:row.get(k) for k in ('RuleID','StartLine','Commit')}}
                if reviewed_marker_fixture(row,file,history_repo if mode=='history' else None):reviewed.append(dict(metadata,classification='exact SHA-256 reviewed header-marker source; no key body'))
                else:findings.append(metadata)
    write('secrets.json',{'findings':findings,'reviewed_markers':reviewed,'historical_original_report':'unavailable; unresolved; not waived by a clean reachable-history scan'})
    if findings:raise RuntimeError('Secret scan findings; redacted metadata retained')


def images():
    import secrets
    prefix='stockflow-ci-'+secrets.token_hex(6)
    tags={key:prefix+':'+key for key in ('backend','frontend','migrator','postgres')}
    if os.environ.get('CI_TEST_POSTGRES_IMAGE'):tags['postgres']=os.environ['CI_TEST_POSTGRES_IMAGE']
    times={}
    for key,context,dockerfile,extra in [
        ('backend','backend','backend/Dockerfile',[]),
        ('frontend','frontend','frontend/Dockerfile.production',[]),
        ('migrator','deployment/migration','deployment/migration/Dockerfile',['--build-arg','BACKEND_IMAGE='+tags['backend']]),
        ('postgres','deployment/postgres','deployment/postgres/Dockerfile',[])]:
        if key=='postgres' and os.environ.get('CI_TEST_POSTGRES_IMAGE'):continue
        _,times[key]=run(['docker','build','-f',dockerfile,'-t',tags[key],*extra,context])
    metadata={}
    for key,tag in tags.items():
        p,_=run(['docker','image','inspect',tag]);item=json.loads(p.stdout)[0]
        metadata[key]={'tag':tag,'id':item['Id'],'bytes':item['Size']}
    (OUT/'images.json').write_text(json.dumps(metadata))
    stages={}
    for key,context,file,target,extra in [('backend','backend','backend/Dockerfile','build',[]),('frontend','frontend','frontend/Dockerfile.production','build',[]),
        ('migrator','deployment/migration','deployment/migration/Dockerfile','compiler',['--build-arg','BACKEND_IMAGE='+tags['backend']])]:
        tag=prefix+':'+key+'-build-stage'
        run(['docker','build','--target',target,'-f',file,'-t',tag,*extra,context]);stages['build_'+key]={'tag':tag,'scope':'build-only'}
    (OUT/'build-stages.json').write_text(json.dumps(stages))
    write('images.json',{'images':metadata,'build_seconds':times,'published':False})


def audit(only_database=False):
    # npm fails on High/Critical; no automatic fixes or lockfile rewrites.
    if not only_database:
        p,duration=run(['npm.cmd' if os.name=='nt' else 'npm','audit','--json','--audit-level=high'],ROOT/'frontend',allowed=(0,1))
        data=json.loads(p.stdout);write('npm-audit.json',{'seconds':duration,'counts':data.get('metadata',{}).get('vulnerabilities',{}),
            'advisories':[{'package':name,'severity':v.get('severity'),'range':v.get('range')} for name,v in data.get('vulnerabilities',{}).items()]})
        status=p.returncode
    else:
        counts=json.loads((BUNDLE/'npm-audit.json').read_text())['counts'];status=counts.get('high',0)+counts.get('critical',0)
    metadata={} if only_database else json.loads((OUT/'images.json').read_text())
    if only_database:
        metadata['postgres']=json.loads((OUT/'images.json').read_text())['postgres']
    elif (OUT/'build-stages.json').is_file():metadata.update(json.loads((OUT/'build-stages.json').read_text()))
    results=[v for v in json.loads((BUNDLE/'container-audit.json').read_text())['vulnerabilities'] if v['image']!='postgres'] if only_database else []
    for name,item in metadata.items():
        path=OUT/('trivy-'+name+'.json')
        result,seconds=run([tool('trivy'),'image','--scanners','vuln','--severity','UNKNOWN,LOW,MEDIUM,HIGH,CRITICAL',
            '--format','json','--output',path,'--timeout','10m',item['tag']],timeout=700)
        scan=json.loads(path.read_text())
        if not scan.get('Results'):raise RuntimeError('Empty vulnerability scan')
        for target in scan['Results']:
            for v in target.get('Vulnerabilities',[]):
                results.append({'image':name,'scope':item.get('scope','runtime'),'type':target.get('Type'),'id':v['VulnerabilityID'],
                    'package':v['PkgName'],'installed':v['InstalledVersion'],'fixed':v.get('FixedVersion'), 'severity':v['Severity']})
        if name=='backend' and not any(r.get('Type') in ('jar','pom') for r in scan['Results']):
            raise RuntimeError('Java dependency analysis missing')
    write('container-audit.json',{'vulnerabilities':results,'gate':'All High/Critical, including unfixed; no blanket exceptions'})
    if status or any(v['severity'] in ('HIGH','CRITICAL') for v in results):raise RuntimeError('Dependency/container security gate failed')


def package():
    # Explicit release payloads only; never raw logs, source, images or secrets.
    required=['backend.json','frontend.json','secrets.json','images.json','npm-audit.json','container-audit.json','smoke.json']
    if any(not (BUNDLE/n).is_file() for n in required):raise RuntimeError('Incomplete validation evidence')
    reports={n:json.loads((BUNDLE/n).read_text()) for n in required}
    if reports['backend.json'].get('scope')!='full regression including PostgreSQL Testcontainers' or reports['backend.json'].get('tests',0)<441:
        raise RuntimeError('Release assembly requires the full accepted backend regression gate')
    if reports['secrets.json'].get('findings') or any(v['severity'] in ('HIGH','CRITICAL') for v in reports['container-audit.json'].get('vulnerabilities',[])):
        raise RuntimeError('Security findings block release assembly')
    if any(reports['npm-audit.json'].get('counts',{}).get(s,0) for s in ('high','critical')) or any(reports['backend.json'].get(k,0) for k in ('errors','failures','skipped')):
        raise RuntimeError('Failed dependency/backend gate blocks release assembly')
    version=os.environ.get('CI_RELEASE_VERSION','v0.13.0-rc')
    if not re.fullmatch(r'v\d+\.\d+\.\d+(?:-[A-Za-z0-9.-]+)?',version):raise ValueError('Invalid release version')
    commit=os.environ.get('GITHUB_SHA','local-unpublished')
    if commit!='local-unpublished' and not re.fullmatch(r'[a-f0-9]{40}',commit):raise ValueError('Invalid commit')
    stem='stockflow-'+version+'-'+commit[:12]
    jar=ROOT/'backend/target/stockflow-0.0.1-SNAPSHOT.jar'
    with zipfile.ZipFile(jar) as archive:
        for name in archive.namelist():
            if name.startswith('BOOT-INF/classes/') and re.search(r'(?i)(?:\.pem|\.key|\.secret|\.credentials|\.pgpass|\.log)$|(?:^|/)\.env',name):
                raise RuntimeError('Prohibited release JAR resource')
    jar_name=stem+'.jar';frontend_name=stem+'-frontend.tar.gz'
    shutil.copyfile(jar,BUNDLE/jar_name)
    with tarfile.open(BUNDLE/frontend_name,'w:gz') as archive:
        for file in sorted((ROOT/'frontend/dist').rglob('*')):
            if file.is_symlink():raise RuntimeError('Symlink release input')
            if file.is_file():
                if file.suffix not in ('.html','.js','.css','.svg','.png','.webp','.ico','.woff','.woff2'):raise RuntimeError('Unexpected frontend release resource')
                archive.add(file,arcname=str(file.relative_to(ROOT/'frontend/dist')),recursive=False)
    write('candidate.json',{'version':version,'commit':commit,'delivery':'validated Java JAR and static frontend; no publication or deployment',
        'phase136':'CONDITIONAL PASS; encryption/offline/host-loss/schedule gates unresolved','historical_secret_findings':'unresolved'})
    allowed=set(required+['candidate.json',jar_name,frontend_name])
    if {p.name for p in BUNDLE.iterdir()}!=allowed:raise RuntimeError('Unexpected artifact path')
    if sum(p.stat().st_size for p in BUNDLE.iterdir())>100*1024*1024:raise RuntimeError('Artifact size exceeds 100 MiB')
    lines=[hashlib.sha256((BUNDLE/n).read_bytes()).hexdigest()+'  '+n for n in sorted(allowed)]
    (BUNDLE/'SHA256SUMS').write_text('\n'.join(lines)+'\n')
    print('Allowlisted checksummed release bundle prepared; nothing published or deployed')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('stage',choices=['backend','frontend','secrets','images','audit','package']);parser.add_argument('--tests');parser.add_argument('--installed',action='store_true');parser.add_argument('--database-only',action='store_true');parser.add_argument('--history-repo',default=str(ROOT));args=parser.parse_args()
    try:
        if args.stage=='backend':backend(args.tests)
        elif args.stage=='frontend':frontend(args.installed)
        elif args.stage=='secrets':secrets_scan(args.history_repo)
        elif args.stage=='audit':audit(args.database_only)
        else:globals()[args.stage]()
        print(args.stage+': PASS')
    except Exception as error:
        print(args.stage+': FAIL ('+type(error).__name__+'); see private local logs; no raw logs uploaded',file=sys.stderr);sys.exit(1)
