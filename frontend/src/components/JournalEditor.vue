<script setup>
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { EditorContent, useEditor } from '@tiptap/vue-3'
import { journalExtensions } from '../journal-editor'
import MediaPicker from './MediaPicker.vue'

const props = defineProps({
  modelValue: { type: String, default: '' },
  disabled: Boolean,
  language: { type: String, default: 'en' },
  id: { type: String, required: true },
})
const emit = defineEmits(['update:modelValue', 'busy'])
const { t } = useI18n()
const source = ref(false)
const imagePicker = ref(false)
const images = ref([])
const linkPicker = ref(false)
const link = ref('')
const editor = useEditor({
  extensions: journalExtensions(),
  content: props.modelValue,
  contentType: 'markdown',
  editable: !props.disabled,
  editorProps: {
    attributes: {
      id: props.id,
      role: 'textbox',
      'aria-multiline': 'true',
      'aria-label': t('journal.body'),
      lang: props.language,
    },
  },
  onUpdate: ({ editor }) => emit('update:modelValue', editor.getMarkdown()),
})
watch(
  () => props.modelValue,
  (value) => {
    if (editor.value && value !== editor.value.getMarkdown())
      editor.value.commands.setContent(value, { contentType: 'markdown', emitUpdate: false })
  },
)
watch(
  () => props.disabled,
  (disabled) => editor.value?.setEditable(!disabled),
)
const tools = [
  { label: 'bold', text: 'B', active: 'bold', run: (chain) => chain.toggleBold() },
  { label: 'italic', text: 'I', active: 'italic', run: (chain) => chain.toggleItalic() },
  {
    label: 'heading',
    text: 'H2',
    active: 'heading',
    attrs: { level: 2 },
    run: (chain) => chain.toggleHeading({ level: 2 }),
  },
  {
    label: 'subheading',
    text: 'H3',
    active: 'heading',
    attrs: { level: 3 },
    run: (chain) => chain.toggleHeading({ level: 3 }),
  },
  { label: 'list', text: '• List', active: 'bulletList', run: (chain) => chain.toggleBulletList() },
  {
    label: 'orderedList',
    text: '1. List',
    active: 'orderedList',
    run: (chain) => chain.toggleOrderedList(),
  },
  { label: 'quote', text: '“ ”', active: 'blockquote', run: (chain) => chain.toggleBlockquote() },
  { label: 'code', text: '</>', active: 'code', run: (chain) => chain.toggleCode() },
  { label: 'codeBlock', text: '{ }', active: 'codeBlock', run: (chain) => chain.toggleCodeBlock() },
]
function addLink() {
  if (!link.value || !/^(https?:\/\/|mailto:|\/(?!\/)|#)/i.test(link.value.trim())) return
  editor.value.chain().focus().extendMarkRange('link').setLink({ href: link.value.trim() }).run()
  linkPicker.value = false
}
function toggleLink() {
  link.value = editor.value.getAttributes('link').href || ''
  linkPicker.value = !linkPicker.value
}
function removeLink() {
  editor.value.chain().focus().unsetLink().run()
  linkPicker.value = false
}
function addImage() {
  const image = images.value[0]
  if (!image) return
  editor.value
    .chain()
    .focus()
    .setImage({
      src: image.url,
      alt: props.language === 'nl' ? image.altNl || image.alt : image.alt,
    })
    .run()
  images.value = []
  imagePicker.value = false
}
</script>

<template>
  <div class="journal-editor">
    <div class="journal-toolbar buttons are-small" role="group" :aria-label="t('editor.toolbar')">
      <template v-if="editor && !source">
        <button
          v-for="tool in tools"
          :key="tool.label"
          type="button"
          class="button"
          :class="{ 'is-primary': editor.isActive(tool.active, tool.attrs) }"
          :aria-pressed="editor.isActive(tool.active, tool.attrs)"
          :title="t('editor.' + tool.label)"
          :aria-label="t('editor.' + tool.label)"
          :disabled="disabled"
          @click="tool.run(editor.chain().focus()).run()"
        >
          {{ tool.text }}
        </button>
        <button
          type="button"
          class="button"
          :disabled="disabled"
          :aria-expanded="linkPicker"
          @click="toggleLink"
        >
          {{ t('editor.link') }}
        </button>
        <button
          type="button"
          class="button"
          :disabled="disabled"
          :aria-expanded="imagePicker"
          @click="imagePicker = !imagePicker"
        >
          {{ t('editor.image') }}
        </button>
        <button
          type="button"
          class="button"
          :disabled="disabled || !editor.can().undo()"
          @click="editor.chain().focus().undo().run()"
        >
          {{ t('editor.undo') }}
        </button>
        <button
          type="button"
          class="button"
          :disabled="disabled || !editor.can().redo()"
          @click="editor.chain().focus().redo().run()"
        >
          {{ t('editor.redo') }}
        </button>
      </template>
      <button
        type="button"
        class="button is-text"
        :disabled="disabled"
        :aria-pressed="source"
        @click="source = !source"
      >
        {{ source ? t('editor.visual') : t('editor.source') }}
      </button>
    </div>
    <div v-if="linkPicker && !source" class="field is-grouped p-3">
      <div class="control is-expanded">
        <input
          v-model="link"
          class="input"
          type="text"
          :disabled="disabled"
          :aria-label="t('editor.linkUrl')"
          placeholder="https://"
        />
      </div>
      <button type="button" class="button" :disabled="disabled" @click="addLink">
        {{ t('editor.apply') }}
      </button>
      <button type="button" class="button" :disabled="disabled" @click="removeLink">
        {{ t('editor.removeLink') }}
      </button>
    </div>
    <div v-if="imagePicker && !source" class="p-4">
      <MediaPicker v-model="images" :max="1" :disabled="disabled" @busy="emit('busy', $event)" />
      <button
        type="button"
        class="button is-primary mt-3"
        :disabled="disabled || !images.length"
        @click="addImage"
      >
        {{ t('editor.insertImage') }}
      </button>
    </div>
    <textarea
      v-if="source"
      :id="id"
      :value="modelValue"
      class="textarea journal-source"
      :lang="language"
      :disabled="disabled"
      maxlength="100000"
      :aria-label="t('journal.body')"
      @input="emit('update:modelValue', $event.target.value)"
    ></textarea>
    <EditorContent v-else :editor="editor" class="content journal-writing" />
  </div>
</template>

<style scoped>
.journal-editor {
  border: 1px solid #c9d6df;
  border-radius: 10px;
  overflow: hidden;
}
.journal-toolbar {
  padding: 0.75rem;
  margin: 0;
  background: #f4f7f9;
  border-bottom: 1px solid #c9d6df;
}
.journal-toolbar .button {
  margin-bottom: 0;
}
.journal-source {
  min-height: 520px;
  border: 0;
  font-family: monospace;
}
.journal-writing {
  margin-bottom: 0;
}
.journal-writing :deep(.tiptap) {
  min-height: 520px;
  padding: 1.75rem;
  font-size: 1.05rem;
  line-height: 1.8;
  outline-offset: -3px;
  overflow-wrap: anywhere;
}
.journal-writing :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: 8px;
}
.journal-writing :deep(pre) {
  white-space: pre-wrap;
}
@media (max-width: 768px) {
  .field.is-grouped {
    flex-wrap: wrap;
    gap: 0.75rem;
  }
  .field.is-grouped .control {
    flex-basis: 100%;
    min-width: 0;
    margin-right: 0;
  }
  .journal-writing :deep(.tiptap) {
    padding: 1rem;
  }
}
</style>
