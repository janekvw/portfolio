import { test, expect } from './fixtures.js'
import { expectNoOverflow, openMenu } from './support.js'

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    if (localStorage.getItem('site-chat-dismissed') === null)
      localStorage.setItem('site-chat-dismissed', 'true')
  })
})

test('chat opens accessibly, shows a fact and clears its temporary conversation', async ({
  page,
}) => {
  const requests = []
  await page.route('**/api/chat', async (route) => {
    requests.push(route.request().postDataJSON())
    await route.fulfill({
      json: {
        answer: 'Janek enjoys understanding how APIs and databases fit together.',
        destination: null,
        navigate: false,
        mode: 'guide',
      },
    })
  })
  await page.goto('/')
  const launcher = page.getByRole('button', { name: "Open Janek's assistant", exact: true })
  await launcher.click()
  const dialog = page.getByRole('dialog', { name: "Janek's assistant", exact: true })
  await expect(dialog.getByLabel('Your chat message')).toBeFocused()
  await expect(dialog.getByLabel('Your chat message')).toHaveCSS('font-size', '16px')
  await expect(dialog).not.toContainText(/\bAI\b/)
  await dialog.getByRole('button', { name: 'A fun fact', exact: true }).click()
  await expect(dialog.getByRole('log')).toContainText('Janek enjoys understanding')
  expect(requests).toEqual([{ message: 'Tell me a fun fact about Janek.', history: [] }])
  await dialog.getByLabel('Your chat message').fill('Thanks!')
  await dialog.getByRole('button', { name: 'Send chat message' }).click()
  await expect.poll(() => requests.length).toBe(2)
  expect(requests[1].history.map((turn) => turn.role)).toEqual(['user', 'assistant'])
  const inputBox = await dialog.getByLabel('Your chat message').boundingBox()
  const sendBox = await dialog.getByRole('button', { name: 'Send chat message' }).boundingBox()
  expect(Math.abs(inputBox.y - sendBox.y)).toBeLessThanOrEqual(1)
  expect(Math.abs(inputBox.height - sendBox.height)).toBeLessThanOrEqual(1)
  expect(Math.abs(inputBox.x + inputBox.width - sendBox.x)).toBeLessThanOrEqual(1)
  expect(sendBox.width).toBe(44)
  const iconBox = await dialog
    .getByRole('button', { name: 'Send chat message' })
    .locator('svg')
    .boundingBox()
  expect(
    Math.abs(iconBox.x + iconBox.width / 2 - sendBox.x - sendBox.width / 2),
  ).toBeLessThanOrEqual(0.5)
  expect(
    Math.abs(iconBox.y + iconBox.height / 2 - sendBox.y - sendBox.height / 2),
  ).toBeLessThanOrEqual(0.5)
  const composerBox = await dialog.locator('.chat-composer').boundingBox()
  expect(sendBox.y).toBeGreaterThan(composerBox.y)
  expect(sendBox.y + sendBox.height).toBeLessThan(composerBox.y + composerBox.height)
  expect(sendBox.x + sendBox.width).toBeLessThan(composerBox.x + composerBox.width)
  await expectNoOverflow(page)
  await page.screenshot({ path: test.info().outputPath('chat-open.png') })
  await page.emulateMedia({ colorScheme: 'dark' })
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
  await expect(dialog.locator('.chat-composer')).toHaveCSS('background-color', 'rgb(22, 18, 46)')
  await expect(dialog.getByLabel('Your chat message')).toHaveCSS(
    'background-color',
    'rgba(0, 0, 0, 0)',
  )
  await expect(dialog.getByLabel('Your chat message')).toHaveCSS('color', 'rgb(234, 230, 255)')
  await page.screenshot({ path: test.info().outputPath('chat-dark.png') })
  await page.setViewportSize({ width: 390, height: 460 })
  await expect(dialog.getByLabel('Your chat message')).toBeInViewport()
  await expect.poll(async () => (await dialog.boundingBox()).y).toBeGreaterThanOrEqual(0)
  await expectNoOverflow(page)
  await dialog.getByRole('button', { name: 'Clear chat' }).click()
  await expect(dialog.getByRole('log')).not.toContainText('Janek enjoys understanding')
  await dialog.getByLabel('Your chat message').focus()
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
  await expect(launcher).toBeFocused()
})

test('chat navigates only to public pages and keeps model text inert', async ({ page }) => {
  let next = {
    answer: 'Here is my work.',
    destination: { path: '/projects', label: 'Work' },
    navigate: true,
    mode: 'guide',
  }
  await page.route('**/api/chat', (route) => route.fulfill({ json: next }))
  await page.goto('/')
  await page.getByRole('button', { name: "Open Janek's assistant", exact: true }).click()
  await page.getByRole('button', { name: 'Explore his work', exact: true }).click()
  await expect(page).toHaveURL(/\/projects$/)
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await page.getByRole('button', { name: "Open Janek's assistant", exact: true }).click()
  next = {
    answer: '<img src=x onerror=alert(1)>',
    destination: { path: 'https://example.test', label: 'External' },
    navigate: true,
    mode: 'guide',
  }
  await page.getByLabel('Your chat message').fill('Hello')
  await page.getByRole('button', { name: 'Send chat message' }).click()
  await expect(page.getByRole('log')).toContainText('<img src=x onerror=alert(1)>')
  await expect(page.getByRole('log').locator('img')).toHaveCount(0)
  await expect(page).toHaveURL(/\/projects$/)
  await expect(page.getByRole('link', { name: /External/ })).toHaveCount(0)
})

test('chat preserves failed input and resets into Dutch when language changes', async ({
  page,
}) => {
  await page.route('**/api/chat', (route) => route.fulfill({ status: 429, json: {} }))
  await page.goto('/')
  await page.getByRole('button', { name: "Open Janek's assistant", exact: true }).click()
  await page.getByLabel('Your chat message').fill('A question to keep')
  await page.getByRole('button', { name: 'Send chat message' }).click()
  await expect(page.getByRole('alert')).toContainText('Please try again in 10 minutes')
  await expect(page.getByLabel('Your chat message')).toHaveValue('A question to keep')
  await page.getByRole('dialog').getByRole('button', { name: 'Close chat', exact: true }).click()
  await openMenu(page)
  await page.getByRole('button', { name: 'Nederlands', exact: true }).click()
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: 'Open Janeks assistent', exact: true }).click()
  await expect(page.getByRole('dialog', { name: 'Janeks assistent' })).toBeVisible()
  await expect(page.getByLabel('Jouw chatbericht')).toHaveValue('')
  await expect(page.getByRole('button', { name: 'Een leuk weetje', exact: true })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('dialog', { name: 'Janeks assistent' })).toBeVisible()
})

test('chat offers a page card without navigating until selected', async ({ page }) => {
  await page.route('**/api/chat', (route) =>
    route.fulfill({
      json: {
        answer: 'You can find my work here.',
        destination: { path: '/projects', label: 'Work' },
        navigate: false,
        mode: 'guide',
      },
    }),
  )
  await page.goto('/')
  await page.getByRole('button', { name: "Open Janek's assistant", exact: true }).click()
  await page.getByLabel('Your chat message').fill('Where is your work?')
  await page.getByRole('button', { name: 'Send chat message' }).click()
  const card = page.getByRole('dialog').getByRole('link', { name: 'Take a look around Work' })
  await expect(card).toHaveAttribute('href', '/projects')
  await expect(page).toHaveURL(/\/$/)
  await expectNoOverflow(page)
  await page.screenshot({ path: test.info().outputPath('chat-page-card.png') })
  await card.click()
  await expect(page).toHaveURL(/\/projects$/)
  await expect(page.getByRole('dialog')).toHaveCount(0)
})
