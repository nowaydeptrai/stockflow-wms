"""Install reviewed scanner/linter binaries from immutable SHA-256 lock entries."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import tarfile
import urllib.request
import zipfile


def main():
    p=argparse.ArgumentParser();p.add_argument('--dest',required=True);p.add_argument('tools',nargs='+');a=p.parse_args()
    lock=json.loads(Path(__file__).with_name('tools.lock.json').read_text())
    platform='windows' if os.name=='nt' else 'linux'
    dest=Path(a.dest).resolve();dest.mkdir(parents=True,exist_ok=True)
    for tool in a.tools:
        item=lock[tool][platform];name=tool+('.exe' if os.name=='nt' else '')
        data=urllib.request.urlopen(item['url'],timeout=120).read()
        if hashlib.sha256(data).hexdigest()!=item['sha256']:raise RuntimeError('Tool checksum mismatch')
        if item['url'].endswith('.zip'):
            with zipfile.ZipFile(io.BytesIO(data)) as archive:binary=archive.read(name)
        else:
            with tarfile.open(fileobj=io.BytesIO(data),mode='r:gz') as archive:binary=archive.extractfile(name).read()
        (dest/name).write_bytes(binary);(dest/name).chmod(0o755)
        print(tool+': verified '+lock[tool]['version'])


if __name__=='__main__':main()
