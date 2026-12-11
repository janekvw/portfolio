import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createQuestLog } from './quests.js'

function memory() {
  const values = new Map()
  return { getItem: (key) => values.get(key) ?? null, setItem: (k, v) => values.set(k, v) }
}

test('a quest completes once and is announced once', () => {
  const announced = []
  const log = createQuestLog(memory(), (id) => announced.push(id))
  assert.equal(log.complete('seeker'), true)
  assert.equal(log.complete('seeker'), false)
  assert.equal(log.complete('not-a-quest'), false)
  assert.deepEqual(announced, ['seeker'])
  assert.deepEqual(log.read().done, ['seeker'])
})

test('the explorer quest needs about, work and the journal', () => {
  const announced = []
  const log = createQuestLog(memory(), (id) => announced.push(id))
  log.visit('about')
  log.visit('projects')
  log.visit('about')
  assert.deepEqual(announced, [])
  log.visit('journal')
  assert.deepEqual(announced, ['explorer'])
})

test('opening a post, a project or a missing page completes its quest', () => {
  const log = createQuestLog(memory())
  for (const name of ['journal-entry', 'project', 'not-found', 'home']) log.visit(name)
  assert.deepEqual(log.read().done, ['reader', 'inspector', 'lost'])
})

test('broken or foreign saved data starts over instead of failing', () => {
  const storage = memory()
  storage.setItem('site-quests', '{not json')
  assert.deepEqual(createQuestLog(storage).read(), { done: [], pages: [] })
  storage.setItem('site-quests', JSON.stringify({ done: ['explorer', 'hacked'], pages: [] }))
  assert.deepEqual(createQuestLog(storage).read().done, ['explorer'])
})
