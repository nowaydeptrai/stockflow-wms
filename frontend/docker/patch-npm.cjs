// Compatible patches to npm's build-only dependencies; never copied to runtime.
// Registry tarball SHA-512 values are locked alongside exact patch versions.
const fs = require('node:fs');
const https = require('node:https');
const crypto = require('node:crypto');
const { execFileSync } = require('node:child_process');
const patches = require('./npm-build-patches.json');
async function main() {
  const root = '/usr/local/lib/node_modules/npm/node_modules';
  for (const [name, patch] of Object.entries(patches)) {
    const existing = require(`${root}/${name}/package.json`);
    if (existing.version.split('.').slice(0, 2).join('.') !== patch.version.split('.').slice(0, 2).join('.')) throw Error('Patch must remain in the same minor version');
    const bytes = await new Promise((resolve, reject) => {
      https.get(patch.url, r => {
        if (r.statusCode !== 200) { r.resume(); reject(Error('Registry response')); return; }
        const chunks = []; r.on('data', x => chunks.push(x)); r.on('end', () => resolve(Buffer.concat(chunks))); r.on('error', reject);
      }).on('error', reject);
    });
    if ('sha512-' + crypto.createHash('sha512').update(bytes).digest('base64') !== patch.integrity) throw Error('Tarball integrity mismatch');
    const staging = fs.mkdtempSync('/tmp/npm-patch-');
    try {
      fs.writeFileSync(`${staging}/package.tgz`, bytes);
      execFileSync('/bin/tar', ['-xzf', `${staging}/package.tgz`, '-C', staging]);
      const replacement = JSON.parse(fs.readFileSync(`${staging}/package/package.json`));
      if (replacement.name !== name || replacement.version !== patch.version) throw Error('Package identity mismatch');
      const semver = require(`${root}/semver`);
      for (const [dependency, range] of Object.entries(replacement.dependencies || {})) {
        const installed = require(`${root}/${dependency}/package.json`);
        if (!semver.satisfies(installed.version, range)) throw Error('Incompatible bundled dependency: ' + dependency);
      }
      fs.rmSync(`${root}/${name}`, { recursive: true });
      fs.renameSync(`${staging}/package`, `${root}/${name}`);
      console.log(`npm build dependency ${name}: ${existing.version} -> ${replacement.version}`);
    } finally { fs.rmSync(staging, { recursive: true, force: true }); }
  }
}
main().catch(e => { console.error(e.message); process.exit(1); });
