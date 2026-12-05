<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { IconArrowRight, IconMessageCircle, IconRobot, IconSend, IconX } from '../icons'

const { t, locale } = useI18n({ useScope: 'global' })
const router = useRouter()
const preferenceKey = 'site-chat-dismissed'
function dismissed() {
  try {
    return localStorage.getItem(preferenceKey) === 'true'
  } catch {
    return false
  }
}
const open = ref(!dismissed())
const launcher = ref(null)
const input = ref(null)
const transcript = ref(null)
const draft = ref('')
const messages = ref([])
const pending = ref(false)
const error = ref('')
let controller
const allowedPaths = new Set(['/', '/about', '/projects', '/journal', '/contact'])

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
  if (event.key === preferenceKey) open.value = event.newValue !== 'true'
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
    messages.value.push({ role: 'assistant', content: reply.answer, destination, mode: reply.mode })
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
          <span class="chat-avatar" aria-hidden="true"><IconRobot :size="25" /></span>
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
              class="button is-small is-rounded"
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
            <p v-if="message.mode === 'offline'" class="chat-note mt-2">{{ t('chat.offline') }}</p>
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
.site-chat {
  position: fixed;
  right: max(1rem, env(safe-area-inset-right));
  bottom: max(1rem, env(safe-area-inset-bottom));
  z-index: 35;
}
.chat-launcher {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 164px;
  height: 56px;
  min-height: 56px;
  padding: 0 16px;
  overflow: hidden;
  border: 1px solid color-mix(in srgb, var(--site-accent), var(--site-text) 15%);
  border-radius: 999px;
  background: var(--site-accent);
  color: var(--site-background);
  box-shadow:
    0 8px 24px #0003,
    inset 0 1px 0 #fff2;
  animation: chat-attention 1.8s ease-out 2;
  transition:
    transform 0.2s ease,
    background-color 0.2s ease,
    color 0.2s ease;
}
.chat-launcher:hover {
  background: var(--site-accent);
  color: var(--site-background);
  transform: translateY(-2px);
}
.chat-launcher:active {
  transform: scale(0.95);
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
  max-width: 110px;
  margin-left: 0.6rem;
  overflow: hidden;
  font-size: 0.85rem;
  white-space: nowrap;
  transition:
    max-width 0.25s ease,
    margin-left 0.25s ease,
    opacity 0.15s ease;
}
@keyframes chat-attention {
  0% {
    box-shadow:
      0 8px 24px #0003,
      0 0 0 0 color-mix(in srgb, var(--site-accent), transparent 55%);
  }
  100% {
    box-shadow:
      0 8px 24px #0003,
      0 0 0 12px transparent;
  }
}
.chat-panel-enter-active,
.chat-panel-leave-active {
  transition:
    opacity 0.2s ease,
    transform 0.2s ease;
  transform-origin: bottom right;
}
.chat-panel-enter-from,
.chat-panel-leave-to {
  opacity: 0;
  transform: translateY(12px) scale(0.97);
}
@media (prefers-reduced-motion: reduce) {
  .chat-launcher {
    animation: none;
  }
  .chat-launcher,
  .chat-launcher-label,
  .chat-panel-enter-active,
  .chat-panel-leave-active {
    transition: none;
  }
  .chat-launcher:hover,
  .chat-launcher:active {
    transform: none;
  }
}
.chat-panel {
  position: absolute;
  right: 0;
  bottom: 0;
  width: min(380px, calc(100vw - 2rem));
  height: min(540px, calc(100dvh - 110px));
  display: flex;
  flex-direction: column;
  border: 1px solid var(--site-border);
  border-radius: 16px;
  overflow: hidden;
  background: var(--site-surface);
  box-shadow: 0 12px 48px #0003;
  color: var(--site-text);
}
.chat-header {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  padding: 1rem;
  border-bottom: 1px solid var(--site-border);
}
.chat-header p,
.chat-note {
  color: var(--site-muted);
}
.chat-avatar {
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  flex-shrink: 0;
  border-radius: 50%;
  color: var(--site-accent);
  background: var(--site-tag-bg);
}
.chat-transcript {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 1rem;
}
.chat-bubble {
  padding: 0.8rem 1rem;
  margin-bottom: 0.75rem;
  border-radius: 12px;
  font-size: 0.9rem;
  line-height: 1.6;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}
.chat-assistant {
  background: var(--site-hover);
  margin-right: 1rem;
}
.chat-visitor {
  background: var(--site-tag-bg);
  border: 1px solid var(--site-tag-border);
  margin-left: 1.5rem;
}
.chat-suggestions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}
.chat-suggestions .button {
  background: var(--site-surface);
  color: var(--site-text);
  border-color: var(--site-border);
  white-space: normal;
  height: auto;
  min-height: 2rem;
}
.chat-form {
  padding: 0.8rem 1rem;
  border-top: 1px solid var(--site-border);
}
.chat-composer {
  display: flex;
  align-items: stretch;
  overflow: hidden;
  border: 1px solid var(--site-border);
  border-radius: 8px;
  background: var(--site-background);
}
.chat-composer:focus-within {
  outline: 2px solid var(--site-accent);
  outline-offset: 2px;
}
.chat-composer .control {
  display: flex;
  min-width: 0;
  margin: 0;
}
.chat-composer .control.is-expanded {
  flex: 1;
}
.chat-composer .input,
.chat-composer .button {
  height: 44px;
  margin: 0;
  border: 0;
  border-radius: 0;
}
.chat-composer .input {
  font-size: 0.875rem;
  background: transparent;
  color: var(--site-text);
  box-shadow: none;
}
.chat-composer .button {
  display: grid;
  place-items: center;
  flex: none;
  width: 44px;
  padding: 0;
}
.chat-composer .button svg {
  display: block;
  width: 20px;
  height: 20px;
  margin: 0;
}
.chat-composer .button:focus-visible {
  outline-offset: -4px;
}
.chat-form .input::placeholder {
  color: var(--site-muted);
  opacity: 1;
}
.button.is-text,
.button.is-ghost {
  color: var(--site-accent);
}
.chat-form-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}
.chat-note {
  font-size: 0.7rem;
}
.chat-destination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding: 0.7rem 0.85rem;
  border: 1px solid var(--site-tag-border);
  border-radius: 10px;
  background: var(--site-tag-bg);
  color: var(--site-accent);
  text-decoration: none;
  white-space: normal;
}
.chat-destination small,
.chat-destination strong {
  display: block;
  color: inherit;
}
.chat-destination small {
  font-size: 0.7rem;
  color: var(--site-muted);
}
.chat-destination svg {
  flex-shrink: 0;
  transition: transform 0.2s ease;
}
.chat-destination:hover svg {
  transform: translateX(4px);
}
@media (prefers-reduced-motion: reduce) {
  .chat-destination svg {
    transition: none;
    transform: none;
  }
}
@media (max-height: 450px) {
  .chat-header {
    padding: 0.5rem 1rem;
  }
  .chat-avatar {
    width: 30px;
    height: 30px;
  }
}
</style>
