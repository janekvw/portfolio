<script setup>
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { IconX } from '../icons.js'

// A HUD window: a native modal <dialog>, so focus, Escape and the inert page come
// from the browser. A click on the dimmed area or any navigation closes it.
const props = defineProps({
  id: { type: String, required: true },
  title: { type: String, required: true },
  narrow: { type: Boolean, default: false },
})
const { t } = useI18n({ useScope: 'global' })
const dialog = ref(null)
const route = useRoute()

function open() {
  if (!dialog.value.open) dialog.value.showModal()
}
function close() {
  if (dialog.value?.open) dialog.value.close()
}
function closeOnBackdrop(event) {
  if (event.target === dialog.value) close()
}
watch(() => route.fullPath, close)
defineExpose({ open, close })
</script>

<template>
  <dialog
    ref="dialog"
    class="hud-dialog"
    :class="{ 'is-narrow': props.narrow }"
    :aria-labelledby="`${props.id}-title`"
    @click="closeOnBackdrop"
  >
    <div class="hud-dialog-panel pixel-panel">
      <div class="hud-dialog-header">
        <h2 :id="`${props.id}-title`" class="hud-dialog-title">{{ props.title }}</h2>
        <button
          type="button"
          class="button is-small hud-dialog-close"
          :aria-label="t('hud.close')"
          @click="close"
        >
          <IconX :size="18" aria-hidden="true" />
        </button>
      </div>
      <slot :close="close" />
    </div>
  </dialog>
</template>

<style scoped>
/* The dialog is only a positioned layer; the pixel panel inside is the window. */
.hud-dialog {
  width: min(40rem, calc(100vw - 2rem));
  max-height: calc(100dvh - 4rem);
  margin: 6vh auto auto;
  padding: var(--px);
  overflow: visible;
  border: 0;
  background: transparent;
  color: var(--px-text);
}
.hud-dialog.is-narrow {
  width: min(26rem, calc(100vw - 2rem));
}
.hud-dialog::backdrop {
  background: rgb(12 10 28 / 70%);
}
.hud-dialog-panel {
  display: flex;
  flex-direction: column;
  gap: 1rem;
  max-height: calc(100dvh - 4rem - 6vh);
  padding: 1.25rem clamp(1rem, 3vw, 1.75rem) 1.5rem;
  overflow-y: auto;
}
.hud-dialog-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
}
.hud-dialog-title {
  margin: 0;
  font-size: 1.4rem;
  font-weight: 700;
}
</style>
