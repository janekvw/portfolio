<script setup>
import { onMounted, onUnmounted, ref } from 'vue'

defineOptions({ name: 'SiteStarfield' })

const PIXEL = 3

const canvas = ref(null)
let cleanup

onMounted(() => {
  const element = canvas.value
  const context = element.getContext('2d')
  if (!context) return

  const motion = window.matchMedia('(prefers-reduced-motion: reduce)')
  let width = 0
  let height = 0
  let stars = []
  let frame = 0
  let lastTime = 0
  let elapsed = 0
  let visible = false
  let meteor = null
  let nextMeteor = 5
  const homepage = element.closest('.home-page')
  const hero = homepage.querySelector('.home-hero')
  const pointer = { x: 0, y: 0, id: null, strength: 0, hovering: false }
  const birdFormation = [
    [0, 0],
    [-25, -14],
    [-25, 14],
    [-50, -28],
    [-50, 28],
  ]
  const fogLayer = document.createElement('canvas')
  const fogContext = fogLayer.getContext('2d')
  // A continuous, softly varying density field creates mist rather than dots.
  // Generate it once; animation only moves the cached texture.
  const dustImage = document.createElement('canvas')
  dustImage.width = 640
  dustImage.height = 240
  const dustContext = dustImage.getContext('2d')
  const noiseGrid = Array.from({ length: 33 * 17 }, () => Math.random())
  function noise(x, y) {
    const ix = Math.floor(x)
    const iy = Math.floor(y)
    const fx = x - ix
    const fy = y - iy
    const sx = fx * fx * (3 - 2 * fx)
    const sy = fy * fy * (3 - 2 * fy)
    const at = (dx, dy) => noiseGrid[((iy + dy) % 17) * 33 + ((ix + dx) % 33)]
    const top = at(0, 0) * (1 - sx) + at(1, 0) * sx
    const bottom = at(0, 1) * (1 - sx) + at(1, 1) * sx
    return top * (1 - sy) + bottom * sy
  }
  const mist = dustContext.createImageData(640, 240)
  for (let y = 0; y < 240; y++) {
    for (let x = 0; x < 640; x++) {
      const density =
        noise(x / 100, y / 80) * 0.65 + noise(x / 42, y / 34) * 0.25 + noise(x / 21, y / 17) * 0.1
      const center = 120 + Math.sin(x / 130) * 22
      const envelope = Math.sin((x / 640) * Math.PI) ** 1.2 * Math.exp(-(((y - center) / 76) ** 4))
      const index = (y * 640 + x) * 4
      mist.data[index] = 234 + density * 20
      mist.data[index + 1] = 243 + density * 10
      mist.data[index + 2] = 250
      mist.data[index + 3] = Math.min(1, 0.25 + density * 2.4) * envelope * 255
    }
  }
  dustContext.putImageData(mist, 0, 0)
  // Pick positions once per visit, keeping the starting banks toward the left.
  // They can drift across the sun naturally as time passes.
  const dustVeils = Array.from({ length: 3 }, (_, index) => ({
    start: 0.15 + Math.random() * 0.4,
    y: 0.02 + index * 0.23 + Math.random() * 0.12,
    scale: 0.85 + Math.random() * 0.25,
    speed: 9 + Math.random() * 7,
    opacity: 0.95 + Math.random() * 0.05,
  }))

  function drawDaylight() {
    fogContext.clearRect(0, 0, width, height)
    const sunX = width * 0.94
    const sunY = height * 0.08
    const radius = Math.min(230, Math.max(130, width * 0.16))
    const sunlight = context.createRadialGradient(sunX, sunY, 0, sunX, sunY, radius * 2)
    sunlight.addColorStop(0, 'rgba(255,253,236,0.9)')
    sunlight.addColorStop(0.42, 'rgba(255,246,215,0.75)')
    sunlight.addColorStop(0.5, 'rgba(249,232,192,0.28)')
    sunlight.addColorStop(1, 'rgba(249,232,192,0)')
    context.fillStyle = sunlight
    context.fillRect(0, 0, width, height)
    // Birds sit between the distant sun and foreground mist.
    drawPlane()
    drawBirds()
    for (const veil of dustVeils) {
      const veilWidth = Math.min(1000, Math.max(450, width * 0.65)) * veil.scale
      const veilHeight = (veilWidth * 300) / 640
      const x =
        ((veil.start * (width + veilWidth) + elapsed * veil.speed) % (width + veilWidth)) -
        veilWidth
      const y = height * veil.y - veilHeight * 0.35
      const proximity = Math.max(
        0,
        1 - Math.hypot(pointer.x - (x + veilWidth / 2), pointer.y - (y + veilHeight / 2)) / 500,
      )
      const breeze = proximity * pointer.strength * 140
      fogContext.globalAlpha = veil.opacity
      fogContext.drawImage(dustImage, x + breeze, y - breeze * 0.3, veilWidth, veilHeight)
    }
    fogContext.globalAlpha = 1
    if (pointer.strength > 0.01) {
      const radius = 160 + pointer.strength * 200
      const clearing = fogContext.createRadialGradient(
        pointer.x,
        pointer.y,
        0,
        pointer.x,
        pointer.y,
        radius,
      )
      clearing.addColorStop(0, `rgba(0,0,0,${Math.min(1, pointer.strength * 1.8)})`)
      clearing.addColorStop(0.55, `rgba(0,0,0,${Math.min(1, pointer.strength * 1.5)})`)
      clearing.addColorStop(1, 'rgba(0,0,0,0)')
      fogContext.globalCompositeOperation = 'destination-out'
      fogContext.fillStyle = clearing
      fogContext.fillRect(pointer.x - radius, pointer.y - radius, radius * 2, radius * 2)
      fogContext.globalCompositeOperation = 'source-over'
    }
    context.drawImage(fogLayer, 0, 0, width, height)
  }

  function drawPlane() {
    if (motion.matches) return
    // A rare crossing, with a trail that remains briefly after the plane leaves.
    const time = (elapsed % 85) - 10
    const duration = Math.max(18, width / 65)
    if (time < 0 || time > duration + 7) return
    const skyTop = hero.getBoundingClientRect().top - element.getBoundingClientRect().top
    const speed = (width + 100) / duration
    // Alternate a playful flight and a straight crossing. The same path drives the trail.
    const loops = Math.floor(elapsed / 85) % 2 === 0
    const loopStart = duration * 0.42
    const loopDuration = 4
    const radius = Math.min(32, width * 0.06)
    const straight = (t) => ({
      x: -50 + t * speed,
      y: skyTop + 90 + Math.min(100, height * 0.1) - t * speed * 0.07,
      angle: -0.07,
    })
    const position = (t) => {
      if (!loops || t <= loopStart) return straight(t)
      const entry = straight(loopStart)
      if (t >= loopStart + loopDuration) {
        // Catch up smoothly after the loop so the crossing still finishes on time.
        const remaining = duration - loopStart - loopDuration
        return straight(
          loopStart + ((t - loopStart - loopDuration) * (duration - loopStart)) / remaining,
        )
      }
      const turn = ((t - loopStart) / loopDuration) * Math.PI * 2
      const localX = radius * Math.sin(turn)
      const localY = radius * (Math.cos(turn) - 1)
      return {
        x: entry.x + localX * Math.cos(-0.07) - localY * Math.sin(-0.07),
        y: entry.y + localX * Math.sin(-0.07) + localY * Math.cos(-0.07),
        angle: -0.07 - turn,
      }
    }
    context.save()
    context.lineCap = 'round'
    // One continuous curve avoids seams between separately stroked trail segments.
    const trailStart = Math.max(0, time - 5)
    const trailEnd = Math.min(duration, time - 0.12)
    if (trailEnd > trailStart) {
      const oldest = position(trailStart)
      const newest = position(trailEnd)
      const fade = Math.max(0, 1 - Math.max(0, time - duration) / 5)
      const trail = context.createLinearGradient(oldest.x, oldest.y, newest.x, newest.y)
      trail.addColorStop(0, 'rgba(255,255,255,0)')
      trail.addColorStop(0.5, `rgba(255,255,255,${0.18 * fade})`)
      trail.addColorStop(1, `rgba(255,255,255,${0.42 * fade})`)
      context.beginPath()
      context.moveTo(oldest.x, oldest.y)
      const steps = Math.ceil((trailEnd - trailStart) / 0.035)
      for (let step = 1; step <= steps; step++) {
        const point = position(trailStart + ((trailEnd - trailStart) * step) / steps)
        context.lineTo(point.x, point.y)
      }
      context.strokeStyle = trail
      context.lineJoin = 'round'
      context.lineWidth = 3
      context.filter = 'blur(1.5px)'
      context.stroke()
      context.lineWidth = 0.8
      context.filter = 'blur(0.5px)'
      context.stroke()
      context.filter = 'none'
    }
    if (time <= duration) {
      const plane = position(time)
      context.translate(plane.x, plane.y)
      context.rotate(plane.angle)
      context.scale(0.65, 0.65)
      context.fillStyle = 'rgba(58,80,96,0.7)'
      context.beginPath()
      context.moveTo(11, 0)
      context.lineTo(3, -2)
      context.lineTo(-3, -10)
      context.lineTo(-6, -10)
      context.lineTo(-3, -2)
      context.lineTo(-9, -1)
      context.lineTo(-12, -5)
      context.lineTo(-14, -5)
      context.lineTo(-12, 0)
      context.lineTo(-14, 5)
      context.lineTo(-12, 5)
      context.lineTo(-9, 1)
      context.lineTo(-3, 2)
      context.lineTo(-6, 10)
      context.lineTo(-3, 10)
      context.lineTo(3, 2)
      context.closePath()
      context.fill()
    }
    context.restore()
  }

  function drawBirds() {
    if (motion.matches) return
    const skyTop = hero.getBoundingClientRect().top - element.getBoundingClientRect().top
    const skyHeight = Math.min(320, hero.offsetHeight * 0.4)
    context.save()
    context.strokeStyle = 'rgba(48,76,94,0.65)'
    context.lineWidth = 1.5
    context.lineCap = 'round'

    function bird(x, y, phase, scale = 1, angle = 0) {
      const flap = Math.sin(elapsed * 5.5 + phase) * 4
      context.save()
      context.translate(x, y)
      context.rotate(angle)
      context.scale(scale, scale)
      context.beginPath()
      context.moveTo(-6, -flap)
      context.quadraticCurveTo(-3, -2, 0, 1)
      context.quadraticCurveTo(3, -2, 6, -flap)
      context.stroke()
      context.restore()
    }

    const cycle = elapsed % 38
    const flightDuration = Math.max(14, width / 75)
    if (cycle <= flightDuration) {
      const leadX = -30 + ((width + 130) * cycle) / flightDuration
      const leadY = skyTop + Math.min(160, hero.offsetHeight * 0.18) + Math.sin(cycle * 0.35) * 9
      birdFormation.forEach(([x, y], index) => bird(leadX + x, leadY + y, -index * 0.7))
    }

    // Two independent, staggered flights keep the sky lively without crowding it.
    const soloFlights = [
      { period: 29, offset: 8, duration: 15, reverse: true, startY: 0.7, endY: 0.22 },
      { period: 41, offset: 19, duration: 18, reverse: false, startY: 0.2, endY: 0.78 },
    ]
    soloFlights.forEach((flight, index) => {
      const time = (elapsed + flight.offset) % flight.period
      if (time > flight.duration) return
      const progress = time / flight.duration
      const x = -25 + (width + 50) * (flight.reverse ? 1 - progress : progress)
      const y =
        skyTop +
        30 +
        skyHeight * (flight.startY + (flight.endY - flight.startY) * progress) +
        Math.sin(time * 0.6 + index) * 12
      bird(x, y, index * 2, 0.75, flight.reverse ? -0.18 : 0.15)
    })
    context.restore()
  }

  function movePointer(event) {
    if (event.pointerType !== 'mouse' || motion.matches) return
    if (!(event.buttons & 1)) releasePointer()
    const bounds = element.getBoundingClientRect()
    pointer.x = event.clientX - bounds.left
    pointer.y = event.clientY - bounds.top
    const heroBounds = hero.getBoundingClientRect()
    pointer.hovering =
      pointer.x >= 0 &&
      pointer.x <= width &&
      event.clientY >= Math.max(0, heroBounds.top) &&
      event.clientY <= heroBounds.bottom
    if (!pointer.hovering && document.documentElement.dataset.theme === 'light') releasePointer()
    if (pointer.x < 0 || pointer.x > width || pointer.y < 0 || pointer.y > height) releasePointer()
  }

  function pressPointer(event) {
    if (motion.matches || event.pointerType !== 'mouse' || event.button !== 0) return
    // Keep controls and text selection independent of the decorative effect.
    if (
      event.target.closest('a, button, input, textarea, select, p, h1, h2, h3, [contenteditable]')
    )
      return
    pointer.id = event.pointerId
    movePointer(event)
    event.preventDefault()
  }

  function releasePointer() {
    pointer.id = null
  }
  function leavePointer() {
    releasePointer()
    pointer.hovering = false
  }
  function handleScroll() {
    leavePointer()
    if (motion.matches) draw(0)
  }

  function resize() {
    const bounds = element.getBoundingClientRect()
    if (width === bounds.width && height === bounds.height) return
    width = bounds.width
    height = bounds.height
    // Low-resolution buffer, scaled up without smoothing: every drawn shape
    // becomes chunky pixels (3 CSS pixels each) to match the retro theme.
    const ratio = 1 / PIXEL
    element.width = Math.round(width * ratio)
    element.height = Math.round(height * ratio)
    fogLayer.width = Math.round(width)
    fogLayer.height = Math.round(height)
    context.setTransform(ratio, 0, 0, ratio, 0, 0)
    stars = Array.from({ length: Math.min(100, Math.round((width * height) / 6500)) }, () => ({
      x: Math.random() * width,
      y: Math.random() * height,
      radius: 0.6 + Math.random() * 1.1,
      speed: 2 + Math.random() * 5,
      phase: Math.random() * Math.PI * 2,
      vx: 0,
      vy: 0,
    }))
    draw(0)
  }

  function draw(delta) {
    context.clearRect(0, 0, width, height)
    const light = document.documentElement.dataset.theme === 'light'
    const color = light ? '100,139,166' : '190,221,240'
    const targetStrength = pointer.id !== null ? 1 : light && pointer.hovering ? 0.8 : 0
    pointer.strength += (targetStrength - pointer.strength) * (1 - Math.exp(-delta * 7))
    if (light) drawDaylight()
    if (pointer.strength > 0.01) {
      const glowRadius = light ? 260 : 190
      const glow = context.createRadialGradient(
        pointer.x,
        pointer.y,
        0,
        pointer.x,
        pointer.y,
        glowRadius,
      )
      const glowColor = light ? '91,168,223' : color
      glow.addColorStop(0, `rgba(${glowColor},${pointer.strength * (light ? 0.48 : 0.12)})`)
      glow.addColorStop(1, `rgba(${glowColor},0)`)
      context.fillStyle = glow
      context.fillRect(
        pointer.x - glowRadius,
        pointer.y - glowRadius,
        glowRadius * 2,
        glowRadius * 2,
      )
    }
    for (const star of light ? [] : stars) {
      const dx = pointer.x - star.x
      const dy = pointer.y - star.y
      const distance = Math.hypot(dx, dy)
      const force = Math.max(0, 1 - distance / 260) * pointer.strength * 190
      const divisor = Math.max(distance, 24)
      star.vx += ((light ? -dx : dx * 0.65 - dy) / divisor) * force * delta
      star.vy += ((light ? -dy : dy * 0.65 + dx) / divisor) * force * delta
      star.vx *= Math.exp(-delta * 2)
      star.vy *= Math.exp(-delta * 2)
      star.x = (star.x + delta * (star.speed + star.vx) + width) % width
      star.y = (star.y + delta * (-star.speed * 0.3 + star.vy) + height) % height
      const shimmer = 0.55 + Math.sin(elapsed * 0.7 + star.phase) * 0.2
      context.fillStyle = `rgba(${color},${shimmer * (light ? 0.65 : 1)})`
      // Stars are square pixels, one or two wide, snapped to the pixel grid.
      const size = star.radius > 1.2 ? PIXEL * 2 : PIXEL
      context.fillRect(
        Math.round(star.x / PIXEL) * PIXEL,
        Math.round(star.y / PIXEL) * PIXEL,
        size,
        size,
      )
    }

    if (light) meteor = null
    if (!light && !motion.matches && elapsed >= nextMeteor && !meteor) {
      meteor = { x: width * (0.45 + Math.random() * 0.35), y: height * 0.08, age: 0 }
      nextMeteor = elapsed + 12 + Math.random() * 8
    }
    if (meteor) {
      meteor.age += delta
      const x = meteor.x - meteor.age * 190
      const y = meteor.y + meteor.age * 95
      const opacity = Math.sin(Math.min(meteor.age / 1.5, 1) * Math.PI) * 0.75
      const trail = context.createLinearGradient(x, y, x + 85, y - 42)
      trail.addColorStop(0, `rgba(${color},${opacity})`)
      trail.addColorStop(1, `rgba(${color},0)`)
      context.strokeStyle = trail
      context.lineWidth = 1.4
      context.beginPath()
      context.moveTo(x, y)
      context.lineTo(x + 85, y - 42)
      context.stroke()
      if (meteor.age >= 1.5) meteor = null
    }
    if (light) {
      // Fade the entire sky layer away before the reading sections begin.
      const canvasTop = element.getBoundingClientRect().top
      const heroBounds = hero.getBoundingClientRect()
      const fadeStart = heroBounds.top + heroBounds.height * 0.3 - canvasTop
      const fadeEnd = heroBounds.bottom - canvasTop
      if (fadeEnd <= 0) {
        context.clearRect(0, 0, width, height)
      } else {
        const fade = context.createLinearGradient(0, fadeStart, 0, fadeEnd)
        fade.addColorStop(0, 'rgba(0,0,0,1)')
        fade.addColorStop(0.65, 'rgba(0,0,0,0.15)')
        fade.addColorStop(1, 'rgba(0,0,0,0)')
        context.globalCompositeOperation = 'destination-in'
        context.fillStyle = fade
        context.fillRect(0, 0, width, height)
        context.globalCompositeOperation = 'source-over'
      }
    }
  }

  function animate(time) {
    if (motion.matches || document.hidden || !visible) {
      lastTime = 0
      return
    }
    const delta = lastTime ? Math.min((time - lastTime) / 1000, 0.05) : 0
    lastTime = time
    elapsed += delta
    draw(delta)
    frame = requestAnimationFrame(animate)
  }

  function updatePlayback() {
    cancelAnimationFrame(frame)
    lastTime = 0
    if (motion.matches || document.hidden || !visible) {
      leavePointer()
      pointer.strength = 0
    }
    if (motion.matches) meteor = null
    draw(0)
    if (visible && !document.hidden && !motion.matches) frame = requestAnimationFrame(animate)
  }

  const resizeObserver = new ResizeObserver(resize)
  const heroObserver = new ResizeObserver(() => {
    homepage.style.setProperty('--home-hero-height', `${hero.offsetHeight}px`)
    draw(0)
  })
  const visibilityObserver = new IntersectionObserver(([entry]) => {
    visible = entry.isIntersecting
    updatePlayback()
  })
  const themeObserver = new MutationObserver(() => draw(0))
  resizeObserver.observe(element)
  heroObserver.observe(hero)
  visibilityObserver.observe(element)
  themeObserver.observe(document.documentElement, {
    attributes: true,
    attributeFilter: ['data-theme'],
  })
  motion.addEventListener('change', updatePlayback)
  document.addEventListener('visibilitychange', updatePlayback)
  homepage.addEventListener('pointerdown', pressPointer)
  window.addEventListener('pointermove', movePointer)
  window.addEventListener('pointerup', releasePointer)
  window.addEventListener('pointercancel', releasePointer)
  window.addEventListener('blur', leavePointer)
  document.documentElement.addEventListener('pointerleave', leavePointer)
  window.addEventListener('scroll', handleScroll, { passive: true })

  cleanup = () => {
    cancelAnimationFrame(frame)
    resizeObserver.disconnect()
    heroObserver.disconnect()
    homepage.style.removeProperty('--home-hero-height')
    visibilityObserver.disconnect()
    themeObserver.disconnect()
    motion.removeEventListener('change', updatePlayback)
    document.removeEventListener('visibilitychange', updatePlayback)
    homepage.removeEventListener('pointerdown', pressPointer)
    window.removeEventListener('pointermove', movePointer)
    window.removeEventListener('pointerup', releasePointer)
    window.removeEventListener('pointercancel', releasePointer)
    window.removeEventListener('blur', leavePointer)
    document.documentElement.removeEventListener('pointerleave', leavePointer)
    window.removeEventListener('scroll', handleScroll)
  }
})

onUnmounted(() => cleanup?.())
</script>

<template>
  <div class="starfield-layer" aria-hidden="true">
    <canvas ref="canvas" class="starfield"></canvas>
  </div>
</template>

<style scoped>
/* The layer spans the page; the drawing buffer stays only one viewport tall. */
.starfield-layer {
  position: absolute;
  inset: 0;
  pointer-events: none;
}
.starfield {
  position: sticky;
  top: 0;
  display: block;
  width: 100%;
  height: 100vh;
  image-rendering: pixelated;
}
</style>
