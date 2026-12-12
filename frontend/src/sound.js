// Optional 8-bit sound effects, made with the Web Audio API (no audio files).
// On by default (only ever after a click); the HUD switch stores an "off" in this browser.
const KEY = 'site-sound'

// Each tune is a list of [frequency in Hz, length in seconds], played as square waves.
export const tunes = {
  select: [[660, 0.045]],
  confirm: [
    [523, 0.06],
    [784, 0.09],
  ],
  jump: [
    [392, 0.035],
    [587, 0.05],
  ],
  bone: [
    [880, 0.04],
    [1175, 0.07],
  ],
  crash: [
    [196, 0.06],
    [131, 0.09],
  ],
  cancel: [
    [392, 0.06],
    [262, 0.09],
  ],
}

let context

export function soundEnabled(storage = globalThis.localStorage) {
  try {
    return storage?.getItem(KEY) !== 'off'
  } catch {
    return true
  }
}

export function setSoundEnabled(on, storage = globalThis.localStorage) {
  try {
    storage.setItem(KEY, on ? 'on' : 'off')
  } catch {
    // Storage may be blocked; the choice then lasts for this page view.
  }
}

// Browsers only allow audio once the visitor has clicked or typed. A finished quest can
// come earlier (opening a page directly), and then stays silent.
function startAudio() {
  if (globalThis.navigator?.userActivation?.hasBeenActive === false) return false
  context ??= new AudioContext()
  if (context.state === 'suspended') context.resume()
  return true
}

// The shared audio context, started by the visitor's own click, or null without audio.
export function audioContext() {
  if (typeof AudioContext === 'undefined' || !startAudio()) return null
  return context
}

export function playSound(name) {
  const notes = tunes[name]
  if (!notes || !soundEnabled() || typeof AudioContext === 'undefined') return
  if (!startAudio()) return
  let start = context.currentTime
  for (const [frequency, length] of notes) {
    const oscillator = context.createOscillator()
    const volume = context.createGain()
    oscillator.type = 'square'
    oscillator.frequency.value = frequency
    volume.gain.setValueAtTime(0.04, start)
    volume.gain.exponentialRampToValueAtTime(0.0001, start + length)
    oscillator.connect(volume).connect(context.destination)
    oscillator.start(start)
    oscillator.stop(start + length)
    start += length
  }
}

// The wolf's howl: an 8-bit cover of a real gray wolf (Denali National Park, NPS,
// public domain). scripts/wolf-howl.py follows the recording's pitch and loudness
// 60 times a second and replays them lower, on a square-wave voice that turns from a
// bright "a" into a round "oooo". No recording noise remains. Loaded on the first howl.
const HOWL_URL = `${import.meta.env?.BASE_URL ?? '/'}sounds/wolf-howl.wav`
export const HOWL_SECONDS = 2.7
let howl

// distant: another visitor's wolf, quieter and in its own voice. It never starts audio by
// itself: only once this visitor's own click has started it.
export function playHowl({ distant = false } = {}) {
  if (!soundEnabled() || typeof AudioContext === 'undefined') return
  if (distant && context?.state !== 'running') return
  if (!startAudio()) return
  howl ??= fetch(HOWL_URL)
    .then((response) => {
      if (!response.ok) throw new Error(`Howl not loaded: ${response.status}`)
      return response.arrayBuffer()
    })
    .then((data) => context.decodeAudioData(data))
  howl
    .then((buffer) => {
      const source = context.createBufferSource()
      const volume = context.createGain()
      source.buffer = buffer
      volume.gain.value = distant ? 0.025 : 0.06
      if (distant) source.playbackRate.value = 0.85 + Math.random() * 0.25
      source.connect(volume).connect(context.destination)
      source.start()
    })
    .catch(() => {
      // A missing file or blocked audio only costs the sound; try again next time.
      howl = undefined
    })
}

// Links and buttons say "select"; an element can name another tune with
// data-sound, or opt out with data-sound="none".
export function soundForClick(target) {
  const element = target?.closest?.('[data-sound], a, button')
  if (!element) return null
  const named = element.dataset?.sound
  if (named) return named === 'none' ? null : named
  return 'select'
}

export function installClickSounds(root = document) {
  root.addEventListener('click', (event) => {
    // The CMS keeps quiet; only the retro public site plays sounds.
    if (!document.documentElement.classList.contains('is-retro')) return
    const name = soundForClick(event.target)
    if (name) playSound(name)
  })
}
