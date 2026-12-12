import { test, expect } from './fixtures.js'
import { expectNoOverflow } from './support.js'

const SIZE = 64

// A canvas API with some pixels; `events` is what the live stream sends on connecting.
async function serveCanvas(page, { pixels = {}, waitSeconds = 0, events = '', place } = {}) {
  const posts = []
  const cells = new Array(SIZE * SIZE).fill('.')
  for (const [cell, color] of Object.entries(pixels)) cells[cell] = color
  await page.route(
    (url) => url.pathname.startsWith('/api/canvas'),
    (route) => {
      const { pathname } = new URL(route.request().url())
      if (pathname === '/api/canvas/stream')
        return route.fulfill({
          contentType: 'text/event-stream',
          body: `retry: 600000\n: connected\n\n${events}`,
        })
      if (pathname === '/api/canvas')
        return route.fulfill({ json: { size: SIZE, cells: cells.join(''), waitSeconds } })
      posts.push(route.request().postDataJSON())
      return route.fulfill(place ?? { status: 201, json: { id: 900, waitSeconds: 60 } })
    },
  )
  return posts
}
const board = (page) => page.getByRole('application', { name: 'Shared canvas, 64 by 64 cells' })
const colorAt = (page, x, y) =>
  board(page).evaluate(
    (canvas, [left, top]) => [...canvas.getContext('2d').getImageData(left, top, 1, 1).data],
    [x, y],
  )
async function clickCell(page, x, y) {
  const box = await board(page).boundingBox()
  const cell = box.width / SIZE
  await board(page).click({ position: { x: (x + 0.5) * cell, y: (y + 0.5) * cell } })
}

test('a visitor places a pixel and then waits', async ({ page }) => {
  const posts = await serveCanvas(page, { pixels: { [2 * SIZE + 3]: '5' } })
  await page.goto('/canvas')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Draw along.')
  await expect.poll(() => colorAt(page, 3, 2)).toEqual([0xb8, 0x32, 0x4f, 255])
  await expect(page.getByRole('button', { name: 'Choose a cell', exact: true })).toBeDisabled()

  await page.getByRole('radio', { name: 'Orange', exact: true }).check()
  await clickCell(page, 12, 30)
  // Choosing a cell alone sends nothing.
  expect(posts).toHaveLength(0)
  await page.getByRole('button', { name: 'Place pixel', exact: true }).click()
  await expect(page.getByText('Placed!')).toBeVisible()
  await expect(page.getByRole('button', { name: /^Next pixel in (1:00|0:5\d)$/ })).toBeDisabled()
  expect(posts).toEqual([{ visitor: expect.any(String), x: 12, y: 30, color: 7 }])
  expect(await colorAt(page, 12, 30)).toEqual([0xe8, 0x87, 0x1e, 255])
  await expectNoOverflow(page)
})

test('pixels from other visitors appear live', async ({ page }) => {
  await serveCanvas(page, {
    events: 'event: pixel\ndata: {"id":7,"x":40,"y":41,"color":9}\n\n',
  })
  await page.goto('/canvas')
  await expect.poll(() => colorAt(page, 40, 41)).toEqual([0x2c, 0x7a, 0x3a, 255])
})

test('the canvas works with the keyboard and explains a refused pixel', async ({ page }) => {
  const posts = await serveCanvas(page, {
    place: { status: 429, json: { id: null, waitSeconds: 42 } },
  })
  await page.goto('/canvas')
  await expect(page.getByRole('button', { name: 'Choose a cell', exact: true })).toBeVisible()
  await board(page).focus()
  // The first arrow starts in the middle, the next ones move.
  for (const key of ['ArrowDown', 'ArrowDown', 'ArrowLeft']) await page.keyboard.press(key)
  await expect(page.getByText('Column 32, row 34')).toBeAttached()
  await page.keyboard.press('Enter')
  await expect(page.getByText('You have to wait a little longer.')).toBeVisible()
  await expect(page.getByRole('button', { name: /^Next pixel in 0:4\d$/ })).toBeDisabled()
  expect(posts[0]).toMatchObject({ x: 31, y: 33, color: 0 })
  expect((await colorAt(page, 31, 33))[3]).toBe(0)
})

test('zooming keeps the chosen cell in view and the page in place', async ({ page }) => {
  await serveCanvas(page)
  await page.goto('/canvas')
  await clickCell(page, 50, 10)
  await page.getByRole('button', { name: 'Zoom in', exact: true }).click()
  await expect(page.locator('.canvas-cursor')).toBeInViewport()
  await expectNoOverflow(page)
  await expect(page.getByRole('button', { name: 'Zoom out', exact: true })).toBeVisible()
})

test('a canvas that fails to load can be retried', async ({ page }) => {
  let broken = true
  await serveCanvas(page)
  await page.route(
    (url) => url.pathname === '/api/canvas',
    (route) => (broken ? route.fulfill({ status: 503, body: '' }) : route.fallback()),
  )
  await page.goto('/canvas')
  const alert = page.getByRole('alert')
  await expect(alert).toContainText('The canvas could not be loaded.')
  broken = false
  await alert.getByRole('button').click()
  await expect(alert).toHaveCount(0)
})
