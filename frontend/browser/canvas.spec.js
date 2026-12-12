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

test('the drawing replays, can be scrubbed and returns to the live picture', async ({ page }) => {
  await serveCanvas(page, { pixels: { 5: '9' } })
  await page.route(
    (url) => url.pathname === '/api/canvas/history',
    // Red on the first cell, blue on the second, then green on the first.
    (route) => route.fulfill({ json: { start: '.'.repeat(SIZE * SIZE), steps: [5, 16 + 11, 9] } }),
  )
  await page.goto('/canvas')
  await page.getByRole('button', { name: 'Replay', exact: true }).click()
  const moment = page.getByRole('slider')
  await expect(page.getByText('3 of 3 pixels')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Play', exact: true })).toBeVisible()
  expect(await colorAt(page, 0, 0)).toEqual([0x2c, 0x7a, 0x3a, 255])

  await moment.fill('1')
  await expect(page.getByText('1 of 3 pixels')).toBeVisible()
  expect(await colorAt(page, 0, 0)).toEqual([0xb8, 0x32, 0x4f, 255])
  expect((await colorAt(page, 1, 0))[3]).toBe(0)
  await expectNoOverflow(page)

  await page
    .getByRole('group', { name: 'Replay' })
    .getByRole('button', { name: 'Close', exact: true })
    .click()
  await expect(page.getByRole('button', { name: 'Replay', exact: true })).toBeFocused()
  expect((await colorAt(page, 0, 0))[3]).toBe(0)
  expect(await colorAt(page, 5, 0)).toEqual([0x2c, 0x7a, 0x3a, 255])
})

test('an open canvas redraws after moderation', async ({ page }) => {
  let loads = 0
  await serveCanvas(page, { events: 'event: redraw\ndata: {}\n\n' })
  await page.route(
    (url) => url.pathname === '/api/canvas',
    (route) => {
      loads++
      return route.fallback()
    },
  )
  await page.goto('/canvas')
  // Once on opening the page, once when the stream connects, once for the moderation.
  await expect.poll(() => loads).toBe(3)
})

test('the owner takes away a visitor and undoes it', async ({ page }) => {
  const placedAt = '2026-12-12T10:00:00Z'
  const changes = []
  let reverted = false
  let undone = false
  await page.route(
    (url) => url.pathname.startsWith('/api/admin/'),
    (route) => {
      const request = route.request()
      const path = new URL(request.url()).pathname.replace('/api/admin/', '')
      if (path === 'session') return route.fulfill({ json: { username: 'owner' } })
      if (path === 'csrf') return route.fulfill({ json: { headerName: 'X-CSRF', token: 'test' } })
      const gone = reverted && !undone
      if (path === 'canvas/history')
        return route.fulfill({
          json: {
            start: '.'.repeat(SIZE * SIZE),
            steps: gone ? [] : [{ id: 8, x: 10, y: 10, color: 5, placedAt }],
          },
        })
      if (path === 'canvas/cells/10/10')
        return route.fulfill({
          json: [
            { id: 8, color: 5, visitor: 'ab12cd34', placedAt, reverted: gone, visitorPixels: 3 },
          ],
        })
      if (path === 'canvas/reverts')
        return route.fulfill({
          json: reverted
            ? [
                {
                  id: 2,
                  visitor: 'ab12cd34',
                  createdAt: placedAt,
                  undoneAt: undone ? placedAt : null,
                  pixels: 3,
                },
              ]
            : [],
        })
      changes.push([request.method(), path, request.postDataJSON()])
      if (request.method() === 'DELETE') {
        undone = true
        return route.fulfill({ status: 204 })
      }
      reverted = true
      return route.fulfill({ status: 201, json: { id: 2 } })
    },
  )
  page.on('dialog', (dialog) => dialog.accept())
  await page.goto('/admin/canvas')
  const canvas = page.getByRole('img', { name: 'Shared canvas, 64 by 64 cells' })
  await expect(page.getByText('1 of 1 pixels')).toBeVisible()
  const { width } = await canvas.boundingBox()
  await canvas.click({ position: { x: (10.5 * width) / SIZE, y: (10.5 * width) / SIZE } })
  await page.getByRole('button', { name: "Take away this visitor's pixels" }).click()
  await expect(page.getByText('The canvas has been changed.')).toBeVisible()
  await expect(page.getByText('Nothing has been drawn yet.')).toBeVisible()
  await page.getByRole('button', { name: 'Undo', exact: true }).click()
  await expect(page.getByText('Undone', { exact: true })).toBeVisible()
  await expect(page.getByText('1 of 1 pixels')).toBeVisible()
  expect(changes).toEqual([
    ['POST', 'canvas/reverts/visitor', { pixelId: 8 }],
    ['DELETE', 'canvas/reverts/2', null],
  ])
  await expectNoOverflow(page)
})
