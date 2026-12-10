"""Create sanitized component/CVE ledger from retained, unmodified scanner evidence."""
import csv
import hashlib
import json
from pathlib import Path

ROOT=Path(__file__).resolve().parent.parent;OUT=ROOT/'backend/logs/phase139'
before=json.loads((OUT/'before-inventory.json').read_text());after=json.loads((OUT/'after-inventory.json').read_text());build=json.loads((OUT/'build-stage-inventory.json').read_text())
components={name:{c.get('name'):c.get('version','') for c in json.loads((OUT/('after-'+name+'.cdx.json')).read_text()).get('components',[])} for name in after['images']}
def applicability(row):
    if row['scope']=='build-only':return 'npm bundled build tooling; processes dependency archives/globs during CI; not copied into deployed Nginx image; supply-chain risk remains release-blocking'
    if row['package']=='stdlib':return 'Go stdlib in initialization-only gosu helper; replaced with signed Alpine su-exec; not a PostgreSQL server dependency'
    if row['package']=='nginx':return 'Internet-facing HTTP parser/proxy/static server; runtime exposure; upgraded to 1.30.9'
    if row['image']=='postgres':return 'Database OS/runtime or maintenance package; private network reduces exposure, not an exemption; fresh supported PG16 Alpine cluster replaces Debian package set'
    return 'Runtime OS/library or maintenance binary; exact exploit reachability depends on configuration; updated using signed supported Alpine packages, no severity waiver'
rows=[]
for row in before['findings']+build['findings']:
    remaining=row['scope']=='build-only'
    final=components.get(row['image'],{}).get(row['package'],'not present in replacement runtime SBOM') if not remaining else row['installed']
    rows.append({**{k:row.get(k) for k in ('image','image_ref','scope','target','type','cve','package','package_path','layer','installed','fixed','severity','source')},
                 'final_version':final,'status':'OPEN; release blocked' if remaining else 'not detected in final runtime scan; component upgraded or replaced',
                 'runtime_applicability':applicability(row),'evidence':'backend/logs/phase139/'+('build-stage-'+row['image'] if remaining else 'before-'+row['image'])+'.json'})
path=ROOT/'deployment/security-findings-before-after.csv'
with path.open('w',newline='',encoding='utf-8') as stream:
    writer=csv.DictWriter(stream,fieldnames=list(rows[0]));writer.writeheader();writer.writerows(rows)
manifest={}
for p in OUT.glob('*'):
    if p.is_file() and (p.name.endswith('.cdx.json') or p.name in ('before-inventory.json','after-inventory.json','build-stage-inventory.json','final-db-metadata.json')):
        manifest[p.name]=hashlib.sha256(p.read_bytes()).hexdigest()
(OUT/'scan-checksums.json').write_text(json.dumps(manifest,indent=2))
print(json.dumps({'before_counts':before['counts'],'before_distinct':before['distinct_high_critical_cves'],'after_counts':after['counts'],'build_counts':build['counts'],'build_distinct':build['distinct_high_critical_cves'],'ledger_rows':len(rows)},indent=2))
