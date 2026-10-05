import MarkdownIt from 'markdown-it'

// Raw HTML is disabled. The parser rejects unsafe link protocols by default.
const markdown = new MarkdownIt({ html: false, linkify: false, typographer: true })
const mediaPath =
  /^\/api\/media\/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\/full\.jpg$/i
// Only uploaded images with server-supplied dimensions can render, never external URLs.
markdown.renderer.rules.image = (tokens, index, options, env) => {
  const token = tokens[index]
  const image = env.images?.find(
    (image) => image.url === token.attrGet('src') && mediaPath.test(image.url),
  )
  const escape = markdown.utils.escapeHtml
  if (!image) return escape(token.content)
  const widths = new Map([
    [image.thumbnailWidth, image.thumbnailUrl],
    [image.mediumWidth, image.mediumUrl],
    [image.width, image.url],
  ])
  const srcset = [...widths]
    .sort(([a], [b]) => a - b)
    .map(([width, url]) => `${url} ${width}w`)
    .join(', ')
  return `<img src="${escape(image.thumbnailUrl)}" srcset="${escape(srcset)}" sizes="(max-width: 768px) calc(100vw - 48px), 740px" width="${image.width}" height="${image.height}" alt="${escape(token.content || image.alt)}" loading="lazy" decoding="async" class="responsive-image" />`
}
export function uploadedImageIds(text) {
  const ids = new Set()
  for (const token of markdown.parse(text || '', {})) {
    for (const child of token.children || []) {
      if (child.type === 'image') {
        const match = mediaPath.exec(child.attrGet('src') || '')
        if (match) ids.add(match[1])
      }
    }
  }
  return [...ids].slice(0, 20)
}
export function renderMarkdown(text, images = []) {
  return markdown.render(text || '', { images })
}
