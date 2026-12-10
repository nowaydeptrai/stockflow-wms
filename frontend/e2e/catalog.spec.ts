import { expect, test, type Page } from '@playwright/test'

test('catalog detail hides financial fields and keeps stale edits visible', async ({ page }) => {
  const grants = ['PRODUCT_READ', 'PRODUCT_UPDATE']
  const product = { id: 9, name: 'Carton', sku: 'BX-9', status: 'ACTIVE', version: 4,
    baseUnitId: 8, trackBatch: false, trackExpiry: false, minStock: 0, costPrice: 18792, salePrice: 25594 }
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname
    const write = route.request().method() === 'PUT'
    const data = path.endsWith('/csrf') ? { csrfToken: 'a'.repeat(43) } :
      path.endsWith('/refresh') ? { user: { id: 42, username: 'catalog-viewer', roles: [], permissions: grants,
        warehouseScope: { globalAccess: false, warehouseIds: [] } }, tokenType: 'Bearer',
        accessToken: 'mock-catalog-token', accessTokenExpiresAt: new Date(Date.now() + 300000).toISOString() } :
      path === '/api/v1/products' ? { totalElements: 1, content: [product] } : product
    if (write) expect(route.request().postDataJSON()).toMatchObject({ version: 4, name: 'Edited carton' })
    await route.fulfill({ status: write ? 409 : 200, json: { success: !write, data } })
  })
  await page.goto('/workspace/products')
  await page.getByRole('link', { name: 'BX-9' }).click()
  await expect(page.getByRole('heading', { name: 'Carton' })).toBeVisible()
  await expect(page.getByText('18792')).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Deactivate' })).toHaveCount(0)
  await page.getByRole('button', { name: 'Edit record' }).click()
  const form = page.getByRole('dialog')
  await expect(form.getByLabel('Reference cost (VND)')).toHaveCount(0)
  await form.getByLabel('Name', { exact: true }).fill('Edited carton')
  await form.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(form.getByRole('alert')).toContainText('record may have changed')
  await expect(form.getByLabel('Name', { exact: true })).toHaveValue('Edited carton')
  await form.getByRole('button', { name: 'Cancel' }).click()
  await form.getByRole('button', { name: 'Discard changes' }).click()
  await expect(page.getByRole('heading', { name: 'Carton' })).toBeVisible()
})

async function create(page: Page, fields: Record<string, string>, select: Record<string, string> = {}) {
  await page.getByRole('button', { name: /^Create (category|unit|conversion|product|supplier|customer)$/ }).click()
  const dialog = page.getByRole('dialog')
  for (const [key, value] of Object.entries(fields)) await dialog.getByLabel(key, { exact: true }).fill(value)
  for (const [key, label] of Object.entries(select)) await dialog.getByLabel(key, { exact: true }).selectOption({ label })
  await dialog.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(dialog).toHaveCount(0)
}

test('isolated catalog mutation workflow', async ({ page }) => {
  test.skip(process.env.STOCKFLOW_CATALOG_ISOLATED !== '1' || process.env.STOCKFLOW_DEV_API_PORT !== '18083',
    'Requires the disposable PostgreSQL verification stack.')
  test.setTimeout(60000)
  page.setDefaultTimeout(7000)
  await page.goto('/login')
  await page.getByRole('heading', { name: 'Sign in to StockFlow' }).waitFor()
  await page.evaluate(({ user, secret }) => {
    const username = document.querySelector<HTMLInputElement>('input[name="username"]')!
    const password = document.querySelector<HTMLInputElement>('input[name="password"]')!
    username.value = user
    password.value = secret
  }, { user: process.env.APP_ADMIN_USERNAME ?? '', secret: process.env.APP_ADMIN_PASSWORD ?? '' })
  await page.getByRole('button', { name: 'Sign in', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Warehouse workspace' })).toBeVisible()
  const navigation = page.getByRole('navigation', { name: 'Modules' })
  try {
    await navigation.getByRole('link', { name: 'Categories', exact: true }).click()
    await expect(page.getByText('No records match this view.')).toBeVisible()
    await create(page, { Code: 'PARENT', Name: 'Parts' })
    await create(page, { Code: 'CHILD', Name: 'Fittings' }, { 'Parent category': 'PARENT · Parts' })
    await page.getByText('Browse category tree').click()
    await expect(page.getByRole('heading', { name: 'Active category tree' })).toBeVisible()
    await expect(page.locator('.category-tree')).toContainText('Fittings')

    await navigation.getByRole('link', { name: 'Units and conversions' }).click()
    await create(page, { Code: 'KG', Name: 'Kilogram' })
    await create(page, { Code: 'G', Name: 'Gram' })
    await page.getByRole('link', { name: 'Unit conversions', exact: true }).click()
    await create(page, { Factor: '1000.000000000000' }, { 'From unit': 'KG · Kilogram', 'To unit': 'G · Gram' })
    await page.getByText('Preview an exact quantity conversion', { exact: true }).click()
    const preview = page.getByRole('heading', { name: 'Quantity preview' }).locator('..')
    await preview.getByLabel('From unit', { exact: true }).selectOption({ label: 'G · Gram' })
    await preview.getByLabel('To unit', { exact: true }).selectOption({ label: 'KG · Kilogram' })
    await preview.getByLabel('Quantity', { exact: true }).fill('2.25')
    await preview.getByRole('button', { name: 'Preview quantity' }).click()
    await expect(preview).toContainText('0.002250')
    await expect(preview).toContainText('RECIPROCAL')

    await navigation.getByRole('link', { name: 'Products', exact: true }).click()
    await create(page, { SKU: 'BX-0001', Name: 'Packing material', 'Reference cost (VND)': '12345678901234.123456' },
      { 'Base unit': 'KG · Kilogram', Category: 'CHILD · Fittings' })
    await page.getByRole('link', { name: 'BX-0001' }).click()
    await expect(page.getByText('12345678901234.123456')).toBeVisible()
    await page.getByRole('link', { name: 'Manage barcodes' }).click()
    await page.getByRole('button', { name: 'Register barcode' }).click()
    await page.getByRole('dialog').getByLabel('Barcode', { exact: true }).fill('000123/A+B')
    await page.getByRole('dialog').getByRole('button', { name: 'Save', exact: true }).click()
    await expect(page.getByRole('table', { name: 'Barcodes' })).toContainText('000123/A+B')
    await page.getByLabel('Exact barcode').fill('000123/A+B')
    await page.getByRole('button', { name: 'Look up' }).click()
    await expect(page.getByRole('link', { name: 'BX-0001 · Packing material' })).toBeVisible()
    await page.getByRole('button', { name: 'Verify identity' }).click()
    await page.getByRole('dialog').getByRole('button', { name: 'Verify identity' }).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)

    for (const module of ['Suppliers', 'Customers']) {
      await navigation.getByRole('link', { name: module, exact: true }).click()
      await create(page, { Code: 'CONTACT-01', Name: module + ' test', Phone: '+84 0900' })
      await page.getByRole('link', { name: 'CONTACT-01' }).click()
      await expect(page.getByText('+84 0900', { exact: true })).toBeVisible()
      await page.getByRole('button', { name: 'Edit record' }).click()
      await page.getByRole('dialog').getByLabel('Phone', { exact: true }).fill('0900')
      await page.getByRole('dialog').getByRole('button', { name: 'Save', exact: true }).click()
      await expect(page.getByText('0900', { exact: true })).toBeVisible()
      await page.getByRole('button', { name: 'Deactivate' }).click()
      await page.getByRole('dialog').getByRole('button', { name: 'Confirm' }).click()
      await expect(page.getByText('INACTIVE', { exact: true })).toBeVisible()
    }
  } finally {
    const signedOut = await page.evaluate(async () => navigator.locks.request('stockflow.cookie-session', async () => {
      const base = '/api/v1/auth/browser'
      const first = await fetch(base + '/csrf', { signal: AbortSignal.timeout(5000) })
      if (!first.ok) return false
      const { data } = await first.json() as { data: { csrfToken: string } }
      const reply = await fetch(base + '/logout', { method: 'POST', signal: AbortSignal.timeout(5000),
        headers: { 'X-StockFlow-CSRF': data.csrfToken } })
      return reply.ok
    }))
    expect(signedOut, 'Revoke the isolated verification session').toBe(true)
  }
})