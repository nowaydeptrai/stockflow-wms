const newman = require(process.argv[2]);
const fs = require('node:fs');
const path = require('node:path');

async function run() {
  const collection = JSON.parse(fs.readFileSync(
    path.join(__dirname, '../../postman/StockFlow-Task10.postman_collection.json'), 'utf8'));
  const leaves = collection.item.flatMap(entry => entry.item || [entry]);
  if (leaves.length !== 19 || leaves.some(entry => !entry.request?.url?.startsWith('{{base_url}}/'))) {
    throw new Error('Unexpected Task 10 request scope');
  }
  const { password } = JSON.parse(fs.readFileSync(0, 'utf8'));
  if (typeof password !== 'string' || password.length === 0) {
    throw new Error('Missing masked credential');
  }

  const options = {
    collection,
    environment: { values: [
      { key: 'base_url', value: 'http://127.0.0.1:8080', enabled: true },
      { key: 'admin_username', value: 'admin', enabled: true },
      { key: 'admin_password', value: password, type: 'secret', enabled: true },
      { key: 'access_token', value: '', type: 'secret', enabled: true }
    ] },
    reporters: [],
    iterationCount: 1,
    ignoreRedirects: true,
    timeoutRequest: 12000,
    timeout: 120000
  };

  const { error, summary } = await new Promise(resolve => {
    newman.run(options, (error, summary) => resolve({ error, summary }));
  });
  const requests = summary?.run?.stats?.requests?.total;
  const assertions = summary?.run?.stats?.assertions?.total;
  const failures = summary?.run?.failures?.length;
  const skipped = summary?.run?.stats?.assertions?.pending;
  const bearer = summary?.environment?.get('access_token');
  if (error || requests !== 19 || assertions !== 19 || failures !== 0 || skipped !== 0 || bearer) {
    if (bearer) {
      // A failed collection must still attempt to revoke its own verification session.
      await fetch('http://127.0.0.1:8080/api/v1/auth/logout', {
        method: 'POST', headers: { Authorization: 'Bearer ' + bearer },
        redirect: 'error', signal: AbortSignal.timeout(5000)
      }).catch(() => {});
    }
    // Report only counters. Runner errors can contain payloads, headers, or environment values.
    console.log('Newman suite failed', { requests, assertions, failures, skipped });
    process.exitCode = 1;
    return;
  }
  console.log('Newman complete Task 10 suite: 19 requests, 19 passing assertions, session cleanup verified');
}

run().catch(() => {
  process.exitCode = 1;
});
