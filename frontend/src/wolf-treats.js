// Bones from the HUD bag for the wolf on the home page. The bag, the dragged bone
// and the wolf live in different components; this small shared state connects them.
import { reactive } from 'vue'
import { completeQuest } from './quests.js'

export const BONES_PER_VISIT = 3
const KEY = 'site-bones'

// A 9x5 pixel bone; X is a filled pixel (drawn with iconPath from reaction-icons.js).
export const BONE = ['XX.....XX', 'XXXXXXXXX', '.XXXXXXX.', 'XXXXXXXXX', 'XX.....XX']

// Bones left this visit (sessionStorage), so a new visit starts with a full bag.
export function readBones(storage = globalThis.sessionStorage) {
  try {
    const saved = Number.parseInt(storage?.getItem(KEY), 10)
    return Number.isInteger(saved) && saved >= 0 && saved <= BONES_PER_VISIT
      ? saved
      : BONES_PER_VISIT
  } catch {
    return BONES_PER_VISIT
  }
}

// Is the pointer inside the element's box?
export function hits(point, box) {
  return (
    Boolean(point && box) &&
    point.x >= box.left &&
    point.x <= box.right &&
    point.y >= box.top &&
    point.y <= box.bottom
  )
}

export const treats = reactive({
  bones: readBones(),
  // Pointer position while a bone is being dragged, otherwise null.
  drag: null,
  // The wolf's element while the wolf is on the page.
  wolf: null,
  // Counts bones given this page view; the wolf answers each one with hearts.
  fed: 0,
})

export function registerWolf(element) {
  treats.wolf = element
}
export function unregisterWolf(element) {
  if (treats.wolf === element) treats.wolf = null
}

export function giveBone() {
  if (!treats.bones || !treats.wolf) return false
  treats.bones -= 1
  try {
    sessionStorage.setItem(KEY, String(treats.bones))
  } catch {
    // Without storage the bag simply refills on reload.
  }
  treats.fed += 1
  completeQuest('friend')
  return true
}
