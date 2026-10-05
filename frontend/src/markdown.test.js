import { test } from 'node:test'
import assert from 'node:assert/strict'
import { renderMarkdown, uploadedImageIds } from './markdown.js'

test('renders headings, fenced code, lists, and safe links', () => {
  const html = renderMarkdown(
    '## Notes\n\n- Learning\n\n```java\nSystem.out.println("Hello");\n```\n\n[Docs](https://spring.io)',
  )
  assert.match(html, /<h2>Notes<\/h2>/)
  assert.match(html, /<ul>/)
  assert.match(html, /language-java/)
  assert.match(html, /href="https:\/\/spring.io"/)
})

test('renders uploaded inline images responsively and lazily with escaped descriptions', () => {
  const id = 'af0b12ce-3124-4fa0-9a24-a61700000001'
  const url = `/api/media/${id}/full.jpg`
  const text = `![A <view> & details](${url})`
  const html = renderMarkdown(text, [
    {
      url,
      width: 1920,
      height: 1080,
      mediumWidth: 1280,
      thumbnailWidth: 640,
      mediumUrl: `/api/media/${id}/medium.jpg`,
      thumbnailUrl: `/api/media/${id}/thumbnail.jpg`,
    },
  ])
  assert.match(html, /loading="lazy"/)
  assert.match(html, /width="1920" height="1080"/)
  assert.match(html, /640w.*1280w.*1920w/)
  assert.match(html, /alt="A &lt;view&gt; &amp; details"/)
  assert.deepEqual(
    uploadedImageIds(`${text}\n\n${text}\n\n![external](https://example.com/photo.jpg)`),
    [id],
  )
  assert.doesNotMatch(renderMarkdown(text), /<img/)
  assert.deepEqual(uploadedImageIds(`\`![code](${url})\``), [])
})

test('escapes raw HTML and rejects script links and external inline images', () => {
  const html = renderMarkdown(
    '<script>alert(1)</script>\n\n[x](javascript:alert(1))\n\n![Tracker](https://example.com/tracker.png)',
  )
  assert.doesNotMatch(html, /<script|href="javascript:|<img/)
  assert.match(html, /&lt;script&gt;/)
})
