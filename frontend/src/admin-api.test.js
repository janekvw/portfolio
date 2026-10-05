import { afterEach, test } from 'node:test'
import assert from 'node:assert/strict'
import { adminRequest, adminSession, adminErrorKey } from './admin-api.js'

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

test('proxy failures during CSRF loading retain their status and prevent writes', async () => {
  const requests = []
  globalThis.fetch = async (url) => {
    requests.push(url)
    return new Response('', { status: 502 })
  }
  await assert.rejects(adminRequest('login', { method: 'POST' }), (error) => {
    assert.equal(error.status, 502)
    assert.equal(adminErrorKey(error), 'admin.unavailable')
    return true
  })
  assert.deepEqual(requests, ['/api/admin/csrf'])
})

test('HTML responses from an unavailable API do not get treated as JSON', async () => {
  globalThis.fetch = async () =>
    new Response('<html>Website</html>', {
      headers: { 'Content-Type': 'text/html' },
    })
  await assert.rejects(adminRequest('projects'), (error) => {
    assert.equal(adminErrorKey(error), 'admin.apiUnavailable')
    return true
  })
})

test('network failures display a connection message', async () => {
  globalThis.fetch = async () => {
    throw new TypeError('Failed to fetch')
  }
  await assert.rejects(adminRequest('projects'), (error) => {
    assert.equal(adminErrorKey(error), 'admin.unavailable')
    return true
  })
})

test('writes fetch a fresh CSRF token and use the supplied header name', async () => {
  let tokens = 0
  let writes = 0
  globalThis.fetch = async (url, options) => {
    if (url === '/api/admin/csrf') {
      tokens++
      return Response.json({ headerName: 'X-CSRF-TOKEN', token: `token-${tokens}` })
    }
    writes++
    assert.equal(options.headers.get('X-CSRF-TOKEN'), `token-${tokens}`)
    return new Response(null, { status: 204 })
  }
  await adminRequest('login', { method: 'POST' })
  await adminRequest('logout', { method: 'POST' })
  assert.equal(tokens, 2)
  assert.equal(writes, 2)
})

test('expired sessions are distinguished from connection failures', async () => {
  globalThis.fetch = async () => new Response('', { status: 401 })
  assert.equal(await adminSession(), null)
  assert.equal(adminErrorKey({ status: 401 }), 'admin.expired')
  assert.equal(adminErrorKey({ status: 403 }), 'admin.forbidden')
  assert.equal(adminErrorKey({ status: 404 }), 'admin.notFound')
})
