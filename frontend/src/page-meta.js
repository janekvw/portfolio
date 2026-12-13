// The text search engines show under a page's title, and whether they may list the page at all.
// The router sets both for every page; a project or story replaces the description with its own.

const MAX_LENGTH = 160

function metaTag(name) {
  let tag = document.head.querySelector(`meta[name="${name}"]`)
  if (!tag) {
    tag = document.createElement('meta')
    tag.name = name
    document.head.append(tag)
  }
  return tag
}

// Search engines cut long descriptions off anyway; end on a whole word instead.
export function shortDescription(text) {
  const plain = String(text ?? '')
    .replace(/\s+/g, ' ')
    .trim()
  if (plain.length <= MAX_LENGTH) return plain
  const cut = plain.slice(0, MAX_LENGTH - 1)
  return `${cut.slice(0, cut.lastIndexOf(' ') > 0 ? cut.lastIndexOf(' ') : cut.length)}…`
}

export function setPageMeta({ description, noindex = false }) {
  if (description) metaTag('description').content = shortDescription(description)
  if (noindex) metaTag('robots').content = 'noindex'
  else document.head.querySelector('meta[name="robots"]')?.remove()
}
