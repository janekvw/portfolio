import { test, expect } from './fixtures.js'
import { expectNoOverflow } from './support.js'
import { replayRun } from '../src/wolf-run.js'

const SEED = 5

// A server that starts every run on the same course and keeps the scores it receives.
async function serveGame(
  page,
  { scores = [], runs = true, save, country = null, number = 1 } = {},
) {
  const received = []
  await page.route(
    (url) => url.pathname.startsWith('/api/game/'),
    (route) => {
      const request = route.request()
      if (new URL(request.url()).pathname === '/api/game/runs')
        return runs
          ? route.fulfill({ status: 201, json: { id: 'run-1', seed: SEED, country } })
          : route.fulfill({ status: 503, body: '' })
      if (request.method() === 'GET') return route.fulfill({ json: scores })
      const body = request.postDataJSON()
      received.push(body)
      if (save) return route.fulfill(save)
      const { score } = replayRun(SEED, body.toggles)
      const mine = { name: body.name, number, country: body.flag ? country : null, score }
      const list = [...scores, mine].sort((a, b) => b.score - a.score)
      return route.fulfill({
        status: 201,
        json: { name: body.name, number, score, rank: list.indexOf(mine) + 1, scores: list },
      })
    },
  )
  return received
}
const stage = (page) => page.getByRole('application', { name: 'Wolf Run' })
const nameField = (page) => page.getByLabel('Your name on the list')

test('a run ends at an obstacle and the player saves a name', async ({ page }) => {
  const received = await serveGame(page, { scores: [{ name: 'Luna', number: 1, score: 900 }] })
  await page.goto('/arcade/wolf-run')
  await expect(page.getByRole('listitem').filter({ hasText: 'Luna' })).toContainText('900')
  // Space starts the run and then jumps; afterwards the wolf runs into something.
  await stage(page).press('Space')
  await page.waitForTimeout(600)
  await page.keyboard.press('Space')
  await expect(nameField(page)).toBeVisible({ timeout: 15000 })
  await expectNoOverflow(page)

  await nameField(page).fill('Roedel')
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByText('Saved! You are number 2.')).toBeVisible()
  // One press and one release of the jump, and no score: the server works that out.
  expect(received).toEqual([
    {
      run: 'run-1',
      player: expect.stringMatching(/^[0-9a-f-]{36}$/),
      name: 'Roedel',
      flag: false,
      toggles: [expect.any(Number), expect.any(Number)],
    },
  ])
  const { score } = replayRun(SEED, received[0].toggles)
  await expect(page.getByRole('listitem').filter({ hasText: 'Roedel' })).toContainText(`${score}`)
  await expect(page.locator('.game-result')).toHaveText(`${score} points`)

  // After saving, space starts the next run, and the name is remembered.
  await page.waitForTimeout(500)
  await page.keyboard.press('Space')
  await expect(page.locator('.game-result')).toBeHidden()
  await page.reload()
  await expect(page.getByText(`Record ${score}`)).toBeVisible()
})

test('a shared name gets a number, and a flag shows the country', async ({ page }) => {
  const received = await serveGame(page, {
    scores: [{ name: 'Luna', number: 1, country: 'BE', score: 900 }],
    country: 'NL',
    number: 2,
  })
  const rows = page.locator('.game-scores li')
  await page.goto('/arcade/wolf-run')
  await expect(rows.getByRole('img', { name: 'Belgium' })).toBeVisible()
  await page.getByRole('button', { name: 'Start', exact: true }).click()
  await nameField(page).fill('Luna', { timeout: 15000 })
  const flag = page.getByRole('checkbox', { name: 'Show my country' })
  await expect(flag).toBeChecked()
  await expectNoOverflow(page)
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByText('Saved as Luna #2! You are number 2.')).toBeVisible()
  await expect(rows.nth(1)).toContainText('Luna #2')
  await expect(rows.nth(1)).toHaveClass(/is-mine/)
  await expect(rows.nth(0)).not.toHaveClass(/is-mine/)
  // The drawing itself arrived, not only its name.
  const drawing = rows.nth(1).getByRole('img', { name: 'Netherlands' })
  await expect.poll(() => drawing.evaluate((image) => image.naturalWidth)).toBeGreaterThan(0)

  // Declining is remembered, and the same browser stays the same player.
  await page.getByRole('button', { name: 'Run again', exact: true }).click()
  await expect(nameField(page)).toBeVisible({ timeout: 15000 })
  await flag.uncheck()
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByText('Saved as Luna #2!')).toBeVisible()
  expect(received.map((body) => body.flag)).toEqual([true, false])
  expect(received[1].player).toBe(received[0].player)
  await page.reload()
  await page.getByRole('button', { name: 'Start', exact: true }).click()
  await expect(flag).not.toBeChecked({ timeout: 15000 })
})

test('a tap or click starts and jumps', async ({ page }) => {
  const received = await serveGame(page)
  await page.goto('/arcade/wolf-run')
  await expect(page.getByText('Nobody is on the list yet.')).toBeVisible()
  await page.getByRole('button', { name: 'Start', exact: true }).click()
  await page.waitForTimeout(400)
  await stage(page).click({ position: { x: 60, y: 60 } })
  await expect(nameField(page)).toBeVisible({ timeout: 15000 })
  await nameField(page).fill('Tik')
  await nameField(page).press('Enter')
  await expect(page.getByText('Saved! You are number 1.')).toBeVisible()
  expect(received[0].toggles).toHaveLength(2)
})

test('the game works without a server, but says the score is not kept', async ({ page }) => {
  await serveGame(page, { runs: false })
  await page.goto('/arcade/wolf-run')
  await page.getByRole('button', { name: 'Start', exact: true }).click()
  await expect(page.getByText('This score cannot be saved')).toBeVisible({ timeout: 15000 })
  await expect(nameField(page)).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Run again', exact: true })).toBeVisible()
})

test('a refused name can be corrected', async ({ page }) => {
  await serveGame(page, { save: { status: 400, json: {} } })
  await page.goto('/arcade/wolf-run')
  await page.getByRole('button', { name: 'Start', exact: true }).click()
  await nameField(page).fill('<b>', { timeout: 15000 })
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('alert')).toHaveText('Use up to 12 letters, numbers or spaces.')
  await expect(nameField(page)).toHaveValue('<b>')
})

test('the arcade leads to every machine', async ({ page }) => {
  await serveGame(page)
  await page.route(
    (url) => url.pathname === '/api/canvas',
    (route) => route.fulfill({ json: { size: 64, cells: '5'.repeat(64 * 64), waitSeconds: 0 } }),
  )
  await page.route(
    (url) => url.pathname === '/api/canvas/stream',
    (route) => route.fulfill({ contentType: 'text/event-stream', body: 'retry: 600000\n\n' }),
  )
  await page.goto('/arcade')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Pick a machine.')
  // The cabinet shows the real drawing.
  const screen = page.locator('.is-paper canvas')
  await expect
    .poll(() =>
      screen.evaluate((canvas) => canvas.getContext('2d').getImageData(0, 0, 1, 1).data[3]),
    )
    .toBe(255)
  await expectNoOverflow(page)
  await page.getByRole('link', { name: /^Wolf Run/ }).click()
  await expect(page).toHaveURL(/\/arcade\/wolf-run$/)
  await page.goBack()
  await page.getByRole('link', { name: /^Pixel canvas/ }).click()
  await expect(page).toHaveURL(/\/canvas$/)
  await page.goBack()
  await page.getByRole('link', { name: /^Melody maker/ }).click()
  await expect(page).toHaveURL(/\/arcade\/melody-maker$/)
})
