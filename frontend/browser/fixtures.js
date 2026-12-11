import { test as base, expect } from './support.js'

export function projectFor(language) {
  return {
    id: 41,
    title: language.startsWith('nl') ? 'Een eigen werkbank' : 'A personal workbench',
    description: language.startsWith('nl') ? 'Gebouwd met aandacht.' : 'Built with care.',
    technologies: ['Java', 'Vue'],
    challenge: 'Keep draft work private.',
    approach: 'Publish a deliberate snapshot.',
    outcome: 'Readers see the published work.',
    images: [],
  }
}

export const emptyReactions = { counts: { HEART: 0, STAR: 0, IDEA: 0, PAW: 0 }, mine: [] }

// Browser-only substitute for the external CAPTCHA. No production bypass exists.
const captchaScript = `
  window.turnstile = {
    render(container, options) {
      const button = document.createElement('button');
      button.type = 'button';
      button.textContent = 'Complete test verification';
      button.onclick = () => options.callback('browser-test-token');
      container.appendChild(button);
      return button;
    },
    reset() {},
    remove(button) { button.remove(); }
  };
  window.contactTurnstileReady();
`

export const test = base.extend({
  controlledApi: [
    async ({ page, baseURL }, use) => {
      const unexpected = []
      await page.route('**/*', async (route) => {
        const request = route.request()
        const url = new URL(request.url())
        if (
          url.origin === 'https://challenges.cloudflare.com' &&
          url.pathname === '/turnstile/v0/api.js'
        ) {
          return route.fulfill({ contentType: 'application/javascript', body: captchaScript })
        }
        if (url.origin !== baseURL) {
          unexpected.push(`${request.method()} ${url.origin}${url.pathname}`)
          return route.abort('blockedbyclient')
        }
        if (!url.pathname.startsWith('/api/')) return route.continue()
        const language = request.headers()['accept-language'] || 'en'
        if (request.method() === 'GET' && url.pathname === '/api/guestbook/stream') {
          // A quiet live stream; the long retry keeps the browser from reconnecting during a test.
          return route.fulfill({
            contentType: 'text/event-stream',
            body: 'retry: 600000\n: connected\n\n',
          })
        }
        if (request.method() === 'GET' && url.pathname === '/api/howls/stream') {
          return route.fulfill({
            contentType: 'text/event-stream',
            body: 'retry: 600000\n: connected\n\n',
          })
        }
        if (request.method() === 'POST' && url.pathname === '/api/howls') {
          const { id } = request.postDataJSON()
          return route.fulfill({ json: { id, total: 1234 } })
        }
        if (request.method() === 'GET' && url.pathname === '/api/projects') {
          return route.fulfill({ json: [projectFor(language)] })
        }
        if (request.method() === 'GET' && url.pathname === '/api/projects/41') {
          return route.fulfill({ json: projectFor(language) })
        }
        if (request.method() === 'GET' && url.pathname === '/api/reads/PROJECT/41') {
          return route.fulfill({ json: { total: 12 } })
        }
        if (request.method() === 'GET' && url.pathname.startsWith('/api/reactions/')) {
          return route.fulfill({ json: emptyReactions })
        }
        unexpected.push(`${request.method()} ${url.pathname}`)
        return route.fulfill({ status: 501, json: { error: 'Unexpected browser test request' } })
      })
      await use()
      expect(unexpected, 'Add an explicit fixture for unexpected requests').toEqual([])
    },
    { auto: true },
  ],
})

export { expect }
