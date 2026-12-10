// Bootstrap the complete upstream pnpm distribution without running npm/Corepack.
// Both archives are SHA-512 pinned; no dependency replacements or omitted helpers.
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const https = require('node:https');
const crypto = require('node:crypto');
const { execFileSync } = require('node:child_process');
const lock = require('./pnpm-toolchain.json');

function download(entry) {
  if (!entry.url.startsWith('https://registry.npmjs.org/') &&
      entry.url !== lock.sourceInventory.url) throw Error('Untrusted tool registry');
  return new Promise((resolve, reject) => {
    const request = https.get(entry.url, response => {
      if (response.statusCode !== 200) { response.resume(); reject(Error('Tool registry response')); return; }
      const chunks = [];
      let size = 0;
      response.on('data', chunk => {
        size += chunk.length;
        if (size > 100 * 1024 * 1024) { response.destroy(Error('Tool archive too large')); return; }
        chunks.push(chunk);
      });
      response.on('error', reject);
      response.on('end', () => {
        const bytes = Buffer.concat(chunks);
        const integrity = 'sha512-' + crypto.createHash('sha512').update(bytes).digest('base64');
        if (integrity !== entry.integrity) { reject(Error('Tool archive integrity mismatch')); return; }
        resolve(bytes);
      });
    });
    request.setTimeout(120000, () => request.destroy(Error('Tool registry timeout')));
    request.on('error', reject);
  });
}

async function extract(entry, destination, temporary, name) {
  const archive = path.join(temporary, name + '.tgz');
  fs.writeFileSync(archive, await download(entry));
  const members = execFileSync('tar', ['-tzf', archive], { encoding: 'utf8', stdio: 'pipe' }).trim().split(/\r?\n/);
  if (members.some(member => !member.startsWith('package/') || member.split('/').includes('..') || member.includes('\\'))) {
    throw Error('Unsafe tool archive path');
  }
  fs.mkdirSync(destination, { recursive: true });
  execFileSync('tar', ['-xzf', archive, '--strip-components=1', '-C', destination], { stdio: 'pipe' });
  const manifest = JSON.parse(fs.readFileSync(path.join(destination, 'package.json')));
  if (manifest.name !== entry.name || manifest.version !== lock.version) throw Error('Tool identity mismatch');
}

async function main() {
  if (process.argv.length !== 3) throw Error('Expected a new installation directory');
  const destination = path.resolve(process.argv[2]);
  // Refuse stale or partially installed tools rather than reusing old output.
  if (fs.existsSync(destination)) throw Error('Tool destination must be new');
  const platform = process.platform + '-' + process.arch +
    (process.platform === 'linux' && !process.report.getReport().header.glibcVersionRuntime ? '-musl' : '');
  const binary = lock.platforms[platform];
  if (!binary) throw Error('Unsupported tool platform');
  const temporary = fs.mkdtempSync(path.join(os.tmpdir(), 'stockflow-pnpm-'));
  try {
    await extract(lock.distribution, destination, temporary, 'distribution');
    await extract(binary, path.join(destination, 'node_modules', ...binary.name.split('/')), temporary, 'binary');
    // Native binaries do not expose every Rust crate to package discovery.
    // Retain the pinned upstream source inventory for conservative image scanning.
    const inventory = path.join(destination, 'upstream', 'Cargo.lock');
    fs.mkdirSync(path.dirname(inventory), { recursive: true });
    fs.writeFileSync(inventory, await download(lock.sourceInventory));
    execFileSync(process.execPath, [path.join(destination, 'install.js')], {
      env: { ...process.env, npm_lifecycle_event: 'preinstall' }, stdio: 'pipe',
    });
    const executable = path.join(destination, process.platform === 'win32' ? 'pnpm.exe' : 'pnpm');
    const version = execFileSync(executable, ['--version'], { encoding: 'utf8', stdio: 'pipe' }).trim();
    if (version !== lock.version) throw Error('Tool executable version mismatch');
    console.log('Verified pnpm ' + version + ' installed');
  } finally {
    fs.rmSync(temporary, { recursive: true });
  }
}
main().catch(() => { console.error('Pinned pnpm bootstrap failed; no fallback'); process.exit(1); });
