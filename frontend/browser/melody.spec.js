import { test, expect } from './fixtures.js'
import { expectNoOverflow } from './support.js'
import { createMelody, decodeMelody, encodeMelody } from '../src/melody.js'

const cell = (page, row, step) =>
  page.getByRole('button', { name: `${row}, step ${step}`, exact: true })
const inAddress = (page) => decodeMelody(new URL(page.url()).searchParams.get('tune'))

test('a melody can be drawn, kept and shared as a link', async ({ page, context }) => {
  // Keeps what the page copies, without the real clipboard.
  await page.addInitScript(() => {
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText: async (text) => (window.copied = text) },
    })
  })
  await page.goto('/arcade/melody-maker')
  await page.getByRole('button', { name: 'Clear', exact: true }).click()
  await expect(page.getByRole('button', { name: 'Copy link', exact: true })).toBeDisabled()
  await cell(page, 'C5', 1).click()
  await cell(page, 'Bass drum', 5).click()
  await expect(cell(page, 'C5', 1)).toHaveAttribute('aria-pressed', 'true')
  await page.getByLabel('Sound', { exact: true }).selectOption('triangle')
  await expectNoOverflow(page)

  await page.getByRole('button', { name: 'Copy link', exact: true }).click()
  await expect(page.getByText('Link copied.')).toBeVisible()
  const copied = await page.evaluate(() => window.copied)
  expect(copied).toBe(page.url())

  // A later visit without the link continues where the visitor was.
  await page.goto('/arcade/melody-maker')
  await expect(page.locator('.melody-cell.is-on')).toHaveCount(2)

  // Somebody else opens the link in a browser that knows nothing.
  const other = await context.newPage()
  await other.addInitScript(() => localStorage.removeItem('melody-draft'))
  await other.route('**/api/**', (route) => route.fulfill({ status: 204 }))
  await other.goto(copied)
  await expect(cell(other, 'C5', 1)).toHaveAttribute('aria-pressed', 'true')
  await expect(cell(other, 'Bass drum', 5)).toHaveAttribute('aria-pressed', 'true')
  await expect(other.locator('.melody-cell.is-on')).toHaveCount(2)
  await expect(other.getByLabel('Sound', { exact: true })).toHaveValue('triangle')
  await other.close()
})

test('dragging draws a row of notes and the keyboard works too', async ({ page }) => {
  await page.goto(`/arcade/melody-maker?tune=${encodeMelody(createMelody())}`)
  const from = await cell(page, 'G4', 3).boundingBox()
  const to = await cell(page, 'G4', 6).boundingBox()
  await page.mouse.move(from.x + from.width / 2, from.y + from.height / 2)
  await page.mouse.down()
  await page.mouse.move(to.x + to.width / 2, to.y + to.height / 2, { steps: 12 })
  await page.mouse.up()
  await expect(page.locator('.melody-cell.is-on')).toHaveCount(4)

  await cell(page, 'G4', 3).focus()
  await page.keyboard.press('ArrowUp')
  await expect(cell(page, 'A4', 3)).toBeFocused()
  await page.keyboard.press('Space')
  await expect(cell(page, 'A4', 3)).toHaveAttribute('aria-pressed', 'true')
  await page.keyboard.press('Enter')
  await expect(cell(page, 'A4', 3)).toHaveAttribute('aria-pressed', 'false')
  const { cells } = inAddress(page)
  expect(cells.flat().filter(Boolean)).toHaveLength(4)
})

test('playing moves through the steps until it stops', async ({ page }) => {
  await page.goto('/arcade/melody-maker')
  await page.getByRole('button', { name: 'Play', exact: true }).click()
  // The playhead is one column of all rows, and moves on.
  await expect(page.locator('.melody-cell.is-now')).toHaveCount(11)
  const step = () =>
    page.evaluate(() => document.querySelector('.melody-cell.is-now')?.dataset.step)
  const first = await step()
  await expect.poll(step).not.toBe(first)
  await page.getByRole('button', { name: 'Stop', exact: true }).click()
  await expect(page.locator('.melody-cell.is-now')).toHaveCount(0)
})

test('a damaged link explains itself and leaves a working melody', async ({ page }) => {
  await page.goto('/arcade/melody-maker?tune=nonsense')
  await expect(page.getByRole('alert')).toHaveText(
    'This link does not hold a melody, so here is another one.',
  )
  await expect(page.locator('.melody-cell.is-on').first()).toBeVisible()
  await page.getByRole('button', { name: 'Surprise me', exact: true }).click()
  await expect(page.getByRole('alert')).toHaveCount(0)
  expect(inAddress(page)).not.toBeNull()
})
