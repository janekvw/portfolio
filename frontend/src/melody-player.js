import { DRUMS, NOTES, STEPS } from './melody.js'
import { audioContext, soundEnabled } from './sound.js'

// A JavaScript timer is late by a varying number of milliseconds, which is audible in
// music. The audio clock is exact, so this looks a little ahead and plans every sound on
// that clock; a late timer then does not matter as long as it stays within AHEAD.
const EVERY = 25
const AHEAD = 0.12

// Two steps to a beat.
export const stepSeconds = (tempo) => 30 / tempo

// Which steps start before `until`, and where the next one is. `from` is { step, time }.
export function planSteps(from, until, seconds) {
  const planned = []
  let { step, time } = from
  while (time < until) {
    planned.push({ step, time })
    step = (step + 1) % STEPS
    time += seconds
  }
  return { planned, next: { step, time } }
}

let noise
function noiseBuffer(context) {
  if (!noise) {
    noise = context.createBuffer(1, context.sampleRate * 0.2, context.sampleRate)
    const data = noise.getChannelData(0)
    for (let i = 0; i < data.length; i++) data[i] = Math.random() * 2 - 1
  }
  return noise
}

// Starts a source with a volume that fades to silence.
function ring(context, output, source, { time, length, volume }) {
  const gain = context.createGain()
  gain.gain.setValueAtTime(volume, time)
  gain.gain.exponentialRampToValueAtTime(0.0001, time + length)
  source.connect(gain).connect(output)
  source.start(time)
  source.stop(time + length)
}

function playRow(context, output, row, wave, time, length) {
  if (row < NOTES.length) {
    const tone = context.createOscillator()
    tone.type = wave
    tone.frequency.value = NOTES[row].frequency
    // A triangle is a much softer sound at the same volume.
    const volume = wave === 'triangle' ? 0.12 : 0.04
    return ring(context, output, tone, { time, length, volume })
  }
  const drum = DRUMS[row - NOTES.length]
  if (drum === 'kick') {
    const tone = context.createOscillator()
    tone.type = 'triangle'
    tone.frequency.setValueAtTime(160, time)
    tone.frequency.exponentialRampToValueAtTime(45, time + 0.12)
    return ring(context, output, tone, { time, length: 0.16, volume: 0.22 })
  }
  const source = context.createBufferSource()
  source.buffer = noiseBuffer(context)
  const filter = context.createBiquadFilter()
  filter.type = 'highpass'
  filter.frequency.value = drum === 'hat' ? 7000 : 1500
  filter.connect(output)
  return ring(context, filter, source, {
    time,
    length: drum === 'hat' ? 0.04 : 0.13,
    volume: drum === 'hat' ? 0.05 : 0.09,
  })
}

// One sound right away, to hear a note while drawing it.
export function previewRow(row, wave) {
  if (!soundEnabled()) return
  const context = audioContext()
  if (context) playRow(context, context.destination, row, wave, context.currentTime, 0.2)
}

function playBass(context, output, frequency, time, length) {
  const tone = context.createOscillator()
  tone.type = 'triangle'
  tone.frequency.value = frequency
  ring(context, output, tone, { time, length, volume: 0.16 })
}

// Plays until stopped. `melodyAt` gives the melody for each time around (0, 1, 2, ...) and
// is asked again at every step, so changes are heard at once. A melody may also have a
// `bass`: a frequency, or 0, for every step.
// `onStep` runs when a step is heard, not when it is planned.
export function createPlayer(melodyAt, { onStep = () => {}, volume = 0.45 } = {}) {
  let timer
  let frame
  let output
  let speaker
  let context
  let next
  let loop
  let waiting = []

  function plan() {
    const { planned, next: later } = planSteps(
      next,
      context.currentTime + AHEAD,
      stepSeconds(melodyAt(loop).tempo),
    )
    next = later
    for (const { step, time } of planned) {
      waiting.push({ step, time })
      const melody = melodyAt(loop)
      if (step === STEPS - 1) loop++
      if (!soundEnabled()) continue
      const length = stepSeconds(melody.tempo) * 1.1
      if (melody.bass?.[step]) playBass(context, output, melody.bass[step], time, length)
      melody.cells.forEach((row, index) => {
        if (row[step]) playRow(context, output, index, melody.wave, time, length)
      })
    }
  }
  function show() {
    let heard
    while (waiting.length && waiting[0].time <= context.currentTime) heard = waiting.shift()
    if (heard) onStep(heard.step)
    frame = requestAnimationFrame(show)
  }
  return {
    // False when this browser has no audio.
    start() {
      this.stop()
      context = audioContext()
      if (!context) return false
      // Holds back a full column of notes, which would otherwise be too loud and crackle.
      output = context.createDynamicsCompressor()
      // The compressor also makes everything louder; bring it back to the site's other sounds.
      speaker = context.createGain()
      speaker.gain.value = volume
      output.connect(speaker).connect(context.destination)
      loop = 0
      next = { step: 0, time: context.currentTime + 0.06 }
      plan()
      timer = setInterval(plan, EVERY)
      frame = requestAnimationFrame(show)
      return true
    },
    stop() {
      clearInterval(timer)
      cancelAnimationFrame(frame)
      waiting = []
      // Sounds that were planned already go quiet together.
      speaker?.disconnect()
      speaker = undefined
    },
  }
}
