import { test, expect } from './fixtures.js'

test('guestbook lists messages and accepts a new one after verification', async ({ page }) => {
  const posts = []
  await page.route('**/api/guestbook**', async (route) => {
    const request = route.request()
    if (new URL(request.url()).pathname === '/api/guestbook/stream') return route.fallback()
    if (request.method() === 'GET')
      return route.fulfill({
        json: {
          items: [
            { name: 'Ada', message: 'Lovely wolf!', createdAt: '2026-12-01T10:00:00Z' },
            { name: 'Grace', message: 'Thanks for the notes.', createdAt: '2026-11-20T10:00:00Z' },
          ],
          page: 0,
          totalPages: 1,
        },
      })
    const body = request.postDataJSON()
    posts.push(body)
    if (body.message.trim().length < 2)
      return route.fulfill({
        status: 400,
        json: { errors: { message: 'Use between 2 and 500 characters for your message.' } },
      })
    return route.fulfill({ status: 202, json: { status: 'PENDING' } })
  })

  await page.goto('/guestbook')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Leave a mark.')
  await expect(page.getByRole('heading', { name: 'Ada', exact: true })).toBeVisible()
  await expect(page.getByText('Thanks for the notes.')).toBeVisible()

  const submit = page.getByRole('button', { name: 'Sign the guestbook', exact: true })
  await page.getByLabel('Name', { exact: true }).fill('Linus')
  // Spaces pass the browser's own length check; the server trims and refuses them.
  await page.getByLabel('Message', { exact: true }).fill('   ')
  await expect(submit).toBeDisabled()
  await page.getByRole('button', { name: 'Complete test verification' }).click()
  await submit.click()
  await expect(page.getByRole('alert')).toHaveText('Please check the highlighted fields.')
  await expect(page.getByText('Use between 2 and 500 characters for your message.')).toBeVisible()

  await page.getByLabel('Message', { exact: true }).fill('Hello from the terminal!')
  await page.getByRole('button', { name: 'Complete test verification' }).click()
  await submit.click()
  await expect(page.getByRole('status')).toHaveText(
    'Thanks! Your message appears in a moment, after a short check.',
  )
  await expect(page.getByLabel('Message', { exact: true })).toHaveValue('')
  expect(posts.at(-1)).toEqual({
    name: 'Linus',
    message: 'Hello from the terminal!',
    website: '',
    captchaToken: 'browser-test-token',
  })
})

test('guestbook shows a message that is published while the page is open', async ({ page }) => {
  const ada = { name: 'Ada', message: 'Lovely wolf!', createdAt: '2026-12-01T10:00:00Z' }
  const linus = {
    name: 'Linus',
    message: 'Live from the terminal.',
    createdAt: '2026-12-06T10:00:00Z',
  }
  let items = [ada]
  let stream
  let streamOpened
  const opened = new Promise((resolve) => (streamOpened = resolve))
  await page.route(
    (url) => url.pathname === '/api/guestbook/stream',
    (route) => {
      stream = route
      streamOpened()
    },
  )
  await page.route(
    (url) => url.pathname === '/api/guestbook',
    (route) => route.fulfill({ json: { items, page: 0, totalPages: 1 } }),
  )

  await page.goto('/guestbook')
  await expect(page.getByRole('heading', { name: 'Ada', exact: true })).toBeVisible()
  await opened
  // The check published Linus' entry; the server announces it on the open stream.
  items = [linus, ada]
  await stream.fulfill({
    contentType: 'text/event-stream',
    body: 'retry: 600000\nevent: changed\ndata: guestbook\n\n',
  })
  const arrived = page.locator('.guestbook-entry', { hasText: 'Live from the terminal.' })
  await expect(arrived).toBeVisible()
  await expect(arrived).toHaveClass(/is-fresh/)
  await expect(page.locator('.guestbook-entry', { hasText: 'Lovely wolf!' })).not.toHaveClass(
    /is-fresh/,
  )
})
