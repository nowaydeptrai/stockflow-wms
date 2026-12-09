import { expect, test } from '@playwright/test'

test('workspace gates modules, validates scope and clears revoked selection', async ({ page }) => {
  let allowed = ['WAREHOUSE_READ', 'INVENTORY_READ', 'REPORT_READ']
  let ids = [11, 12]
  const user = () => ({ id: 42, username: 'operator', roles: [], permissions: allowed,
    warehouseScope: { globalAccess: false, warehouseIds: ids } })
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname
    const data = path.endsWith('/csrf') ? { csrfToken: 'a'.repeat(43) } :
      path.endsWith('/me') ? user() : path.endsWith('/warehouses') ? {
        totalElements: 3, content: [
          { id: 11, code: 'A', name: 'North', status: 'ACTIVE' },
          { id: 12, code: 'B', name: 'South', status: 'ACTIVE' },
          { id: 13, code: 'C', name: 'Closed', status: 'INACTIVE' },
        ],
      } : { user: user(), accessToken: 'test-memory-token', tokenType: 'Bearer',
        accessTokenExpiresAt: new Date(Date.now() + 600000).toISOString() }
    await route.fulfill({ json: { success: true, data } })
  })
  await page.goto('/workspace')
  await expect(page.getByRole('heading', { name: 'Warehouse workspace' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Users', exact: true })).toHaveCount(0)
  await page.goto('/workspace/users')
  await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible()
  await page.getByRole('navigation', { name: 'Modules' }).getByRole('link', { name: 'Dashboard' }).click()
  const scope = page.getByLabel('Warehouse scope')
  await expect(scope.locator('option')).toHaveCount(4)
  await scope.selectOption('all')
  await page.getByRole('link', { name: 'Inventory balances' }).click()
  await expect(scope).toHaveValue('')
  await scope.selectOption('12')
  ids = [11]
  allowed = ['WAREHOUSE_READ', 'REPORT_READ']
  await page.evaluate(() => window.dispatchEvent(new Event('focus')))
  await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible()
  await expect(scope.locator('option')).toHaveCount(2)
  await expect(scope).toHaveValue('')
  await page.setViewportSize({ width: 375, height: 700 })
  const toggle = page.getByRole('button', { name: 'Toggle navigation' })
  await toggle.focus()
  await page.keyboard.press('Enter')
  await expect(page.getByRole('navigation', { name: 'Modules' })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
})
