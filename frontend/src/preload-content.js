import { initialLocale } from './locale'
import { preloadPublicContent } from './public-content'

// Runs alongside the main application module graph, before Vue mounts a page.
preloadPublicContent(location.pathname, location.search, initialLocale())
