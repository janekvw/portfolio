import { test, expect } from './fixtures.js'
import { openMenu, expectNoOverflow } from './support.js'

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('site-chat-dismissed', 'true'))
})

test('project journey preserves an explicit language choice across reloads', async ({ page }) => {
  await page.goto('/')
  await openMenu(page)
  const navigation = page.getByRole('navigation', { name: 'Main navigation', exact: true })
  await navigation.getByRole('button', { name: 'Explore', exact: true }).click()
  await navigation.getByRole('link', { name: 'Work', exact: true }).click()
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('On my workbench.')
  await expect(page.getByRole('link', { name: 'A personal workbench', exact: true })).toBeVisible()
  await openMenu(page)
  await page.getByRole('button', { name: 'Nederlands', exact: true }).click()
  // Language switching leaves the mobile menu open; Escape also exercises keyboard dismissal.
  await page.keyboard.press('Escape')
  await expect(page.locator('html')).toHaveAttribute('lang', 'nl')
  await page.getByRole('link', { name: 'Een eigen werkbank', exact: true }).click()
  await expect(page).toHaveURL(/\/projects\/41$/)
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Een eigen werkbank')
  await expect(page.getByText('Gebouwd met aandacht.', { exact: true })).toBeVisible()
  await page.reload()
  await expect(page.locator('html')).toHaveAttribute('lang', 'nl')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Een eigen werkbank')
  await expectNoOverflow(page)
})

test('main navigation groups the content pages under Explore', async ({ page }) => {
  await page.route(
    (url) => url.pathname === '/api/guestbook',
    (route) => route.fulfill({ json: { items: [], page: 0, totalPages: 0 } }),
  )
  await page.goto('/projects')
  await openMenu(page)
  const navigation = page.getByRole('navigation', { name: 'Main navigation', exact: true })
  const explore = navigation.getByRole('button', { name: 'Explore', exact: true })
  const arcade = navigation.getByRole('link', { name: 'Arcade', exact: true })
  await expect(navigation.getByRole('link', { name: 'Home', exact: true })).toBeVisible()
  await expect(navigation.getByRole('link', { name: 'Contact', exact: true })).toBeVisible()

  // The mobile menu opens the group of the current page; on desktop it starts closed.
  if ((await explore.getAttribute('aria-expanded')) === 'false') await explore.click()
  await expect(explore).toHaveAttribute('aria-expanded', 'true')
  await expect(navigation.getByRole('link', { name: 'Work', exact: true })).toHaveAttribute(
    'aria-current',
    'page',
  )
  await expectNoOverflow(page)
  await arcade.focus()
  await page.keyboard.press('Escape')
  await expect(explore).toHaveAttribute('aria-expanded', 'false')
  await expect(explore).toBeFocused()
  await expect(arcade).toBeHidden()

  await explore.click()
  await navigation.getByRole('link', { name: 'Guestbook', exact: true }).click()
  await expect(page).toHaveURL(/\/guestbook$/)
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Leave a mark.')
  await expect(arcade).toBeHidden()
})

test('project request failure is visible and retry recovers', async ({ page }) => {
  let firstRequest = true
  await page.route('**/api/projects', async (route) => {
    if (!firstRequest) return route.fallback()
    firstRequest = false
    return route.fulfill({ status: 503, json: { error: 'Temporarily unavailable' } })
  })
  await page.goto('/projects')
  await expect(page.getByRole('alert')).toContainText('Projects could not be loaded.')
  await page.getByRole('button', { name: 'Try again', exact: true }).click()
  await expect(page.getByRole('link', { name: 'A personal workbench', exact: true })).toBeVisible()
  await expect(page.getByRole('alert')).toHaveCount(0)
})

test('empty projects explain that content is on the way', async ({ page }) => {
  await page.route('**/api/projects', (route) => route.fulfill({ json: [] }))
  await page.goto('/projects')
  await expect(page.getByText('New projects are on the way.', { exact: true })).toBeVisible()
  await expect(page.getByRole('article')).toHaveCount(0)
  await expectNoOverflow(page)
})

test('missing project offers a route back to the list', async ({ page }) => {
  await page.route('**/api/projects/99999', (route) => route.fulfill({ status: 404, json: {} }))
  await page.goto('/projects/99999')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Project not found')
  // Search engines must not list a project that does not exist.
  await expect(page.locator('meta[name="robots"]')).toHaveAttribute('content', 'noindex')
  await page.getByRole('link', { name: 'Back to projects', exact: true }).click()
  await expect(page).toHaveURL(/\/projects$/)
  await expect(page.getByRole('link', { name: 'A personal workbench', exact: true })).toBeVisible()
})

test('contact form prevents invalid submissions and displays server field errors', async ({
  page,
}) => {
  const submissions = []
  await page.route('**/api/contact', async (route) => {
    submissions.push(route.request().postDataJSON())
    await route.fulfill({
      status: 400,
      json: { errors: { email: 'Enter a valid email address.' } },
    })
  })
  await page.goto('/contact')
  const submit = page.getByRole('button', { name: 'Send message', exact: true })
  await expect(submit).toBeDisabled()
  await page.getByRole('button', { name: 'Complete test verification' }).click()
  await submit.click()
  await expect(page.getByLabel('Name', { exact: true })).toBeFocused()
  expect(submissions).toHaveLength(0)
  await page.getByLabel('Name', { exact: true }).fill('Browser visitor')
  await page.getByLabel('Email', { exact: true }).fill('invalid-email')
  await page.getByLabel('Message', { exact: true }).fill('A browser verification message.')
  await submit.click()
  await expect(page.getByLabel('Email', { exact: true })).toBeFocused()
  expect(submissions).toHaveLength(0)
  await page.getByLabel('Email', { exact: true }).fill('visitor@example.test')
  await submit.click()
  await expect(page.getByRole('alert')).toHaveText('Please check the highlighted fields.')
  await expect(page.getByLabel('Email', { exact: true })).toHaveAttribute('aria-invalid', 'true')
  await expect(page.getByText('Enter a valid email address.', { exact: true })).toBeVisible()
  await expect(page.getByLabel('Message', { exact: true })).toHaveValue(
    'A browser verification message.',
  )
  await expect(submit).toBeDisabled()
  expect(submissions).toEqual([
    {
      name: 'Browser visitor',
      email: 'visitor@example.test',
      message: 'A browser verification message.',
      website: '',
      captchaToken: 'browser-test-token',
    },
  ])
  await expectNoOverflow(page)
})

test('unknown addresses show a game over screen with ways to continue', async ({ page }) => {
  await page.goto('/old-page')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText(/Game over\s*Page not found/)
  await expect(page.locator('meta[name="robots"]')).toHaveAttribute('content', 'noindex')
  await expect(
    page.getByText('The level /old-page does not exist.', { exact: false }),
  ).toBeVisible()
  await expectNoOverflow(page)
  // The header has a search button with the same name; use the one on the page.
  await page.getByRole('main').getByRole('button', { name: 'Search the site', exact: true }).click()
  await expect(page.getByRole('dialog')).toBeVisible()
  await page.keyboard.press('Escape')
  await page.getByRole('link', { name: 'Yes, back to home', exact: true }).click()
  await expect(page).toHaveURL(/\/$/)
})

test('every page tells search engines what it is about', async ({ page }) => {
  const description = page.locator('meta[name="description"]')
  await page.goto('/about')
  await expect(description).toHaveAttribute(
    'content',
    'Meet Janek and learn about his development background.',
  )
  await expect(page.locator('meta[name="robots"]')).toHaveCount(0)

  // A project describes itself, in the visitor's language.
  await page.goto('/projects/41')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('A personal workbench')
  await expect(description).toHaveAttribute('content', 'Built with care.')
  await openMenu(page)
  await page.getByRole('button', { name: 'Nederlands', exact: true }).click()
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Een eigen werkbank')
  await expect(description).toHaveAttribute('content', 'Gebouwd met aandacht.')

  // Leaving a page that does not exist makes the next one listable again.
  await page.goto('/old-page')
  await expect(page.locator('meta[name="robots"]')).toHaveAttribute('content', 'noindex')
  await page.getByRole('link', { name: 'Ja, terug naar home', exact: true }).click()
  await expect(page.locator('meta[name="robots"]')).toHaveCount(0)
  await expect(description).toHaveAttribute(
    'content',
    'Een introductie, huidige interesses en een selectie van werk.',
  )
})

test('about page prints as a clean paper version', async ({ page }) => {
  await page.goto('/about')
  await expect(
    page.getByRole('button', { name: 'Print or save as PDF', exact: true }),
  ).toBeVisible()
  await page.emulateMedia({ media: 'print' })
  await expect(page.locator('.site-header')).toBeHidden()
  await expect(page.locator('.site-footer')).toBeHidden()
  await expect(page.getByRole('button', { name: 'Print or save as PDF', exact: true })).toBeHidden()
  await expect(page.getByText(/Janek van Wolfswinkel, http.*\/about/)).toBeVisible()
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
})

test('8-bit sounds are on until the visitor turns them off', async ({ page }) => {
  await page.goto('/')
  await openMenu(page)
  const sound = page.getByRole('button', { name: '8-bit sounds', exact: true })
  await expect(sound).toHaveAttribute('aria-pressed', 'true')
  await sound.click()
  await expect(sound).toHaveAttribute('aria-pressed', 'false')
  expect(await page.evaluate(() => localStorage.getItem('site-sound'))).toBe('off')
  await page.reload()
  await openMenu(page)
  await expect(page.getByRole('button', { name: '8-bit sounds', exact: true })).toHaveAttribute(
    'aria-pressed',
    'false',
  )
})
