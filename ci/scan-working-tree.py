"""LOCAL ONLY: scan all publication-eligible current files, excluding owner ignores."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from pipeline import reviewed_marker_fixture

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'backend/logs/phase137'
paths=subprocess.check_output(['git','-c','safe.directory='+str(ROOT),'ls-files','-z','--cached','--others','--exclude-standard'],cwd=ROOT).decode().split('\0')
with tempfile.TemporaryDirectory(prefix='stockflow-publication-scan-') as directory:
    folder=Path(directory);count=0
    for name in paths:
        if not name:continue
        source=ROOT/name
        if source.is_symlink():raise RuntimeError('Publication symlink refused')
        if not source.is_file():continue
        target=folder/name;target.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(source,target);count+=1
    tool=ROOT/'.temp/ci-tools'/('gitleaks.exe' if os.name=='nt' else 'gitleaks')
    report=OUT/'current-tree-raw.json'
    p=subprocess.run([str(tool),'dir',str(folder),'--config',str(ROOT/'ci/gitleaks.toml'),'--redact=100','--ignore-gitleaks-allow','--no-banner','--report-format=json','--report-path',str(report)],capture_output=True)
    rows=json.loads(report.read_text()) if report.exists() else []
    findings=[];reviewed=[]
    for row in rows:
        raw=row['File'].replace('\\','/');prefix=str(folder).replace('\\','/')+'/'
        file=raw.removeprefix(prefix);item={'file':file,'line':row['StartLine'],'rule':row['RuleID']}
        if reviewed_marker_fixture(row,file):reviewed.append(dict(item,classification='exact source SHA-256, header-only scanner marker list'))
        else:findings.append(item)
    if p.returncode not in (0,1) or p.returncode==1 and not rows:raise RuntimeError('Scanner execution failure')
    result={'publication_files':count,'exit_code':0 if not findings else 1,'scanner_raw_exit':p.returncode,'reviewed_markers':reviewed,'findings':findings,'historical_original_findings':'still unresolved'}
    (OUT/'current-tree-result.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
    if findings:raise SystemExit(1)
