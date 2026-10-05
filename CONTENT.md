# Images and journal

## Projects and images

Open `/admin`, choose a project, and use the Images section. Upload a JPEG or PNG
up to 5 MB and 20 million pixels (each dimension must also be at most 10,000).
Provide an English description for screen readers; a Dutch description is optional.
Choose existing images from the library to reuse them. A project can have eight
images; the first is its cover. Use **Make cover** to move a selected image first.
Save the project to apply the gallery selection.

An upload is stored immediately, independently of saving the project or journal
entry. Removing an image from a selection leaves it in the library for reuse.
There is no permanent image-deletion or description-editing screen yet.

Uploads are checked by decoding their actual image data, rather than trusting
the filename or MIME type. The backend writes JPEG variants with longest edges
of at most 1920, 1280, and 640 pixels. Smaller images are not enlarged. The original
file and its metadata are not retained; PNG transparency becomes white. Rotate
phone photos before uploading if their orientation relies on camera metadata.
Large reductions use multiple resize passes to avoid aliasing fine details. Each
variant is generated from the decoded source and written at 92% JPEG quality.
These settings apply to new uploads; existing cached image files are unchanged.

Files live in `uploads/` by default, excluded from Git. Set
`MEDIA_STORAGE_DIRECTORY` before starting Spring to choose a different directory.
Back up the directory alongside PostgreSQL. Future Docker/Azure deployment needs
persistent storage: a mounted volume initially, or Azure Blob Storage later.
Uploaded images have public URLs, including images attached to journal drafts;
draft text itself remains private. Upload only images intended for the website.

## Journal writing

Open `/admin/journal` and choose **New entry**. Enter a unique URL name such as
`learning-spring`, an English title, a short introduction, and the story. Add Dutch
versions in the language tab; missing Dutch fields fall back to English per field.
Optionally upload or select one cover image.

Stories use Markdown. For example:

````markdown
## What I learned

Spring's **dependency injection** reminds me of Laravel's service container.

- Controllers receive their dependencies.
- Services handle reusable work.

```java
public ContactController(ContactCaptcha captcha) {
    this.captcha = captcha;
}
```
````

Use **Toggle preview** to check formatting. Headings, lists, links, and fenced code
work; raw HTML is escaped and external inline images display their description
instead of downloading an image. Uploaded images can appear inside a story using
`![Description](/api/media/IMAGE-UUID/full.jpg)`. Image URLs are available in
the upload/library API responses. Inline images use responsive variants and lazy
loading; their metadata is fetched in one bounded batch before rendering the body.
The development sample at `/journal/the-long-way-home` demonstrates this syntax.

Leave **Publish on the website** unchecked to save a private draft. Check it and
save to publish at `/journal/learning-spring`. Unchecking and saving hides the entry
again. Editing an already published entry takes effect when saved. Changing the
URL name changes its address without creating a redirect. Publishing after an
unpublish sets a new publication date.

The public journal loads six summaries per page, then fetches an article body
when opened. The editor lists twenty entries per page; the image library lists
twenty-four. This keeps responses bounded as content grows.

## Performance choices

- `ResponsiveImage.vue` provides `srcset` and `sizes`: the browser chooses a
  suitable image size for the screen and pixel density.
- Below-the-fold images use native `loading="lazy"` and asynchronous decoding.
  The first cover on listing/detail pages loads eagerly with high priority so
  lazy loading does not delay the most visible image.
- Image width and height reserve space before loading to reduce layout shifts.
- Vue Router imports pages on demand. CMS, image picker, and Markdown code are
  separate chunks, so homepage visitors do not download the editor.
- Image responses have a one-year public immutable cache lifetime. Uploads get
  new UUID URLs, so replacing an image does not reuse stale cached bytes.
- Spring compresses eligible API responses above 1 KB. Vite produces minified,
  hashed frontend assets; the production web server should compress those too.
- Modular Bulma Sass includes the components and helpers in use. The production
  CSS build dropped from approximately 70 KB to 42 KB when gzip-compressed.
- JPA entity graphs fetch related image metadata with list queries to avoid
  querying a separate cover for every row.

Lazy loading helps once pages have images beyond the initial viewport. Resizing
and choosing suitable variants also reduce bytes for images that must load right
away. These changes are foundations, not a measured page-speed score. Check the
production build with representative images in browser DevTools/Lighthouse and
measure loading, layout shifts, and transferred bytes before adding more machinery.

Backend checks: `mvn -B test` (Docker required for PostgreSQL integration tests).
Frontend checks, from `frontend/`: `npm test` and `npm run build`.
