import { test, expect } from './fixtures.js'

test('guestbook lists messages and accepts a new one after verification', async ({ page }) => {
  const posts = []
  await page.route('**/api/guestbook**', async (route) => {
    const request = route.request()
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
    if (body.message.length < 2)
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
  await page.getByLabel('Message', { exact: true }).fill('x')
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
