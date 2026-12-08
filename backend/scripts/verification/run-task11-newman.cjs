const newman = require(process.argv[2]);
const fs = require('node:fs');
const path = require('node:path');

const origin = 'http://127.0.0.1:8080';
const collection = JSON.parse(fs.readFileSync(
  path.join(__dirname, '../../postman/StockFlow-Task11.postman_collection.json'), 'utf8'));
const expected = 24;

async function http(route, options) {
  return fetch(origin + route, { ...options, redirect: 'error', signal: AbortSignal.timeout(12000) });
}

async function run() {
  const leaves = collection.item.flatMap(entry => entry.item || [entry]);
  if (leaves.length !== expected || leaves.some(entry => entry.request?.method !== 'GET'
      || !/^\{\{base_url\}\}\/api\/v1\/reports\/[a-z-]+(?:\/[a-z-]+)*(?:\?[^#]*)?$/.test(entry.request.url))) {
    throw new Error('Unexpected Task 11 request scope');
  }

  const { password } = JSON.parse(fs.readFileSync(0, 'utf8'));
  if (typeof password !== 'string' || password.length === 0) throw new Error('Missing masked credential');
  const login = await http('/api/v1/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'admin', password })
  });
  if (login.status !== 200) throw new Error('Newman sign-in rejected');
  const bearer = (await login.json()).data?.accessToken;
  if (!bearer) throw new Error('Missing verification bearer');

  try {
    const options = {
      collection,
      environment: { values: [
        { key: 'base_url', value: origin, enabled: true },
        { key: 'access_token', value: bearer, type: 'secret', enabled: true }
      ] },
      reporters: [], iterationCount: 1, ignoreRedirects: true, timeoutRequest: 12000, timeout: 120000
    };
    const { error, summary } = await new Promise(resolve => {
      newman.run(options, (error, summary) => resolve({ error, summary }));
    });
    const requests = summary?.run?.stats?.requests?.total;
    const assertions = summary?.run?.stats?.assertions?.total;
    const failures = summary?.run?.failures?.length;
    const skipped = summary?.run?.stats?.assertions?.pending;
    if (error || requests !== expected || assertions !== expected || failures !== 0 || skipped !== 0) {
      console.log('Task 11 Newman counters', { requests, assertions, failures, skipped });
      throw new Error('Newman suite failed');
    }
  } finally {
    const headers = { Authorization: 'Bearer ' + bearer };
    const logout = await http('/api/v1/auth/logout', { method: 'POST', headers });
    const revoked = await http('/api/v1/reports/dashboard', { headers });
    if (logout.status !== 200 || revoked.status !== 401) throw new Error('Newman session cleanup failed');
    console.log('Task 11 Newman session revoked and bearer returned HTTP 401');
  }
  console.log('Newman complete Task 11 suite: 24 requests, 24 passing assertions');
}

run().catch(() => { process.exitCode = 1; });
