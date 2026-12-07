const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const postman = path.join(__dirname, '../../postman');
const read = (name) => JSON.parse(fs.readFileSync(path.join(postman, name), 'utf8'));
const collection = read('StockFlow-Task9.postman_collection.json');
const environment = read('StockFlow-Task9-Local.postman_environment.json');
const declared = Object.fromEntries(environment.values.map(({ key, value }) => [key, value]));
const fixture = {
  ...Object.fromEntries(Object.keys(declared).map((key) => [key, key.endsWith('_version') ? '0' : '7'])),
  base_url: 'http://127.0.0.1:8080',
  isolated_base_url: 'http://127.0.0.1:8181',
  allow_isolated_mutations: 'true',
};
const interpolate = (input, vars) => input.replace(/\{\{([^{}]+)\}\}/g, (_, variable) => {
  assert.ok(Object.hasOwn(vars, variable), `Undeclared environment variable ${variable}`);
  return vars[variable];
});

function skips(guard, template, vars, actualUrl = interpolate(template, vars)) {
  let skipped = false;
  guard.runInNewContext({
    pm: {
      environment: { get: (key) => vars[key] },
      request: { url: actualUrl },
      variables: { replaceIn: (value) => interpolate(value, vars) },
      execution: { skipRequest: () => { skipped = true; } },
    },
  });
  return skipped;
}

function script(entry) {
  assert.equal(entry.script.type, 'text/javascript');
  return new vm.Script(entry.script.exec.join('\n'));
}

function validateBody(request, suffix, method, family) {
  if (method === 'GET') {
    assert.equal(request.body, undefined);
    return;
  }
  assert.equal(request.body.mode, 'raw');
  assert.ok(request.header.some(({ key, value }) => key === 'Content-Type' && value === 'application/json'));
  const body = JSON.parse(interpolate(request.body.raw, fixture));
  if (suffix === '') {
    assert.ok(body.lines.length > 0);
    for (const line of body.lines) {
      assert.ok(Number.isSafeInteger(line.productId) && line.productId > 0);
      assert.ok(Number.isSafeInteger(line.enteredUnitId) && line.enteredUnitId > 0);
      assert.ok(Number.isFinite(line.enteredQuantity) && line.enteredQuantity > 0);
      if (family === 'adjustments') {
        assert.ok(line.evidenceReference);
        assert.match(line.direction, /^(INCREASE|DECREASE)$/);
        if (line.direction === 'INCREASE') {
          assert.ok(Number.isFinite(line.positiveUnitCost) && line.positiveUnitCost > 0);
        } else {
          assert.equal(line.positiveUnitCost, undefined);
        }
      } else {
        assert.ok(line.sourceLocationId > 0 && line.destinationLocationId > 0);
      }
    }
    assert.ok(family === 'transfers' ? body.sourceWarehouseId > 0 && body.destinationWarehouseId > 0
      : body.warehouseId > 0 && body.reason);
    return;
  }
  assert.ok(Number.isSafeInteger(body.version) && body.version >= 0);
  if (suffix.endsWith('/cancel')) {
    assert.ok(body.reason);
  }
  if (suffix.endsWith('/post')) {
    assert.deepEqual(Object.keys(body), ['version']);
    const prefix = family === 'transfers' ? 'transfer' : 'adjustment';
    assert.ok(request.header.some(({ key, value }) => key === 'Idempotency-Key' && value === `{{${prefix}_operation_uuid}}`));
  }
}

function validate() {
  assert.match(collection.info.schema, /\/v2\.1\.0\//);
  assert.equal(declared.base_url, 'http://127.0.0.1:8080');
  assert.equal(declared.isolated_base_url, '');
  assert.equal(declared.allow_isolated_mutations, 'false');
  for (const { key, type, value } of environment.values) {
    if (key.endsWith('token')) {
      assert.equal(type, 'secret');
      assert.equal(value, '');
    }
  }
  const routes = new Map([
    ['GET ', 'READ'], ['GET /{id}', 'READ'], ['POST ', 'CREATE'], ['PATCH /{id}', 'CREATE'],
    ['POST /{id}/submit', 'CREATE'], ['POST /{id}/approve', 'APPROVE'], ['POST /{id}/cancel', 'CREATE'],
    ['POST /{id}/post', 'COMPLETE'], ['GET /{id}/reconciliation', 'READ'],
  ]);
  const seen = new Set();
  const reads = [];
  for (const folder of collection.item) {
    const guard = script(folder.event.find((entry) => entry.listen === 'prerequest'));
    for (const item of folder.item) {
      const request = item.request;
      const lookup = request.url.replace(/^\{\{[^}]+\}\}/, '').split('?')[0]
        .replace(/\{\{(?:cancel_)?(?:transfer|adjustment)_id\}\}/g, '{id}');
      const [_, family, suffix] = /^\/api\/v1\/stock-(transfers|adjustments)(.*)$/.exec(lookup);
      const method = request.method;
      const grant = routes.get(`${method} ${suffix}`);
      assert.ok(grant, `Unexpected route ${method} ${lookup}`);
      const route = `${method} ${lookup}`;
      assert.ok(!seen.has(route), `Duplicate route ${route}`);
      seen.add(route);
      const prefix = family === 'transfers' ? 'STOCK_TRANSFER' : 'STOCK_ADJUSTMENT';
      assert.match(request.description, new RegExp(`${prefix}_${grant}\\b`));
      if (suffix.endsWith('/reconciliation')) {
        assert.match(request.description, /INVENTORY_READ/);
        assert.match(request.description, /INVENTORY_COST_READ/);
        assert.match(request.url, /\?limit=1$/);
      }
      const list = method === 'GET' && !suffix;
      const auth = list ? 'access_token' : suffix.endsWith('/approve') ? 'isolated_checker_token' : 'isolated_maker_token';
      assert.equal(request.auth.type, 'bearer');
      assert.deepEqual(request.auth.bearer, [{ key: 'token', value: `{{${auth}}}`, type: 'string' }]);
      const host = list ? 'base_url' : 'isolated_base_url';
      assert.ok(request.url.startsWith(`{{${host}}}/`));
      assert.equal(skips(guard, request.url, fixture), false);
      assert.equal(skips(guard, request.url, { ...fixture, [host]: 'https://example.invalid' }), true);
      assert.equal(skips(guard, request.url, fixture, 'http://127.0.0.1:8182/alternate'), true);
      if (!list) {
        assert.equal(skips(guard, request.url, { ...fixture, allow_isolated_mutations: 'false' }), true);
        assert.equal(skips(guard, request.url, { ...fixture, isolated_base_url: fixture.base_url }), true);
      }
      validateBody(request, suffix, method, family);
      assert.ok(item.event.some((entry) => entry.listen === 'test'));
      for (const entry of item.event) {
        script(entry);
        const contents = entry.script.exec.join('\n');
        for (const match of contents.matchAll(/pm\.environment\.(?:get|set|unset)\('([^']+)'/g)) {
          assert.ok(Object.hasOwn(declared, match[1]), `Undeclared script variable ${match[1]}`);
        }
        if (entry.listen === 'test') {
          const status = method === 'POST' && !suffix ? 201 : 200;
          assert.ok(contents.includes(`pm.response.to.have.status(${status})`));
        }
      }
      if (method === 'GET') {
        reads.push(request.url);
      }
      console.log(`PASS static ${route} ${prefix}_${grant}`);
    }
  }
  assert.equal(seen.size, routes.size * 2);
  console.log(`STATIC PASS ${seen.size} routes, request and response assertions, credentials and loopback guards`);
  return reads;
}

async function probe(reads) {
  for (const template of reads) {
    const url = interpolate(template, {
      ...fixture,
      isolated_base_url: fixture.base_url,
      transfer_id: '9223372036854775807',
      adjustment_id: '9223372036854775807',
    });
    const response = await fetch(url, { redirect: 'error', signal: AbortSignal.timeout(5000) });
    const body = await response.json();
    assert.equal(response.status, 401, url);
    assert.equal(body.success, false, url);
    assert.equal(body.data, null, url);
    console.log(`PASS anonymous HTTP GET ${new URL(url).pathname} 401`);
  }
  console.log(`HTTP PASS ${reads.length} anonymous reads executed outside Postman`);
}

async function main() {
  const reads = validate();
  if (process.argv.includes('--http')) {
    await probe(reads);
  }
}

main().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
