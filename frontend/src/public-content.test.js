import { test } from 'node:test'
import assert from 'node:assert/strict'
import { fetchPublicContent, initialContentUrl, preloadPublicContent } from './public-content.js'

const options = (locale = 'en', signal) => ({ headers: { 'Accept-Language': locale }, signal })

function fixture(context) {
  preloadPublicContent('/about', '', 'en')
  context.after(() => preloadPublicContent('/about', '', 'en'))
  return context.mock.method(globalThis, 'fetch', async () => new Response('{}'))
}

test('initial data routes match pagination and encoded detail routes without preloading admin data', () => {
  assert.equal(initialContentUrl('/'), '/api/projects')
  assert.equal(initialContentUrl('/projects/1'), '/api/projects/1')
  assert.equal(initialContentUrl('/journal/a%20story'), '/api/journal/a%20story')
  assert.equal(initialContentUrl('/journal', '?page=2'), '/api/journal?page=2&size=6')
  assert.equal(
    initialContentUrl('/journal', '?page=2&q=Spring%20Boot'),
    '/api/journal?page=2&size=6&q=Spring%20Boot',
  )
  assert.equal(initialContentUrl('/journal', '?q=one&q=two'), '/api/journal?page=0&size=6')
  assert.equal(initialContentUrl('/journal', '?page=bad'), '/api/journal?page=0&size=6')
  assert.equal(initialContentUrl('/journal', '?page=1&page=2'), '/api/journal?page=0&size=6')
  for (const path of ['/admin', '/admin/journal', '/contact', '/journal/%zz']) {
    assert.equal(initialContentUrl(path), undefined)
  }
})

test('the first view shares its in-flight request; a later visit fetches fresh CMS content', async (context) => {
  const fetch = fixture(context)
  preloadPublicContent('/journal', '', 'en')
  const first = await fetchPublicContent('/api/journal?page=0&size=6', options())
  assert.equal(fetch.mock.calls.length, 1)
  await first.json()
  const next = await fetchPublicContent('/api/journal?page=0&size=6', options())
  assert.equal(fetch.mock.calls.length, 2)
  assert.notEqual(first, next)
  await next.json()
})

test('a changed language or destination cannot consume the wrong initial response', async (context) => {
  const fetch = fixture(context)
  preloadPublicContent('/journal', '', 'en')
  await fetchPublicContent('/api/journal?page=0&size=6', options('nl'))
  assert.equal(fetch.mock.calls.length, 2)
  assert.equal(fetch.mock.calls[1].arguments[1].headers['Accept-Language'], 'nl')
  preloadPublicContent('/journal', '', 'en')
  await fetchPublicContent('/api/projects', options())
  assert.equal(fetch.mock.calls.at(-1).arguments[0], '/api/projects')
})

test('a failed preload reaches the normal view error handling and does not prevent retry', async (context) => {
  const fetch = fixture(context)
  fetch.mock.mockImplementationOnce(() => Promise.reject(new Error('offline')))
  preloadPublicContent('/journal', '', 'en')
  await assert.rejects(fetchPublicContent('/api/journal?page=0&size=6', options()), /offline/)
  await fetchPublicContent('/api/journal?page=0&size=6', options())
  assert.equal(fetch.mock.calls.length, 2)
})

test('an expired preload is discarded instead of serving stale content', async (context) => {
  const fetch = fixture(context)
  const clock = context.mock.method(Date, 'now', () => 0)
  preloadPublicContent('/journal', '', 'en')
  clock.mock.mockImplementation(() => 10001)
  await fetchPublicContent('/api/journal?page=0&size=6', options())
  assert.equal(fetch.mock.calls.length, 2)
})

test('an already cancelled view retains native fetch cancellation', async (context) => {
  const fetch = fixture(context)
  preloadPublicContent('/journal', '', 'en')
  const signal = AbortSignal.abort()
  await fetchPublicContent('/api/journal?page=0&size=6', options('en', signal))
  assert.equal(fetch.mock.calls.length, 2)
  assert.equal(fetch.mock.calls[1].arguments[1].signal, signal)
})
