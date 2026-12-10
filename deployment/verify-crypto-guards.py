"""Crypto-only dummy-content guards; real PostgreSQL restore is a separate drill."""
import json
import os
from pathlib import Path
import secrets
import shutil
import tempfile
from backup import protected,migration_hash
from backup_crypto import keygen,seal,unseal,sha

ROOT=Path(__file__).resolve().parent.parent;OUT=ROOT/'backend/logs/phase139';checks={}
folder=Path(tempfile.mkdtemp(prefix='stockflow-crypto-139-'))


def check(name,value):
    checks[name]=bool(value)
    if not value:raise AssertionError(name)


def reject(name,callback):
    try:callback()
    except (RuntimeError,ValueError,FileNotFoundError,FileExistsError):check(name,True)
    else:check(name,False)


try:
    passwords=protected(folder/'passwords',create=True);password=passwords/'password';password.write_text(secrets.token_urlsafe(32));password.chmod(0o400)
    wrong=passwords/'wrong';wrong.write_text(secrets.token_urlsafe(32));wrong.chmod(0o400)
    keys=folder/'keys';keygen(keys,password);keys2=folder/'keys2';keygen(keys2,password)
    reject('existing_key_generation_refused',lambda:keygen(keys,password))
    data=protected(folder/'data',create=True);archive=data/'20261210T000000Z-123456789abc.dump';archive.write_bytes(b'crypto-only synthetic content; not a PostgreSQL archive\n'*1024)
    manifest=archive.with_suffix('.json');m={'format':1,'postgres_major':16,'migration_sha256':migration_hash(),'archive':archive.name,'sha256':sha(archive),'bytes':archive.stat().st_size}
    manifest.write_text(json.dumps(m));sealed,envelope=seal(manifest,keys/'recovery.crt',keys/'recovery.key',password)
    reject('existing_envelope_refused',lambda:seal(manifest,keys/'recovery.crt',keys/'recovery.key',password))
    restored=unseal(sealed,folder/'good',keys/'recovery.key',password,keys/'recovery.crt')
    check('signed_encrypted_round_trip',sha(restored.with_suffix('.dump'))==m['sha256'])
    reject('wrong_password_rejected',lambda:unseal(sealed,folder/'badpass',keys/'recovery.key',wrong,keys/'recovery.crt'))
    reject('wrong_private_key_rejected',lambda:unseal(sealed,folder/'badkey',keys2/'recovery.key',password,keys/'recovery.crt'))
    reject('untrusted_certificate_rejected',lambda:unseal(sealed,folder/'badcert',keys/'recovery.key',password,keys2/'recovery.crt'))
    check('no_plaintext_published_after_auth_failures',all(not list((folder/name).glob('*.dump')) for name in ('badpass','badkey','badcert')))
    ciphertext=data/envelope['ciphertext'];original=ciphertext.read_bytes();text=sealed.read_text()
    ciphertext.write_bytes(original[:-1]+bytes([original[-1]^1]));value=json.loads(text);value['sha256']=sha(ciphertext);sealed.write_text(json.dumps(value))
    reject('gcm_tamper_even_with_matching_outer_sha_rejected',lambda:unseal(sealed,folder/'tamper',keys/'recovery.key',password,keys/'recovery.crt'))
    ciphertext.write_bytes(original);value=json.loads(text);value['backup_manifest']['migration_sha256']='0'*64;sealed.write_text(json.dumps(value))
    reject('signed_inner_manifest_blocks_outer_forgery',lambda:unseal(sealed,folder/'forgery',keys/'recovery.key',password,keys/'recovery.crt'))
    check('source_plaintext_unchanged',sha(archive)==m['sha256'])
finally:
    if os.name=='nt':
        for path in folder.rglob('*'):
            if path.is_file() and not path.is_symlink():path.chmod(0o600)
    shutil.rmtree(folder)
    (OUT/'crypto-guard-result.json').write_text(json.dumps(checks,indent=2));print(json.dumps(checks,indent=2))
