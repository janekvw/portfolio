import { test } from 'node:test'
import assert from 'node:assert/strict'
import { MarkdownManager } from '@tiptap/markdown'
import { journalExtensions } from './journal-editor.js'
import { publicationTime } from './journal-publishing.js'

test('rich editor preserves headings, code language, links, lists, and uploaded images', () => {
  const markdown = new MarkdownManager({ extensions: journalExtensions() })
  const source =
    '## A story\n\n**Bold** and *italic* with [a link](https://example.com).\n\n- First\n- Second\n\n```java\nSystem.out.println("Hello");\n```\n\n![Description](/api/media/90384999-4943-4fd7-8ab9-a1ee37449d20/full.jpg)'
  const roundtrip = markdown.serialize(markdown.parse(source))
  assert.match(roundtrip, /## A story/)
  assert.match(roundtrip, /\*\*Bold\*\*/)
  assert.match(roundtrip, /\[a link\]\(https:\/\/example.com\)/)
  assert.match(roundtrip, /```java/)
  assert.match(roundtrip, /System.out.println/)
  assert.match(
    roundtrip,
    /!\[Description\]\(\/api\/media\/90384999-4943-4fd7-8ab9-a1ee37449d20\/full.jpg\)/,
  )
  assert.match(roundtrip, /First/)
  assert.match(roundtrip, /Second/)
})

test('external and inline data images cannot become image nodes in the editor', () => {
  const markdown = new MarkdownManager({ extensions: journalExtensions() })
  const document = markdown.parse(
    '![External](https://tracker.example/a.jpg)\n\n![Data](data:image/png;base64,AAAA)',
  )
  assert.doesNotMatch(JSON.stringify(document), /"type":"image"/)
  assert.match(JSON.stringify(document), /External/)
})

test('image descriptions containing brackets remain literal text', () => {
  const markdown = new MarkdownManager({ extensions: journalExtensions() })
  const document = {
    type: 'doc',
    content: [
      {
        type: 'image',
        attrs: {
          src: '/api/media/90384999-4943-4fd7-8ab9-a1ee37449d20/full.jpg',
          alt: 'Screenshot [before] and [after]',
        },
      },
    ],
  }
  const roundtrip = markdown.parse(markdown.serialize(document))
  assert.equal(roundtrip.content[0].attrs.alt, 'Screenshot [before] and [after]')
})

test('publication input rejects past and invalid dates and sends UTC', () => {
  assert.equal(publicationTime('not a date', 0), null)
  assert.equal(publicationTime('', 0), null)
  assert.equal(publicationTime('2026-10-05T12:00:00Z', Date.parse('2026-10-05T12:00:00Z')), null)
  assert.equal(publicationTime('2026-10-05T14:00:00+02:00', 0), '2026-10-05T12:00:00.000Z')
})
