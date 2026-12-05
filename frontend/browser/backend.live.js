import { test, expect, openMenu, expectNoOverflow } from './support.js'

test('public project list and detail agree with the running Spring API', async ({
  page,
  request,
}) => {
  // Fail explicitly when Spring is unavailable; never silently skip integration evidence.
  const response = await request.get('/api/projects', { headers: { 'Accept-Language': 'en' } })
  expect(response.ok(), 'Start Spring on port 8080 using STARTUP.md before the live check').toBe(
    true,
  )
  const projects = await response.json()
  expect(Array.isArray(projects)).toBe(true)
  expect(projects.length, 'The live check needs at least one public project').toBeGreaterThan(0)
  const project = projects[0]
  const writes = []
  await page.route('**/api/**', async (route) => {
    if (route.request().method() === 'GET') return route.continue()
    writes.push(`${route.request().method()} ${new URL(route.request().url()).pathname}`)
    return route.abort('blockedbyclient')
  })
  await page.goto('/projects')
  // The assistant opens for new visitors; dismiss it before this project-only journey.
  await page.getByRole('dialog').getByRole('button', { name: 'Close chat', exact: true }).click()
  await page.getByRole('link', { name: `Read about ${project.title}`, exact: true }).click()
  await expect(page).toHaveURL(new RegExp(`/projects/${project.id}$`))
  await expect(page.getByRole('heading', { level: 1 })).toHaveText(project.title)
  await expect(page.getByText(project.description, { exact: true })).toBeVisible()
  const dutchResponse = await request.get(`/api/projects/${project.id}`, {
    headers: { 'Accept-Language': 'nl' },
  })
  expect(dutchResponse.ok()).toBe(true)
  const dutchProject = await dutchResponse.json()
  await openMenu(page)
  await page.getByRole('button', { name: 'Nederlands', exact: true }).click()
  await page.keyboard.press('Escape')
  await expect(page.locator('html')).toHaveAttribute('lang', 'nl')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText(dutchProject.title)
  await expect(page.getByText(dutchProject.description, { exact: true })).toBeVisible()
  await expectNoOverflow(page)
  expect(writes, 'Live smoke checks must not write application data').toEqual([])
})
