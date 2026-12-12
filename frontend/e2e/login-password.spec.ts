import { expect, test } from '@playwright/test'

test('password visibility is accessible, focus-preserving and never submits or persists', async ({ page }) => {
  let logins = 0
  await page.route('**/api/v1/auth/**', async route => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith('/login')) logins++
    await route.fulfill({ status: path.endsWith('/refresh') ? 401 : 200,
      json: { success: !path.endsWith('/refresh'), data: path.endsWith('/csrf') ? { csrfToken: 'a'.repeat(43) } : null } })
  })
  await page.goto('/login')
  const password = page.getByLabel('Password', { exact: true })
  await expect(password).toHaveAttribute('type', 'password')
  await expect(password).toHaveAttribute('autocomplete', 'current-password')
  await expect(password).toHaveAttribute('name', 'password')
  await password.fill('Synthetic!Toggle123')
  await page.getByRole('button', { name: 'Show password', exact: true }).click()
  await expect(password).toBeFocused()
  await expect(password).toHaveAttribute('type', 'text')
  await expect(password).toHaveValue('Synthetic!Toggle123')
  await password.press('Tab')
  const hide = page.getByRole('button', { name: 'Hide password', exact: true })
  await expect(hide).toBeFocused()
  await hide.press('Shift+Tab')
  await expect(password).toBeFocused()
  await password.press('Tab')
  await expect(hide).toHaveAttribute('type', 'button')
  await expect(hide).toHaveAttribute('aria-controls', await password.getAttribute('id') ?? '')
  await expect(hide.locator('svg')).toHaveAttribute('aria-hidden', 'true')
  await hide.press('Space')
  await expect(password).toBeFocused()
  await expect(password).toHaveAttribute('type', 'password')
  await password.press('Tab')
  await page.getByRole('button', { name: 'Show password', exact: true }).press('Enter')
  await expect(password).toBeFocused()
  await expect(password).toHaveValue('Synthetic!Toggle123')
  expect(logins).toBe(0)
  expect(await page.evaluate(() => JSON.stringify([Object.entries(localStorage), Object.entries(sessionStorage)]))).not.toContain('Synthetic!Toggle123')
  await page.getByRole('button', { name: 'Hide password', exact: true }).click()
  for (const width of [1280, 375, 320]) {
    await page.setViewportSize({ width, height: 800 })
    const field = await password.boundingBox()
    const toggle = await page.getByRole('button', { name: 'Show password', exact: true }).boundingBox()
    expect(field).not.toBeNull(); expect(toggle).not.toBeNull()
    expect(toggle!.x).toBeGreaterThan(field!.x)
    expect(toggle!.x + toggle!.width).toBeLessThanOrEqual(field!.x + field!.width)
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  }
})
