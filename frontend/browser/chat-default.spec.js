import { test, expect } from './fixtures.js'

test('chat defaults open without stealing focus and remembers dismissal across tabs', async ({
  page,
  context,
}) => {
  await page.goto('/')
  const dialog = page.getByRole('dialog', { name: "Janek's assistant", exact: true })
  await expect(dialog).toBeVisible()
  await expect(dialog.getByLabel('Your chat message')).not.toBeFocused()
  const launcher = page.locator('.chat-launcher')
  await expect(launcher).not.toBeVisible()
  await expect(page.getByRole('button', { name: 'Close chat', exact: true })).toHaveCount(1)
  const other = await context.newPage()
  try {
    await other.route('**/api/projects', (route) => route.fulfill({ json: [] }))
    await other.goto('/')
    await expect(other.getByRole('dialog')).toBeVisible()
    await dialog.getByRole('button', { name: 'Close chat', exact: true }).click()
    await expect(dialog).toHaveCount(0)
    await expect(other.getByRole('dialog')).toHaveCount(0)
    await page.reload()
    await expect(dialog).toHaveCount(0)
    await expect(launcher).toHaveAccessibleName("Open Janek's assistant")
    await expect(launcher.locator('.chat-launcher-label')).toHaveText('Ask Janek')
    await expect(launcher.locator('.chat-launcher-label')).toHaveCSS('opacity', '1')
    const closedBox = await launcher.boundingBox()
    const labelBox = await launcher.locator('.chat-launcher-label').boundingBox()
    expect(labelBox.x).toBeGreaterThan(closedBox.x)
    expect(labelBox.x + labelBox.width).toBeLessThan(closedBox.x + closedBox.width)
    await expect(launcher).toHaveCSS('animation-name', 'none')
    await page.emulateMedia({ reducedMotion: 'no-preference' })
    await expect(launcher).toHaveCSS('animation-name', /chat-attention/)
    await expect(launcher).toHaveCSS('animation-iteration-count', '2')
    await launcher.click()
    await expect(dialog.getByLabel('Your chat message')).toBeFocused()
    await expect(launcher).not.toBeVisible()
    await expect(page.getByRole('button', { name: 'Close chat', exact: true })).toHaveCount(1)
    await expect(other.getByRole('dialog')).toBeVisible()
    await page.reload()
    await expect(dialog).toBeVisible()
    await expect(dialog.getByLabel('Your chat message')).not.toBeFocused()
  } finally {
    await other.close()
  }
})
