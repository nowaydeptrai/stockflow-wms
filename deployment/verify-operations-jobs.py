"""Explicit isolated-demo integration, new protected scratch/storage only.
Never restores/deletes a database, rotates keys or installs scheduled tasks.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import secrets
import shutil
import ssl
import subprocess
from unittest.mock import patch

import operations_jobs as jobs
from preflight import ROOT, load_configuration, validate


def main():
    env_file = ROOT/'deployment/.env.demo.local'
    values = load_configuration(env_file)
    command, environment = validate(env_file, runtime_inputs=False)
    p = subprocess.run(command+['ps','-q','postgres'],env=environment,capture_output=True,timeout=30)
    if p.returncode:
        raise ValueError('Cannot select demo target')
    container = p.stdout.decode().strip()
    demo = next(Path(os.environ['LOCALAPPDATA']).glob('StockFlowDemo-'+values['PROD_PROJECT_NAME'].removeprefix('stockflow-prod-demo-')))
    root = jobs.database.protected(Path(os.environ['LOCALAPPDATA'])/('StockFlowTask13Closure-'+secrets.token_hex(6)),create=True)
    for name in ['configuration','state','work','encrypted','failure-fixtures']:
        jobs.database.protected(root/name,create=True)
    certificate = demo/'recovery-keys/recovery.crt'
    config = {'schema':1,'env_file':str(env_file),'container':container,'database':'stockflow',
              **{name:str(root/name) for name in ['state','work','encrypted']},
              'certificate':str(certificate),'certificate_sha256':jobs.cms.sha(certificate),
              'key':str(demo/'recovery-keys/recovery.key'),'password_file':str(demo/'passphrases/recovery-passphrase'),
              'keep':2,'retention_mode':'preserve','backup_max_age_hours':24,'tls_warning_hours':48}
    config_path = root/'configuration/demo-jobs.local.json'
    config_path.write_text(json.dumps(config,indent=2))
    evidence = ROOT/'backend/logs/task13-closure'
    evidence.mkdir(exist_ok=True)
    (evidence/('operations-attempt-'+root.name+'.json')).write_text(json.dumps({'root':str(root),'config':str(config_path),'status':'started'},indent=2))
    c = jobs.configuration(config_path)
    results = {}
    for index in range(3):
        result = jobs.execute('backup', config_path)
        results['backup_'+str(index+1)] = result
        print('backup generation '+str(index+1)+': '+result['status'],flush=True)
        if result['status'] != 'PASS':
            raise ValueError('Actual encrypted backup job failed')
    results['retention'] = len(jobs.ledger(c)['generations']) == 3
    if not results['retention']:
        raise ValueError('Encrypted preservation failed')
    entry = jobs.ledger(c)['generations'][0]
    manifest, ciphertext = jobs.encrypted_pair(c, entry)
    fixture = root/'failure-fixtures'
    wrong = fixture/'wrong-passphrase'
    wrong.write_text(secrets.token_urlsafe(32))
    def rejects(name, operation):
        try:
            operation()
        except Exception:
            results[name] = 'REJECTED'
        else:
            raise ValueError('Failure guard accepted invalid input')
    rejects('wrong_passphrase', lambda: jobs.cms.unseal(manifest, root/'wrong-pass-output', c['key'], wrong, c['certificate']))
    copied_manifest = fixture/manifest.name
    copied_cipher = fixture/ciphertext.name
    shutil.copyfile(manifest,copied_manifest)
    payload = bytearray(ciphertext.read_bytes())
    payload[-1] ^= 1
    copied_cipher.write_bytes(payload)
    # Match the untrusted outer hash: actual GCM/signature authentication must fail.
    forged = json.loads(copied_manifest.read_text())
    forged['sha256'] = jobs.cms.sha(copied_cipher)
    copied_manifest.write_text(json.dumps(forged))
    rejects('tampered_ciphertext_with_matching_outer_hash', lambda: jobs.cms.unseal(copied_manifest, root/'tamper-output', c['key'], c['password_file'], c['certificate']))
    with jobs.exclusive(c['state']):
        rejects('overlap', lambda: jobs.backup_job(c))
    results['monitor'] = jobs.execute('monitor', config_path)
    results['watchdog'] = jobs.execute('watchdog', config_path)
    with patch.object(jobs.ssl._ssl,'_test_decode_cert',return_value={'notAfter':'Jan 1 00:00:00 2020 GMT'}):
        results['expired_tls_alert_fixture'] = 'TLS_EXPIRED' in jobs.watchdog(c)['alerts']
    with patch.object(jobs,'ledger',return_value={'generations':[]}):
        results['missing_backup_alert_fixture'] = 'BACKUP_MISSING' in jobs.watchdog(c)['alerts']
    healthy = results['monitor']['status']=='PASS' and results['watchdog']['status']=='PASS'
    if not healthy or not results['expired_tls_alert_fixture'] or not results['missing_backup_alert_fixture']:
        raise ValueError('Operational acceptance failed')
    # Same protected directory; contains only path references, no credential values.
    proof = {'schema':1,'config_sha256':jobs.cms.sha(config_path),'verified_utc':jobs.stamp(),
             'backup':'PASS','monitor':'PASS','watchdog':'VERIFIED','crypto_failure_guards':'PASS',
             'scope':'manual same-host integration; not unattended or independent recovery'}
    proof_path = root/'configuration/local-verification.json'
    proof_path.write_text(json.dumps(proof,indent=2))
    out = ROOT/'backend/logs/task13-closure'
    out.mkdir(exist_ok=True)
    suffix = secrets.token_hex(6)
    # A new verification must never replace a historical instance/result record.
    instance_path = out/('operations-instance-'+suffix+'.local.json')
    with instance_path.open('x') as stream:
        json.dump({'root':str(root),'config':str(config_path),'proof':str(proof_path)},stream,indent=2)
    with (out/('operations-integration-'+suffix+'.json')).open('x') as stream:
        json.dump({'results':results,'proof':proof},stream,indent=2)
    print(json.dumps({'status':'PASS','backup_generations_executed':3,'encrypted_retained':3,
                      'real_wrong_passphrase_rejected':True,'real_ciphertext_authentication_rejected':True,
                      'instance_record':instance_path.name,
                      'scope':'manual same-host only; no independent custody or unattended acceptance'}))


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--execute',action='store_true')
    if not p.parse_args().execute:
        p.error('Explicit isolated-demo verification required')
    try:
        main()
    except Exception as error:
        raise SystemExit('Operations integration failed: '+type(error).__name__+'; details withheld')
