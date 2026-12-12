"""Targeted policy, fixture-exception, checksum and release-gate failure tests."""
import contextlib
import importlib.util
import io
import json
import os
from pathlib import Path
import runpy
import shutil
import subprocess
import sys
import tempfile
import time
from unittest.mock import patch

ROOT=Path(__file__).resolve().parent.parent
checks={}


def require(name,value):
    checks[name]=bool(value)
    if not value:raise AssertionError(name)


with tempfile.TemporaryDirectory(prefix='stockflow-ci-guards-') as directory:
    folder=Path(directory)
    (folder/'ci').mkdir();shutil.copytree(ROOT/'.github',folder/'.github')
    for name in ('frontend/package.json','frontend/docker/pnpm-toolchain.json'):
        target=folder/name;target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(ROOT/name,target)
    script=folder/'ci/validate-policy.py';shutil.copy2(ROOT/'ci/validate-policy.py',script)
    def policy():return subprocess.run([sys.executable,str(script)],capture_output=True).returncode
    require('valid_workflows_pass_policy',policy()==0)
    workflow=folder/'.github/workflows/ci.yml';original=workflow.read_text()
    for name,bad in [('mutable_action',original.replace('d23441a48e516b6c34aea4fa41551a30e30af803','v6')),
                     ('write_permission',original.replace('contents: read','contents: write')),
                     ('privileged_pr',original+'\npull_request_target:\n'),
                     ('legacy_npm_install',original.replace('"$CI_TOOLS_DIR/pnpm/pnpm" install --frozen-lockfile','npm ci')),
                     ('closure_operations_tests_omitted',original.replace('python3 -m unittest discover -s deployment -p test_operations_jobs.py','')),
                     ('closure_ca_tests_omitted',original.replace('python3 -m unittest discover -s deployment -p test_demo_ca.py','')),
                     ('windowless_tests_omitted',original.replace('python3 -m unittest discover -s deployment -p test_windowless_jobs.py','')),
                     ('documentation_links_omitted',original.replace('python3 ci/check-doc-links.py','')),
                     ('documentation_link_tests_omitted',original.replace('python3 -m unittest discover -s ci -p test_doc_links.py','')),
                     ('maven_bootstrap_omitted',original.replace('python3 ci/maven_bootstrap.py install --diagnose-wrapper','')),
                     ('maven_warm_verification_omitted',original.replace('python3 ci/maven_bootstrap.py warm','')),
                     ('maven_unbounded_cache',original.replace('${{ runner.temp }}/stockflow-maven/archive','~/.m2')),
                     ('unbounded_timeout',original.replace('timeout-minutes:','unbounded:'))]:
        workflow.write_text(bad);require(name+'_refused',policy()!=0)
    workflow.write_text(original)
    scanner=Path(os.environ.get('CI_TOOLS_DIR',str(ROOT/'.temp/ci-tools')))/('gitleaks.exe' if os.name=='nt' else 'gitleaks')
    source=folder/'source';file=source/'frontend/src/features/auth/session.test.ts';file.parent.mkdir(parents=True)
    fixture_uuid='4d4b852c-'+'c6f4-4289-aae8-e076ed4f295b'
    file.write_text("const key = '"+fixture_uuid+"'\n")
    args=[str(scanner),'dir',str(source),'--config',str(ROOT/'ci/gitleaks.toml'),'--redact=100','--no-banner']
    require('exact_public_fixture_allowed',subprocess.run(args,capture_output=True).returncode==0)
    file.rename(source/'different-file.ts')
    require('same_value_outside_exact_file_detected',subprocess.run(args,capture_output=True).returncode==1)
    # Replacing a binary download with arbitrary bytes fails before extraction.
    with patch('sys.argv',['install-tools.py','--dest',str(folder/'tools'),'actionlint']),patch('urllib.request.urlopen',return_value=io.BytesIO(b'tampered-download')):
        try:runpy.run_path(str(ROOT/'ci/install-tools.py'),run_name='__main__')
        except RuntimeError:require('binary_checksum_tamper_refused',not list((folder/'tools').glob('*')))
        else:require('binary_checksum_tamper_refused',False)
    env={'GH_REPO':'example/repository','CANDIDATE_SHA':'a'*40,'GH_TOKEN':'fixture'}
    valid={'protection_rules':[{'type':'required_reviewers','reviewers':[{'id':1}],'prevent_self_review':True}],'can_admins_bypass':False}
    for name,body,expected in [('approved_environment',valid,True),('missing_reviewers',{'protection_rules':[]},False),
                               ('admin_bypass',dict(valid,can_admins_bypass=True),False),
                               ('self_review',{'protection_rules':[{'type':'required_reviewers','reviewers':[{'id':1}],'prevent_self_review':False}],'can_admins_bypass':False},False)]:
        with patch.dict(os.environ,env),patch('urllib.request.urlopen',return_value=io.BytesIO(json.dumps(body).encode())),contextlib.redirect_stdout(io.StringIO()):
            try:runpy.run_path(str(ROOT/'ci/release-gate.py'),run_name='__main__');passed=True
            except SystemExit:passed=False
        require(name+'_gate_behavior',passed==expected)
    spec=importlib.util.spec_from_file_location('pipeline_guard',ROOT/'ci/pipeline.py');module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    row={'RuleID':'private-key','StartLine':39,'EndLine':39}
    marker_path='backend/scripts/verification/verify-backend-image.py'
    require('exact_reviewed_header_marker_classified',module.reviewed_marker_fixture(row,marker_path))
    fixture_root=folder/'marker-source';fixture_file=fixture_root/marker_path;fixture_file.parent.mkdir(parents=True)
    fixture_file.write_bytes((ROOT/marker_path).read_bytes()+b'\n# changed input\n')
    module.ROOT=fixture_root
    require('modified_marker_source_not_waived',not module.reviewed_marker_fixture(row,marker_path))
    module.ROOT=ROOT
    module.BUNDLE=folder/'bundle';module.BUNDLE.mkdir()
    reports={'backend.json':{'scope':'representative subset','tests':13},'frontend.json':{},'secrets.json':{'findings':[]},
             'images.json':{},'npm-audit.json':{'counts':{}},'container-audit.json':{'vulnerabilities':[],'complete':True},
             'audit-status.json':{'status':'PASS'},'smoke.json':{}}
    for name,data in reports.items():(module.BUNDLE/name).write_text(json.dumps(data))
    try:module.package()
    except RuntimeError:require('subset_regression_cannot_release',True)
    else:require('subset_regression_cannot_release',False)
    (module.BUNDLE/'backend.json').write_text(json.dumps({'scope':'full regression including PostgreSQL Testcontainers','tests':441}))
    (module.BUNDLE/'container-audit.json').write_text(json.dumps({'vulnerabilities':[{'severity':'CRITICAL'}],'complete':True}))
    try:module.package()
    except RuntimeError:require('critical_finding_cannot_release',True)
    else:require('critical_finding_cannot_release',False)

out=ROOT/'backend/logs/phase137';out.mkdir(parents=True,exist_ok=True)
(out/('guard-result-'+str(time.time_ns())+'.json')).write_text(json.dumps(checks,indent=2));print(json.dumps(checks,indent=2))
