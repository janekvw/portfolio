// Small discovery quests for visitors. Progress lives only in this browser's
// localStorage: nothing is sent to the server and nothing identifies a visitor.
export const QUEST_EVENT = 'quest:complete'
const KEY = 'site-quests'

export const quests = [
  'explorer',
  'reader',
  'inspector',
  'seeker',
  'signer',
  'fan',
  'tinkerer',
  'friend',
  'lost',
]
// "explorer" asks for these three pages; the others finish on one visit or action.
export const explorerPages = ['about', 'projects', 'journal']
const routeQuests = { 'journal-entry': 'reader', project: 'inspector', 'not-found': 'lost' }

export function createQuestLog(storage, announce = () => {}) {
  function read() {
    try {
      const saved = JSON.parse(storage.getItem(KEY))
      return {
        done: Array.isArray(saved?.done) ? saved.done.filter((id) => quests.includes(id)) : [],
        pages: Array.isArray(saved?.pages) ? saved.pages : [],
      }
    } catch {
      return { done: [], pages: [] }
    }
  }
  function save(state) {
    try {
      storage.setItem(KEY, JSON.stringify(state))
    } catch {
      // Without storage the quest still counts for this page view.
    }
  }
  function complete(id) {
    const state = read()
    if (!quests.includes(id) || state.done.includes(id)) return false
    state.done.push(id)
    save(state)
    announce(id)
    return true
  }
  function visit(routeName) {
    if (explorerPages.includes(routeName)) {
      const state = read()
      if (!state.pages.includes(routeName)) {
        state.pages.push(routeName)
        save(state)
      }
      if (explorerPages.every((page) => state.pages.includes(page))) complete('explorer')
    }
    if (routeQuests[routeName]) complete(routeQuests[routeName])
  }
  function reset() {
    save({ done: [], pages: [] })
  }
  return { read, complete, visit, reset }
}

const browserStorage = typeof localStorage === 'undefined' ? null : localStorage
export const questLog = createQuestLog(
  browserStorage ?? { getItem: () => null, setItem: () => {} },
  (id) => window.dispatchEvent(new CustomEvent(QUEST_EVENT, { detail: id })),
)

export function completeQuest(id) {
  questLog.complete(id)
}

export function trackQuests(router) {
  router.afterEach((to) => {
    if (!to.meta.admin) questLog.visit(to.name)
  })
}
