import { test, expect } from './fixtures.js'

test('chat starts closed and remembers being left open across tabs', async ({
  page,
  context,
}, testInfo) => {
  await page.goto('/')
  const dialog = page.getByRole('dialog', { name: "Janek's assistant", exact: true })
  const launcher = page.locator('.chat-launcher')
  await expect(dialog).toHaveCount(0)
  await expect(launcher).toBeVisible()
  await expect(launcher).toHaveAccessibleName("Open Janek's assistant")
  const label = launcher.locator('.chat-launcher-label')
  if (testInfo.project.name === 'mobile') {
    // Phones show only the icon, so the launcher does not cover page buttons.
    await expect(label).toBeHidden()
  } else {
    await expect(label).toHaveText('Ask Janek')
    const closedBox = await launcher.boundingBox()
    const labelBox = await label.boundingBox()
    expect(labelBox.x).toBeGreaterThan(closedBox.x)
    expect(labelBox.x + labelBox.width).toBeLessThan(closedBox.x + closedBox.width)
  }
  await expect(launcher).toHaveCSS('animation-name', 'none')
  await page.emulateMedia({ reducedMotion: 'no-preference' })
  await expect(launcher).toHaveCSS('animation-name', /chat-attention/)
  await expect(launcher).toHaveCSS('animation-iteration-count', '2')

  const other = await context.newPage()
  try {
    await other.route('**/api/projects', (route) => route.fulfill({ json: [] }))
    await other.goto('/')
    await expect(other.getByRole('dialog')).toHaveCount(0)
    await launcher.click()
    await expect(dialog.getByLabel('Your chat message')).toBeFocused()
    await expect(launcher).not.toBeVisible()
    await expect(page.getByRole('button', { name: 'Close chat', exact: true })).toHaveCount(1)
    await expect(other.getByRole('dialog')).toBeVisible()
    await page.reload()
    await expect(dialog).toBeVisible()
    await expect(dialog.getByLabel('Your chat message')).not.toBeFocused()
    await dialog.getByRole('button', { name: 'Close chat', exact: true }).click()
    await expect(other.getByRole('dialog')).toHaveCount(0)
    await page.reload()
    await expect(dialog).toHaveCount(0)
  } finally {
    await other.close()
  }
})
