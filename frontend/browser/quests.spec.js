import { test, expect } from './fixtures.js'

const WOLF = 'Say hello to the wolf'

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('site-chat-dismissed', 'true'))
})

test('the HUD shows quest progress and opens the quest log', async ({ page }) => {
  await page.goto('/')
  const hud = page.getByRole('group', { name: 'Game menu', exact: true })
  await expect(hud.getByRole('button', { name: 'Quests: 0 of 9 complete' })).toBeVisible()

  await page.goto('/old-page')
  await expect(page.getByText('Quest complete: Off the map', { exact: true })).toBeVisible()
  await hud.getByRole('button', { name: 'Quests: 1 of 9 complete' }).click()
  const log = page.getByRole('dialog', { name: 'Quest log.' })
  await expect(log).toBeVisible()
  await expect(log.getByText('1 of 9 complete', { exact: true })).toBeVisible()
  await expect(log.getByRole('listitem').filter({ hasText: 'Off the map' })).toContainText(
    'Complete',
  )
  await expect(log.getByRole('listitem').filter({ hasText: 'Bookworm' })).toContainText('Not yet')

  page.once('dialog', (dialog) => dialog.accept())
  await log.getByRole('button', { name: 'Start over', exact: true }).click()
  await expect(log.getByText('0 of 9 complete', { exact: true })).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(log).toBeHidden()
})

test('bones from the bag make the wolf happy', async ({ page }) => {
  await page.goto('/')
  const bag = page.getByRole('button', { name: 'Bag: 3 bones', exact: true })
  await bag.click()
  const bones = page.getByRole('button', { name: 'Give a bone to the wolf', exact: true })
  await expect(bones).toHaveCount(3)

  // Choosing a bone gives it directly, which also works from the keyboard.
  await bones.first().click()
  await expect(page.locator('.wolf-heart').first()).toBeVisible()
  await expect(page.getByText('Quest complete: Good friend', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Bag: 2 bones', exact: true })).toBeVisible()

  // Dragging a bone onto the wolf gives it too.
  const bone = await bones.first().boundingBox()
  await page.mouse.move(bone.x + bone.width / 2, bone.y + bone.height / 2)
  await page.mouse.down()
  await page.mouse.move(bone.x + 40, bone.y - 40, { steps: 4 })
  const wolf = await page.locator('.wolf-actor').boundingBox()
  await page.mouse.move(wolf.x + wolf.width / 2, wolf.y + wolf.height / 2, { steps: 8 })
  await page.mouse.up()
  await expect(page.getByRole('button', { name: 'Bag: 1 bone', exact: true })).toBeVisible()
})

test('away from home the bag points to the wolf', async ({ page }) => {
  await page.goto('/about')
  await page.getByRole('button', { name: /^Bag:/ }).click()
  await expect(page.getByText('The wolf lives on the home page.')).toBeVisible()
  await expect(
    page.getByRole('button', { name: 'Give a bone to the wolf', exact: true }).first(),
  ).toBeDisabled()
  await page.getByRole('link', { name: 'Visit the wolf', exact: true }).click()
  await expect(page).toHaveURL(/\/$/)
})

test('each howl shows its number in the pack', async ({ page }) => {
  await page.goto('/')
  const howl = page.waitForRequest(
    (request) => request.method() === 'POST' && new URL(request.url()).pathname === '/api/howls',
  )
  await page.getByRole('button', { name: WOLF, exact: true }).click()
  expect((await howl).postDataJSON().id).toMatch(/^[0-9a-f-]{36}$/)
  await expect(page.getByText('Howl #1,234 for the pack')).toBeVisible()
  // Own howls never come back as another wolf, and the message goes away again.
  await expect(page.getByText(/other wol(f|ves) howls? along/i)).toHaveCount(0)
  await expect(page.getByText('Howl #1,234 for the pack')).toHaveCount(0, { timeout: 5000 })
})

test('fast howling updates one message instead of queueing', async ({ page }) => {
  let total = 100
  await page.route('**/api/howls', (route) =>
    route.fulfill({ json: { id: route.request().postDataJSON().id, total: ++total } }),
  )
  await page.goto('/')
  const wolf = page.getByRole('button', { name: WOLF, exact: true })
  for (let index = 0; index < 4; index++) await wolf.click()
  await expect(page.getByText('Howl #104 for the pack')).toBeVisible()
  await expect(page.locator('.hud-toast')).toHaveCount(1)
})

test('howls from other visitors add up in one message', async ({ page }) => {
  // Registered after the shared fixture, so this route answers first.
  const howl = (id, total) => `event: howl\ndata: {"id":"${id}","total":${total}}\n\n`
  await page.route('**/api/howls/stream', (route) =>
    route.fulfill({
      contentType: 'text/event-stream',
      body: `retry: 600000\n${howl('a', 50)}${howl('b', 51)}`,
    }),
  )
  await page.goto('/')
  await expect(page.getByText('2 other wolves howl along')).toBeVisible()
  await expect(page.locator('.hud-toast')).toHaveCount(1)
})

test('the HUD, its bag and the chat button never cover each other', async ({ page }) => {
  await page.goto('/')
  const hud = page.getByRole('group', { name: 'Game menu', exact: true })
  const chat = await page.locator('.chat-launcher').boundingBox()
  for (const button of await hud.getByRole('button').all()) {
    const box = await button.boundingBox()
    expect(box.x + box.width).toBeLessThan(chat.x)
  }
  await hud.getByRole('button', { name: /^Bag/ }).click()
  const panel = await page.locator('.bone-bag-panel').boundingBox()
  expect(panel.x).toBeGreaterThanOrEqual(0)
  expect(panel.x + panel.width).toBeLessThanOrEqual(page.viewportSize().width)
  expect(panel.y).toBeGreaterThanOrEqual(0)
})
