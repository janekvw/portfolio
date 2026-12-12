import { test, expect } from './fixtures.js'

test.beforeEach(async ({ page }) => {
  // Start a fresh visit once per tab; the reload below continues that visit.
  await page.addInitScript(() => {
    if (sessionStorage.getItem('first-visit-done')) return
    sessionStorage.removeItem('site-booted')
    sessionStorage.setItem('first-visit-done', 'true')
  })
})

test('a visit starts with a short boot screen that a key skips', async ({ page }) => {
  // The suite prefers less motion by default, which leaves the boot screen out.
  await page.emulateMedia({ reducedMotion: 'no-preference' })
  await page.goto('/')
  const boot = page.locator('.boot-screen')
  await expect(boot).toBeVisible()
  await expect(boot).toContainText('JANEK-OS')
  await page.keyboard.press('Space')
  await expect(boot).toBeHidden()
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()

  await page.reload()
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
  await expect(boot).toHaveCount(0)
})

test('the boot screen is left out for visitors who prefer less motion', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.goto('/')
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
  await expect(page.locator('.boot-screen')).toHaveCount(0)
})
