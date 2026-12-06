package nl.janek.portfolio.guestbook;

/**
 * The public guestbook changed: an entry was published, hidden or deleted. Published inside the
 * transaction that made the change; listeners decide when to act on it.
 */
public record GuestbookChanged(long entryId) {}
