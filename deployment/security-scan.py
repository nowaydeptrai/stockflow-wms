"""Fresh-DB Trivy evidence, complete inventories, SBOMs and source-specific ledger.
No ignore files, severity lowering, publication or removal of prior scan evidence.
"""
import argparse
from datetime import datetime,timezone
import hashlib
import json
import os
from pathlib import Path
import subprocess
import time

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'backend/logs/phase139'
TRIVY=ROOT/'.temp/ci-tools'/('trivy.exe' if os.name=='nt' else 'trivy')


def run(args,output=None):
    p=subprocess.run([str(x) for x in args],capture_output=True,timeout=1200)
    if output:Path(output).write_bytes(p.stdout+p.stderr)
    if p.returncode:raise RuntimeError('Security operation failed; private output retained')
    return p.stdout


def scan(label,images,kind='runtime',sbom=False):
    records=[];metrics={}
    for name,ref in images.items():
        path=OUT/(label+'-'+name+'.json');started=time.monotonic()
        run([TRIVY,'--cache-dir',OUT/'trivy-cache','image','--scanners','vuln','--skip-db-update','--skip-java-db-update',
             '--format','json','--output',path,'--timeout','10m',ref],OUT/(label+'-'+name+'.log'))
        data=json.loads(path.read_text());assert data.get('Results')
        metrics[name]={'seconds':round(time.monotonic()-started,3),'image':ref,'image_id':data.get('Metadata',{}).get('ImageID')}
        for target in data['Results']:
            for v in target.get('Vulnerabilities',[]):
                records.append({'image':name,'image_ref':ref,'scope':kind,'target':target.get('Target'),'type':target.get('Type'),
                    'cve':v['VulnerabilityID'],'package':v['PkgName'],'installed':v['InstalledVersion'],'fixed':v.get('FixedVersion',''),
                    'severity':v['Severity'],'status':v.get('Status'),'title':v.get('Title'),
                    'source':v.get('PrimaryURL'), 'package_path':v.get('PkgPath'),
                    'layer':v.get('Layer',{}).get('Digest'),'applicability':'pending exact component/configuration review; not waived'})
        if sbom:
            run([TRIVY,'--cache-dir',OUT/'trivy-cache','image','--format','cyclonedx','--output',OUT/(label+'-'+name+'.cdx.json'),ref],OUT/(label+'-'+name+'-sbom.log'))
    counts={s:sum(r['severity']==s for r in records) for s in ('UNKNOWN','LOW','MEDIUM','HIGH','CRITICAL')}
    report={'timestamp_utc':datetime.now(timezone.utc).isoformat(),'kind':kind,'images':metrics,'counts':counts,
            'distinct_high_critical_cves':len({r['cve'] for r in records if r['severity'] in ('HIGH','CRITICAL')}),'findings':records}
    (OUT/(label+'-inventory.json')).write_text(json.dumps(report,indent=2))
    print(json.dumps({'scan':label,'counts':counts,'distinct_high_critical_cves':report['distinct_high_critical_cves']}))


def main():
    p=argparse.ArgumentParser();p.add_argument('action',choices=['prepare','before','after','build']);a=p.parse_args();OUT.mkdir(parents=True,exist_ok=True)
    if a.action=='prepare':
        prior=json.loads((ROOT/'backend/logs/phase137/bundle/container-audit.json').read_text())
        findings=prior['vulnerabilities'];assert sum(r['severity']=='CRITICAL' for r in findings)==7 and sum(r['severity']=='HIGH' for r in findings)==154
        assert len({r['id'] for r in findings if r['severity'] in ('HIGH','CRITICAL')})==69
        (OUT/'inherited-inventory.json').write_text(json.dumps(prior,indent=2))
        for stage in ('db','java-db'):run([TRIVY,'--cache-dir',OUT/'trivy-cache','image','--download-'+stage+'-only'],OUT/('download-'+stage+'.log'))
        for stage in ('db','java-db'):
            path=OUT/'trivy-cache'/stage/'metadata.json'
            if path.exists():(OUT/(stage+'-metadata.json')).write_bytes(path.read_bytes())
        refs={}
        for name,tag in {'jre':'eclipse-temurin:21-jre-alpine','nginx':'nginxinc/nginx-unprivileged:stable-alpine','postgres':'postgres:16-alpine','jdk':'eclipse-temurin:21-jdk-alpine','node':'node:24-alpine'}.items():
            data=run(['docker','buildx','imagetools','inspect',tag]);(OUT/(name+'-registry.txt')).write_bytes(data)
            digest=next(line.partition(':')[2].strip() for line in data.decode().splitlines() if line.startswith('Digest:'))
            ref=tag+'@'+digest;run(['docker','pull',ref],OUT/(name+'-pull.log'));refs[name]=ref
        (OUT/'resolved-images.json').write_text(json.dumps(refs,indent=2));print(json.dumps(refs,indent=2))
    elif a.action=='before':
        backend=json.loads((ROOT/'backend/logs/phase138/build-result.json').read_text())['image']
        scan('before',{'backend':backend,'frontend':'stockflow-frontend:phase132','migrator':'stockflow-migrator:phase133','postgres':'postgres:16@sha256:07abc3f43c9395b0bdbbab36bc25ddb0e8d83cd4fcafb5fb7d6abe14ff156dd8'},sbom=True)
    elif a.action=='build':
        refs={}
        runtime=json.loads((OUT/'candidate-images.json').read_text())
        for name,context,file,target,extra in [('backend','backend','backend/Dockerfile','build',[]),
            ('frontend','frontend','frontend/Dockerfile.production','build',[]),
            ('migrator','deployment/migration','deployment/migration/Dockerfile','compiler',['--build-arg','BACKEND_IMAGE='+runtime['backend']])]:
            tag=runtime[name]+'-build-stage'
            run(['docker','build','--target',target,'-f',file,'-t',tag,*extra,context],OUT/('build-stage-'+name+'-build.log'));refs[name]=tag
        scan('build-stage',refs,kind='build-only',sbom=True)
    else:
        images=json.loads((OUT/'candidate-images.json').read_text());scan('after',images,sbom=True)


if __name__=='__main__':main()
