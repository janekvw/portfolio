import { test } from 'node:test'
import assert from 'node:assert/strict'
import { isTypingTarget, latestRequest, resultCount } from './site-search.js'

function deferred() {
  let resolve
  const promise = new Promise((done) => {
    resolve = done
  })
  return { promise, resolve }
}

test('a slower earlier answer cannot replace the latest one', async () => {
  const run = latestRequest()
  const slow = deferred()
  const fast = deferred()
  const signals = []
  const first = run((signal) => {
    signals.push(signal)
    return slow.promise
  })
  const second = run(() => fast.promise)
  fast.resolve('java')
  slow.resolve('jav')
  assert.deepEqual(await second, { value: 'java' })
  assert.equal(await first, null)
  assert.equal(signals[0].aborted, true)
})

test('an aborted request resolves to null, other failures still reach the caller', async () => {
  const run = latestRequest()
  const aborted = run(
    (signal) =>
      new Promise((resolve, reject) =>
        signal.addEventListener('abort', () => reject(new Error('aborted'))),
      ),
  )
  const failed = run(async () => {
    throw new Error('server down')
  })
  assert.equal(await aborted, null)
  await assert.rejects(failed, /server down/)
})

test('the shortcut ignores fields and counts results across groups', () => {
  assert.equal(isTypingTarget({ tagName: 'INPUT' }), true)
  assert.equal(isTypingTarget({ tagName: 'DIV', isContentEditable: true }), true)
  assert.equal(isTypingTarget({ tagName: 'BUTTON' }), false)
  assert.equal(isTypingTarget(null), false)
  assert.equal(resultCount({ pages: [1], projects: [], journal: [1, 2] }), 3)
  assert.equal(resultCount(null), 0)
})
