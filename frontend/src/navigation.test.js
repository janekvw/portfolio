import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createRouter, createMemoryHistory } from 'vue-router'
import { trackNavigation, navigateFromHeader } from './navigation.js'

function deferred() {
  let resolve, reject
  const promise = new Promise((yes, no) => {
    resolve = yes
    reject = no
  })
  return { promise, resolve, reject }
}
const page = { render: () => null }
async function fixture() {
  const entered = deferred()
  const chunk = deferred()
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: page },
      { path: '/other', component: page },
      {
        path: '/slow',
        component: () => {
          entered.resolve()
          return chunk.promise
        },
      },
    ],
  })
  const status = trackNavigation(router)
  await router.push('/')
  return { router, status, entered, chunk }
}

test('pending covers lazy page loading and clears after navigation succeeds', async () => {
  const { router, status, entered, chunk } = await fixture()
  const navigation = router.push('/slow')
  await entered.promise
  assert.equal(status.pending, true)
  assert.equal(router.currentRoute.value.path, '/')
  chunk.resolve(page)
  await navigation
  assert.equal(router.currentRoute.value.path, '/slow')
  assert.equal(status.pending, false)
  assert.equal(status.error, false)
})

test('a failed page import releases navigation controls and allows retry', async (context) => {
  context.mock.method(console, 'error', () => {})
  const { router, status, entered, chunk } = await fixture()
  const navigation = router.push('/slow')
  await entered.promise
  chunk.reject(new Error('Chunk unavailable'))
  await assert.rejects(navigation, /Chunk unavailable/)
  assert.equal(status.pending, false)
  assert.equal(status.error, true)
  assert.equal(router.currentRoute.value.path, '/')
  await router.push('/other')
  assert.equal(status.pending, false)
  assert.equal(status.error, false)
})

test('aborted guards do not leave controls disabled or display a loading error', async () => {
  const { router, status } = await fixture()
  router.beforeEach((to) => (to.path === '/other' ? false : undefined))
  await router.push('/other')
  assert.equal(status.pending, false)
  assert.equal(status.error, false)
  assert.equal(router.currentRoute.value.path, '/')
})

test('redirecting to the current page clears the pending state', async () => {
  const { router, status } = await fixture()
  router.beforeEach((to) => (to.path === '/other' ? '/' : undefined))
  await router.push('/other')
  assert.equal(status.pending, false)
  assert.equal(router.currentRoute.value.path, '/')
})

test('an older cancelled navigation cannot clear a newer pending page load', async () => {
  const { router, status, entered, chunk } = await fixture()
  const secondEntered = deferred()
  const secondChunk = deferred()
  router.addRoute({
    path: '/second',
    component: () => {
      secondEntered.resolve()
      return secondChunk.promise
    },
  })
  const first = router.push('/slow')
  await entered.promise
  const second = router.push('/second')
  await secondEntered.promise
  chunk.resolve(page)
  await first
  assert.equal(status.pending, true)
  secondChunk.resolve(page)
  await second
  assert.equal(router.currentRoute.value.path, '/second')
  assert.equal(status.pending, false)
})

function click(overrides = {}) {
  return {
    button: 0,
    defaultPrevented: false,
    preventDefault() {
      this.defaultPrevented = true
    },
    ...overrides,
  }
}

test('repeated header clicks are prevented while a page is loading', () => {
  const event = click()
  let calls = 0
  navigateFromHeader(
    event,
    () => calls++,
    () => calls++,
    { pending: true },
  )
  assert.equal(event.defaultPrevented, true)
  assert.equal(calls, 0)
})

test('normal navigation closes the menu before starting the route change', () => {
  const actions = []
  navigateFromHeader(
    click(),
    () => actions.push('navigate'),
    () => actions.push('close'),
    { pending: false },
  )
  assert.deepEqual(actions, ['close', 'navigate'])
})

test('modified and middle clicks retain native browser behavior even during loading', () => {
  for (const override of [
    { ctrlKey: true },
    { metaKey: true },
    { shiftKey: true },
    { altKey: true },
    { button: 1 },
  ]) {
    const event = click(override)
    let calls = 0
    navigateFromHeader(
      event,
      () => calls++,
      () => calls++,
      { pending: true },
    )
    assert.equal(event.defaultPrevented, false)
    assert.equal(calls, 0)
  }
})
