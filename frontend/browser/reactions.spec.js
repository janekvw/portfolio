import { test, expect } from './fixtures.js'

test('reactions show counts, toggle with the visitor id and roll back on failure', async ({
  page,
}) => {
  const visitor = '0b8f5a9e-3c1d-4e2f-9a7b-1c2d3e4f5a6b'
  await page.addInitScript((id) => localStorage.setItem('reaction-visitor', id), visitor)
  const writes = []
  let summary = { counts: { HEART: 2, STAR: 1, IDEA: 0, PAW: 0 }, mine: ['STAR'] }
  let failNext = false
  await page.route('**/api/reactions/PROJECT/41**', async (route) => {
    const request = route.request()
    if (request.method() === 'GET') {
      expect(request.headers()['reaction-visitor']).toBe(visitor)
      return route.fulfill({ json: summary })
    }
    const reaction = new URL(request.url()).pathname.split('/').pop()
    const body = request.postDataJSON()
    writes.push({ reaction, ...body })
    if (failNext) return route.fulfill({ status: 503, json: {} })
    const mine = body.active
      ? [...summary.mine, reaction]
      : summary.mine.filter((item) => item !== reaction)
    summary = {
      counts: { ...summary.counts, [reaction]: summary.counts[reaction] + (body.active ? 1 : -1) },
      mine,
    }
    return route.fulfill({ json: summary })
  })

  await page.goto('/projects/41')
  const reactions = page.getByRole('region', { name: 'Reactions', exact: true })
  const heart = reactions.getByRole('button', { name: 'Heart: 2', exact: true })
  await expect(heart).toHaveAttribute('aria-pressed', 'false')
  await expect(reactions.getByRole('button', { name: 'Star: 1', exact: true })).toHaveAttribute(
    'aria-pressed',
    'true',
  )

  await heart.click()
  const pressedHeart = reactions.getByRole('button', { name: 'Heart: 3', exact: true })
  await expect(pressedHeart).toHaveAttribute('aria-pressed', 'true')
  await pressedHeart.click()
  await expect(heart).toHaveAttribute('aria-pressed', 'false')
  expect(writes).toEqual([
    { reaction: 'HEART', visitor, active: true },
    { reaction: 'HEART', visitor, active: false },
  ])

  failNext = true
  const paw = reactions.getByRole('button', { name: 'Wolf paw: 0', exact: true })
  await paw.click()
  await expect(reactions.getByRole('status')).toHaveText(
    'Your reaction could not be saved. Please try again later.',
  )
  await expect(paw).toHaveAttribute('aria-pressed', 'false')
})
