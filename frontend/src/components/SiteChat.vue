<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { IconArrowRight, IconMessageCircle, IconSend, IconX } from '../icons'
import WolfSprite from './WolfSprite.vue'

const { t, locale } = useI18n({ useScope: 'global' })
const router = useRouter()
// The chat starts closed so it never covers the page; it reopens only for visitors
// who left it open. The key keeps its old name, so earlier choices still apply.
const preferenceKey = 'site-chat-dismissed'
function leftOpen() {
  try {
    return localStorage.getItem(preferenceKey) === 'false'
  } catch {
    return false
  }
}
const open = ref(leftOpen())
const launcher = ref(null)
const input = ref(null)
const transcript = ref(null)
const draft = ref('')
const messages = ref([])
const pending = ref(false)
const error = ref('')
let controller
const allowedPaths = new Set([
  '/',
  '/about',
  '/projects',
  '/journal',
  '/contact',
  '/guestbook',
  '/canvas',
  '/arcade',
])

async function show() {
  open.value = true
  remember(false)
  await nextTick()
  input.value?.focus()
}
async function close() {
  open.value = false
  remember(true)
  await nextTick()
  launcher.value?.focus()
}
function remember(value) {
  try {
    localStorage.setItem(preferenceKey, String(value))
  } catch {
    /* Storage is optional. */
  }
}
function syncPreference(event) {
  if (event.key === preferenceKey) open.value = event.newValue === 'false'
}
onMounted(() => window.addEventListener('storage', syncPreference))
function reset() {
  controller?.abort()
  controller = null
  pending.value = false
  messages.value = []
  draft.value = ''
  error.value = ''
}
async function scrollToLatest() {
  await nextTick()
  if (transcript.value) transcript.value.scrollTop = transcript.value.scrollHeight
}
async function visit(path) {
  if (!allowedPaths.has(path)) return
  await router.push(path)
  close()
}
async function send(text = draft.value) {
  const message = text.trim()
  if (!message || message.length > 600 || pending.value) return
  error.value = ''
  const history = messages.value.slice(-4).map(({ role, content }) => ({
    role,
    content: content.slice(0, 400),
  }))
  messages.value.push({ role: 'user', content: message })
  draft.value = ''
  pending.value = true
  const request = new AbortController()
  controller = request
  const timeout = setTimeout(() => request.abort(), 15000)
  await scrollToLatest()
  try {
    const response = await fetch('/api/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Accept-Language': locale.value },
      body: JSON.stringify({ message, history }),
      signal: request.signal,
    })
    if (!response.ok) throw new Error(response.status === 429 ? 'rateLimit' : 'error')
    const reply = await response.json()
    if (controller !== request) return
    if (typeof reply.answer !== 'string' || !reply.answer.trim()) throw new Error('error')
    const destination = allowedPaths.has(reply.destination?.path) ? reply.destination : null
    messages.value.push({ role: 'assistant', content: reply.answer, destination })
    if (reply.navigate === true && destination && open.value) await visit(destination.path)
  } catch (failure) {
    if (controller !== request) return
    error.value = failure.message === 'rateLimit' ? 'rateLimit' : 'error'
    draft.value = message
    messages.value.pop()
  } finally {
    clearTimeout(timeout)
    if (controller === request) {
      pending.value = false
      controller = null
      await scrollToLatest()
      if (open.value) input.value?.focus({ preventScroll: true })
    }
  }
}
watch(locale, reset)
onBeforeUnmount(() => {
  window.removeEventListener('storage', syncPreference)
  reset()
})
</script>

<template>
  <div class="site-chat">
    <Transition name="chat-panel">
      <section
        v-if="open"
        id="site-chat-panel"
        class="chat-panel"
        role="dialog"
        :aria-label="t('chat.title')"
        aria-describedby="chat-description"
        @keydown.esc.stop="close"
      >
        <header class="chat-header">
          <span class="chat-avatar" aria-hidden="true"><WolfSprite crop="4 -1 20 20" /></span>
          <div class="is-flex-grow-1">
            <h2 class="has-text-weight-semibold">{{ t('chat.title') }}</h2>
            <p id="chat-description" class="is-size-7">{{ t('chat.subtitle') }}</p>
          </div>
          <button
            type="button"
            class="button is-small is-ghost"
            :aria-label="t('chat.close')"
            @click="close"
          >
            <IconX :size="20" aria-hidden="true" />
          </button>
        </header>
        <div
          ref="transcript"
          class="chat-transcript"
          role="log"
          :aria-label="t('chat.conversation')"
          aria-live="polite"
          aria-relevant="additions"
        >
          <div class="chat-bubble chat-assistant">
            <p>{{ t('chat.welcome') }}</p>
          </div>
          <div v-if="!messages.length" class="chat-suggestions">
            <button
              v-for="suggestion in ['fact', 'work', 'contact']"
              :key="suggestion"
              type="button"
              class="button is-small px-cursor"
              :disabled="pending"
              @click="send(t(`chat.prompts.${suggestion}`))"
            >
              {{ t(`chat.suggestions.${suggestion}`) }}
            </button>
          </div>
          <div
            v-for="(message, index) in messages"
            :key="index"
            class="chat-bubble"
            :class="message.role === 'user' ? 'chat-visitor' : 'chat-assistant'"
          >
            <span class="is-sr-only"
              >{{ message.role === 'user' ? t('chat.you') : t('chat.title') }}:
            </span>
            <p>{{ message.content }}</p>
            <RouterLink
              v-if="message.destination"
              :to="message.destination.path"
              class="chat-destination mt-2"
              @click="close"
            >
              <span
                ><small>{{ t('chat.explore') }}</small
                ><strong>{{ message.destination.label }}</strong></span
              >
              <IconArrowRight :size="22" aria-hidden="true" />
            </RouterLink>
          </div>
          <p v-if="pending" class="chat-note" role="status">{{ t('chat.thinking') }}</p>
        </div>
        <form class="chat-form" @submit.prevent="send()">
          <p v-if="error" class="help is-danger mb-2" role="alert">{{ t(`chat.${error}`) }}</p>
          <label for="chat-message" class="is-sr-only">{{ t('chat.message') }}</label>
          <div class="field chat-composer mb-2">
            <div class="control is-expanded">
              <input
                id="chat-message"
                ref="input"
                v-model="draft"
                class="input"
                type="text"
                maxlength="600"
                autocomplete="off"
                :placeholder="t('chat.placeholder')"
                :disabled="pending"
              />
            </div>
            <div class="control">
              <button
                type="submit"
                class="button is-primary"
                :disabled="pending || !draft.trim()"
                :aria-label="t('chat.send')"
              >
                <IconSend :size="20" aria-hidden="true" />
              </button>
            </div>
          </div>
          <div class="chat-form-footer">
            <span class="chat-note">{{ t('chat.privacy') }}</span>
            <button type="button" class="button is-small is-text" @click="reset">
              {{ t('chat.clear') }}
            </button>
          </div>
        </form>
      </section>
    </Transition>
    <button
      v-show="!open"
      ref="launcher"
      type="button"
      class="button chat-launcher"
      :aria-expanded="open"
      aria-controls="site-chat-panel"
      :aria-label="t('chat.open')"
      @click="show"
    >
      <span class="chat-launcher-icon" aria-hidden="true">
        <IconMessageCircle :size="28" />
      </span>
      <span class="chat-launcher-label" aria-hidden="true">{{ t('chat.launcher') }}</span>
    </button>
  </div>
</template>

<style scoped>
/*
 * The site guide as an RPG dialog window: a white pixel frame with an ink inner
 * line, the wolf as the speaker, and framed lines of dialog. The chat only shows on
 * public pages, so the retro tokens (--px-*) are always available here.
 * Rules that compete with the global retro button and field styles start with
 * .site-chat, so they win whatever order the stylesheets load in.
 */
.site-chat {
  position: fixed;
  right: max(1rem, env(safe-area-inset-right));
  bottom: max(1rem, env(safe-area-inset-bottom));
  z-index: 35;
}
/*
 * The four one-axis shadows of a notched pixel frame in the element's own --frame
 * color. Declared on each framed element, because a variable that uses another
 * variable is resolved where it is declared.
 */
.chat-launcher,
.chat-panel,
.chat-avatar,
.chat-bubble,
.chat-composer,
.chat-destination {
  --frame-line:
    0 calc(-1 * var(--px)) 0 0 var(--frame), 0 var(--px) 0 0 var(--frame),
    calc(-1 * var(--px)) 0 0 0 var(--frame), var(--px) 0 0 0 var(--frame);
}

/* Launcher: a raised pixel button that hops twice to say hello. */
.site-chat .chat-launcher {
  --frame: var(--px-ink);
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  /* Sized by its label, so the pixel font's wider letters never get clipped. */
  width: auto;
  height: 56px;
  min-height: 56px;
  margin: 0;
  padding: 0 18px 0 16px;
  border: 0;
  border-radius: 0;
  background: var(--px-moss);
  color: var(--px-on-moss);
  font-weight: 700;
  box-shadow:
    var(--frame-line),
    inset 0 calc(-1 * var(--px)) 0 0 rgb(0 0 0 / 30%),
    calc(var(--px) * 2) calc(var(--px) * 2) 0 var(--px) var(--px-shadow);
  animation: chat-attention 1.2s steps(1) 2;
  transition: none;
}
.site-chat .chat-launcher:hover {
  --frame: var(--px-ember);
  background: var(--px-moss);
  color: var(--px-on-moss);
}
.site-chat .chat-launcher:active {
  transform: translateY(2px);
}
.chat-launcher-icon {
  position: relative;
  flex: none;
  width: 28px;
  height: 28px;
}
.chat-launcher-icon svg {
  display: block;
}
.chat-launcher-label {
  margin-left: 0.6rem;
  font-size: 1rem;
  white-space: nowrap;
}
/* On phones the label would cover page buttons; the icon keeps the button's name. */
@media (max-width: 768px) {
  .site-chat .chat-launcher {
    width: 56px;
    padding: 0;
  }
  .chat-launcher-label {
    display: none;
  }
}
@keyframes chat-attention {
  0%,
  40%,
  100% {
    translate: 0 0;
  }
  10%,
  30% {
    translate: 0 calc(-1 * var(--px));
  }
  20% {
    translate: 0 calc(-2 * var(--px));
  }
}
.chat-panel-enter-active,
.chat-panel-leave-active {
  transition:
    opacity 0.16s steps(4),
    transform 0.16s steps(4);
  transform-origin: bottom right;
}
.chat-panel-enter-from,
.chat-panel-leave-to {
  opacity: 0;
  transform: translateY(calc(var(--px) * 3));
}

/* The dialog window. */
.chat-panel {
  --frame: var(--px-text);
  position: absolute;
  right: 0;
  bottom: 0;
  width: min(380px, calc(100vw - 2rem));
  height: min(540px, calc(100dvh - 110px));
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--px-panel);
  color: var(--px-text);
  box-shadow:
    var(--frame-line),
    inset 0 0 0 var(--px) var(--px-ink),
    calc(var(--px) * 2) calc(var(--px) * 2) 0 var(--px) var(--px-shadow);
}
/* Dotted pixel lines separate the header, the conversation and the composer. */
.chat-header,
.chat-form {
  --dots: repeating-linear-gradient(
    90deg,
    var(--px-line) 0 calc(var(--px) * 2),
    transparent calc(var(--px) * 2) calc(var(--px) * 4)
  );
}
.chat-header {
  display: flex;
  align-items: center;
  gap: 0.8rem;
  padding: 1rem 1rem 0.9rem;
  background: var(--dots) left bottom / 100% var(--px) no-repeat;
}
.chat-header h2 {
  font-weight: 600;
  line-height: 1.3;
}
.chat-header p,
.chat-note {
  color: var(--px-muted);
}
/* The wolf is the guide: its head and shoulders in a small framed portrait. */
.chat-avatar {
  --frame: var(--px-line);
  display: grid;
  place-items: center;
  width: 48px;
  height: 48px;
  flex-shrink: 0;
  margin: var(--px);
  background: var(--px-night);
  box-shadow: var(--frame-line);
}
.chat-avatar svg {
  width: 40px;
  height: 40px;
}
.chat-transcript {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 1rem;
}
.chat-bubble {
  --frame: var(--px-line);
  padding: 0.7rem 0.9rem;
  margin: var(--px) var(--px) calc(var(--px) * 4);
  font-size: 1rem;
  line-height: 1.55;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
  box-shadow: var(--frame-line);
}
.chat-assistant {
  margin-right: 1.25rem;
  background: var(--px-raised);
}
.chat-visitor {
  --frame: var(--px-moss);
  margin-left: 1.75rem;
  background: var(--px-night);
}
.chat-suggestions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.25rem 0.5rem;
}
.site-chat .chat-suggestions .button {
  gap: 0.4rem;
  height: auto;
  min-height: 2.25rem;
  font-size: 0.95rem;
  white-space: normal;
}

/* Composer: one framed field with the send button inside it. */
.chat-form {
  padding: 0.9rem 1rem 0.8rem;
  background: var(--dots) left top / 100% var(--px) no-repeat;
}
.site-chat .chat-composer {
  --frame: var(--px-line);
  display: flex;
  align-items: stretch;
  overflow: hidden;
  margin: var(--px) var(--px) 0.6rem;
  /* A small inset keeps the send button visibly inside the frame. */
  padding: 2px;
  background: var(--px-night);
  box-shadow: var(--frame-line);
}
.site-chat .chat-composer:focus-within {
  --frame: var(--px-ember);
}
.chat-composer .control {
  display: flex;
  min-width: 0;
  margin: 0;
}
.chat-composer .control.is-expanded {
  flex: 1;
}
.site-chat .chat-composer .input,
.site-chat .chat-composer .button {
  height: 44px;
  margin: 0;
  border: 0;
  border-radius: 0;
  box-shadow: none;
}
.site-chat .chat-composer .input {
  /* 16px also stops iOS from zooming in when the field gets focus. */
  font-size: 1rem;
  background: transparent;
  color: var(--px-text);
}
/* The frame turns amber while typing, so the field needs no extra outline. */
.site-chat .chat-composer .input:focus-visible {
  outline: none;
}
.site-chat .chat-composer .button {
  display: grid;
  place-items: center;
  flex: none;
  width: 44px;
  padding: 0;
  background: var(--px-moss);
  color: var(--px-on-moss);
}
.chat-composer .button svg {
  display: block;
  width: 20px;
  height: 20px;
  margin: 0;
}
.site-chat .chat-composer .button:focus-visible {
  outline: 3px solid var(--px-ember);
  outline-offset: -4px;
}
.chat-form .input::placeholder {
  color: var(--px-muted);
  opacity: 1;
}
.button.is-text,
.button.is-ghost {
  color: var(--px-moss);
}
.chat-form-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}
.chat-note {
  font-size: 0.85rem;
}

/* A suggested destination: a framed choice that moves the cursor on hover. */
.chat-destination {
  --frame: var(--px-line);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  margin: var(--px);
  padding: 0.6rem 0.8rem;
  background: var(--px-panel);
  box-shadow: var(--frame-line);
  color: var(--px-moss);
  text-decoration: none;
  white-space: normal;
}
.chat-destination:hover {
  --frame: var(--px-ember);
  text-decoration: none;
}
.chat-destination small,
.chat-destination strong {
  display: block;
  color: inherit;
}
.chat-destination small {
  font-size: 0.85rem;
  color: var(--px-muted);
}
.chat-destination svg {
  flex-shrink: 0;
}
.chat-destination:hover svg {
  translate: var(--px) 0;
}
@media (prefers-reduced-motion: reduce) {
  .site-chat .chat-launcher {
    animation: none;
  }
  .chat-panel-enter-active,
  .chat-panel-leave-active {
    transition: none;
  }
  .site-chat .chat-launcher:active,
  .chat-destination:hover svg {
    transform: none;
    translate: none;
  }
}
@media (max-height: 450px) {
  .chat-header {
    padding-block: 0.5rem;
  }
  .chat-avatar {
    width: 28px;
    height: 28px;
  }
  .chat-avatar svg {
    width: 20px;
    height: 20px;
  }
}
</style>
