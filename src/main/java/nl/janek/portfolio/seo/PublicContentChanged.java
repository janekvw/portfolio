package nl.janek.portfolio.seo;

/**
 * Something visitors can open changed: a project was added, edited or removed, or a journal entry
 * was published or taken offline. Published inside the transaction that made the change; listeners
 * decide when to act on it.
 */
public record PublicContentChanged() {}
