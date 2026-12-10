"""Offline adversarial bootstrap checks; no real downloads or installed-tool writes."""
import base64
import hashlib
import io
import json
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile
import unittest

ROOT = Path(__file__).resolve().parent.parent


class BootstrapTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix='stockflow-pnpm-bootstrap-test-')
        self.addCleanup(self.temp.cleanup)
        self.folder = Path(self.temp.name)
        shutil.copy2(ROOT/'frontend/docker/install-pnpm.cjs', self.folder/'install-pnpm.cjs')
        self.destination = self.folder/'tool'

    def rejected(self, archive, integrity=None):
        entry = {'name': 'pnpm', 'url': 'https://registry.npmjs.org/pnpm/-/fixture.tgz',
                 'integrity': integrity or 'sha512-'+base64.b64encode(hashlib.sha512(archive).digest()).decode()}
        lock = {'version': '12.28.0', 'distribution': entry, 'sourceInventory': entry,
                'platforms': {key: entry for key in ('win32-x64', 'linux-x64', 'linux-x64-musl', 'darwin-arm64')}}
        (self.folder/'pnpm-toolchain.json').write_text(json.dumps(lock))
        (self.folder/'archive').write_bytes(archive)
        (self.folder/'mock.cjs').write_text('''
const {EventEmitter}=require('node:events');
require('node:https').get=(_url, callback)=>{
  const request=new EventEmitter();request.setTimeout=()=>request;
  process.nextTick(()=>{
    const response=new EventEmitter();response.statusCode=200;
    callback(response);
    response.emit('data',require('node:fs').readFileSync(__dirname+'/archive'));
    response.emit('end');
  });return request;
};
''')
        result = subprocess.run(['node', '--require', str(self.folder/'mock.cjs'),
                                 str(self.folder/'install-pnpm.cjs'), str(self.destination)],
                                capture_output=True, timeout=30)
        self.assertEqual(result.returncode, 1)
        self.assertEqual(result.stderr.decode().strip(), 'Pinned pnpm bootstrap failed; no fallback')
        self.assertEqual(result.stdout, b'')

    def test_integrity_mismatch_prevents_extraction(self):
        self.rejected(b'tampered-sensitive-sentinel', 'sha512-invalid')
        self.assertFalse(self.destination.exists())

    def test_verified_archive_with_traversal_is_rejected(self):
        archive = io.BytesIO()
        with tarfile.open(fileobj=archive, mode='w:gz') as bundle:
            member = tarfile.TarInfo('package/../escape')
            member.size = 1
            bundle.addfile(member, io.BytesIO(b'x'))
        self.rejected(archive.getvalue())
        self.assertFalse(self.destination.exists())
        self.assertFalse((self.folder/'escape').exists())

    def test_existing_installation_is_not_overwritten(self):
        self.destination.mkdir()
        marker = self.destination/'existing-evidence'
        marker.write_text('preserve')
        self.rejected(b'unused')
        self.assertEqual(marker.read_text(), 'preserve')


if __name__ == '__main__':
    unittest.main()
