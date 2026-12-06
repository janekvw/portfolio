import { test, expect } from './fixtures.js'

const java = {
  query: 'java',
  suggestion: null,
  pages: [],
  projects: [{ title: 'A personal workbench', summary: 'Built with care.', path: '/projects/41' }],
  journal: [{ title: 'Notes on Java', summary: 'Small lessons.', path: '/journal/notes' }],
}

test('site search opens with a shortcut, suggests a correction and navigates', async ({ page }) => {
  const queries = []
  await page.route('**/api/search?**', async (route) => {
    const request = route.request()
    const q = new URL(request.url()).searchParams.get('q')
    queries.push({ q, language: request.headers()['accept-language'] })
    if (q === 'javva')
      return route.fulfill({
        json: { query: q, suggestion: 'java', pages: [], projects: [], journal: [] },
      })
    return route.fulfill({ json: java })
  })
  await page.goto('/')
  await page.keyboard.press('/')
  const dialog = page.getByRole('dialog', { name: 'Search', exact: true })
  await expect(dialog).toBeVisible()
  const field = dialog.getByLabel('Search pages, projects and the journal')
  await expect(field).toBeFocused()

  await field.fill('javva')
  await expect(dialog.getByRole('status')).toHaveText('Nothing found for "javva".')
  await dialog.getByRole('button', { name: 'java', exact: true }).click()
  await expect(dialog.getByRole('status')).toHaveText('Found: 2')
  await expect(dialog.getByRole('heading', { name: 'Projects', exact: true })).toBeVisible()
  await expect(dialog.getByRole('heading', { name: 'Journal', exact: true })).toBeVisible()
  expect(queries).toEqual([
    { q: 'javva', language: 'en' },
    { q: 'java', language: 'en' },
  ])

  await dialog.getByRole('link', { name: /A personal workbench/ }).click()
  await expect(page).toHaveURL(/\/projects\/41$/)
  await expect(dialog).not.toBeVisible()
})

test('site search closes with Escape and returns focus to its button', async ({ page }) => {
  await page.goto('/')
  const button = page.getByRole('button', { name: 'Search the site', exact: true })
  await button.click()
  const dialog = page.getByRole('dialog', { name: 'Search', exact: true })
  await expect(dialog).toBeVisible()
  await expect(dialog.getByRole('status')).toHaveText('Tip: press / on any page to search.')
  await page.keyboard.press('Escape')
  await expect(dialog).not.toBeVisible()
  await expect(button).toBeFocused()
})
