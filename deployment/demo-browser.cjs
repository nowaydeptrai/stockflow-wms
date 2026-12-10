// Focused real Edge smoke, no mock APIs, traces, credentials in output or TLS bypass.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('../frontend/node_modules/playwright');
async function main() {
  const config = process.env.STOCKFLOW_DEMO_STATE;
  if (!config) throw Error('Protected demo state path required');
  const state = JSON.parse(fs.readFileSync(config, 'utf8'));
  const lines = fs.readFileSync(state.config, 'utf8').split(/\r?\n/);
  const origin = lines.find(s => s.startsWith('PROD_BROWSER_ORIGIN=')).slice('PROD_BROWSER_ORIGIN='.length);
  assert.match(origin, /^https:\/\/localhost:[0-9]+$/);
  const checks = {};
  const browser = await chromium.launch({ channel: 'msedge', headless: true });
  try {
    const context = await browser.newContext({ ignoreHTTPSErrors: false });
    const page = await context.newPage();
    const response = await page.goto(origin + '/login');
    assert.equal(response.status(), 200);
    assert.match((await response.securityDetails()).protocol, /^TLS 1\.[23]$/);
    checks.browser_trusted_tls = true;
    await page.getByLabel('Username').fill('demo.viewer');
    await page.getByLabel('Password', { exact: true }).fill(fs.readFileSync(state.viewer_password_file, 'utf8').trim());
    const admitted = page.waitForResponse(r => r.url().endsWith('/api/v1/auth/browser/login') && r.status() === 200);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
    await admitted;
    await page.getByRole('heading', { name: 'Warehouse workspace' }).waitFor();
    checks.viewer_browser_authentication = true;
    for (const route of ['/workspace/products', '/workspace/units']) {
      await page.goto(origin + route);
      await page.locator('main h1').waitFor();
      try { await page.getByRole('alert').waitFor({ state: 'hidden', timeout: 10000 }); }
      catch { throw Error('Unexpected UI alert on ' + route + ': ' + (await page.getByRole('alert').allTextContents()).join('; ').slice(0, 200)); }
    }
    checks.authenticated_spa_routes = true;
    const restored = page.waitForResponse(r => r.url().endsWith('/api/v1/auth/browser/refresh') && r.status() === 200);
    await page.reload();
    await restored;
    await page.locator('main h1').waitFor();
    checks.reload_refresh_recovery = true;
    const cookies = (await context.cookies()).filter(c => c.name.startsWith('__Secure-StockFlow'));
    assert.equal(cookies.length, 2);
    assert(cookies.every(c => c.secure && c.httpOnly && c.sameSite === 'Strict'));
    assert.equal(await page.evaluate(() => document.cookie), '');
    checks.secure_httponly_strict_cookies = true;
    const statuses = await page.evaluate(async () => {
      const csrf = (await (await fetch('/api/v1/auth/browser/csrf', { credentials: 'same-origin' })).json()).data.csrfToken;
      const denied = await fetch('/api/v1/auth/browser/refresh', { method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json' }, body: '{}' });
      const out = await fetch('/api/v1/auth/browser/logout', { method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json', 'X-StockFlow-CSRF': csrf }, body: '{}' });
      return { denied: denied.status, logout: out.status };
    });
    assert.equal(statuses.denied, 403);
    assert.equal(statuses.logout, 200);
    checks.browser_csrf_and_logout = true;
    await context.close();
    const result = { verdict: 'PASS', checks, tls_validation_disabled: false };
    fs.writeFileSync(path.join(__dirname, '../backend/logs/phase1310b/browser-result.json'), JSON.stringify(result, null, 2));
    console.log(JSON.stringify(result));
  } finally {
    await browser.close();
  }
}
main().catch(error => {
  let message = String(error.stack || error);
  try {
    const state = JSON.parse(fs.readFileSync(process.env.STOCKFLOW_DEMO_STATE, 'utf8'));
    message = message.split(fs.readFileSync(state.viewer_password_file, 'utf8').trim()).join('[REDACTED]');
  } catch { message = 'Browser smoke failure; credential-safe diagnostics unavailable'; }
  fs.writeFileSync(path.join(__dirname, '../backend/logs/phase1310b/browser-failure.log'), message);
  console.error('Local trusted-browser smoke failed; redacted private diagnostics retained');
  process.exit(1);
});
