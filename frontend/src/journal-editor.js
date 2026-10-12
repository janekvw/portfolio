import StarterKit from '@tiptap/starter-kit'
import Image from '@tiptap/extension-image'
import { Markdown } from '@tiptap/markdown'

export function isUploadedImage(src) {
  return /^\/api\/media\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/full\.jpg$/i.test(
    src || '',
  )
}

// Pasted HTML and Markdown follow the public renderer's uploaded-images-only policy.
const UploadedImage = Image.extend({
  parseHTML() {
    return [
      {
        tag: 'img[src]',
        getAttrs: (element) => (isUploadedImage(element.getAttribute('src')) ? null : false),
      },
    ]
  },
  parseMarkdown(token, helpers) {
    return isUploadedImage(token.href)
      ? helpers.createNode('image', { src: token.href, title: token.title, alt: token.text })
      : helpers.createTextNode(token.text || '')
  },
  renderMarkdown(node) {
    const alt = (node.attrs?.alt || '')
      .replace(/\\/g, '\\\\')
      .replaceAll('[', '\\[')
      .replaceAll(']', '\\]')
      .replace(/[\r\n]/g, ' ')
    return `![${alt}](${node.attrs.src})`
  },
})

export function journalExtensions() {
  return [
    StarterKit.configure({ underline: false, link: { openOnClick: false, autolink: false } }),
    UploadedImage.configure({ HTMLAttributes: { loading: 'lazy', decoding: 'async' } }),
    Markdown,
  ]
}
