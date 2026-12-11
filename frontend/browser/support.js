import { test as base, expect } from '@playwright/test'

// Each test has a fresh browser context, including storage and cookies.
export const test = base.extend({
  browserEvidence: [
    async ({ page }, use, testInfo) => {
      const events = []
      const uncaughtErrors = []
      page.on('console', (message) => {
        if (['warning', 'error'].includes(message.type())) {
          events.push({ type: message.type(), message: message.text() })
        }
      })
      page.on('pageerror', (error) => {
        uncaughtErrors.push(error.message)
        events.push({ type: 'pageerror', message: error.message })
      })
      page.on('requestfailed', (request) => {
        events.push({
          type: 'requestfailed',
          method: request.method(),
          url: request.url(),
          error: request.failure()?.errorText,
        })
      })
      page.on('response', (response) => {
        if (response.status() >= 400) {
          events.push({ type: 'http', status: response.status(), url: response.url() })
        }
      })
      // Do not create read statistics, including when investigating a slow failure.
      await page.addInitScript(() => {
        Object.defineProperty(navigator, 'doNotTrack', { get: () => '1' })
      })
      // Tests start mid-visit; boot.spec.js opts back in to the boot screen.
      await page.addInitScript(() => {
        try {
          sessionStorage.setItem('site-booted', 'true')
        } catch {
          // Pages without storage access do not show the intro either.
        }
      })
      await use()
      await testInfo.attach('browser-events', {
        body: JSON.stringify(events, null, 2),
        contentType: 'application/json',
      })
      expect(uncaughtErrors, 'Uncaught browser errors (see browser-events attachment)').toEqual([])
    },
    { auto: true },
  ],
})

export { expect }

export async function openMenu(page) {
  const menu = page.getByRole('button', { name: 'Menu', exact: true })
  if (await menu.isVisible()) await menu.click()
}

export async function expectNoOverflow(page) {
  await expect
    .poll(() => page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth))
    .toBeLessThanOrEqual(1)
}
