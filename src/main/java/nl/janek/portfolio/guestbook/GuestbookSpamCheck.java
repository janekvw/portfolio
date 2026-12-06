package nl.janek.portfolio.guestbook;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Simple, explainable rules for typical guestbook spam. They do not try to judge opinions or tone:
 * anything they miss can still be hidden in the admin, and a false positive can be published there.
 * The captcha and rate limit stop most automated posts before this check runs.
 */
final class GuestbookSpamCheck {
  // A full URL counts once: the first alternative consumes it, so its domain is not counted again.
  private static final Pattern LINK =
      Pattern.compile(
          "(?i)\\b(?:https?://|www\\.)\\S+|\\b[a-z0-9-]+\\.(?:com|net|ru|xyz|top|biz|info)\\b");
  private static final List<String> BLOCKED =
      List.of(
          "casino",
          "viagra",
          "cialis",
          "bitcoin",
          "forex",
          "payday loan",
          "porn",
          "escort",
          "seo service",
          "backlink",
          "betting");

  private GuestbookSpamCheck() {}

  /** The reason an entry looks like spam, or null when it may be published. */
  static String reason(String name, String message) {
    String text = (name + " " + message).toLowerCase(Locale.ROOT);
    if (LINK.matcher(name + " " + message).results().count() > 1) return "links";
    if (BLOCKED.stream().anyMatch(text::contains)) return "blocked_words";
    if (shouting(message)) return "shouting";
    if (Pattern.compile("(.)\\1{9,}").matcher(message).find()) return "repetition";
    return null;
  }

  private static boolean shouting(String message) {
    long letters = message.chars().filter(Character::isLetter).count();
    long upper = message.chars().filter(Character::isUpperCase).count();
    return letters >= 20 && upper > letters * 0.7;
  }
}
