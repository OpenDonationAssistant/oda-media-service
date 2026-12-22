package io.github.opendonationassistant.integration.rutube;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

public final class RutubeLink {

  private static final Pattern VIDEO_ID_PATTERN = Pattern.compile(
    "^(?:https?://)?(?:www\\.)?rutube\\.ru/(?:video|shorts|play/embed)/([0-9a-f]{32})(?:/?)(?:[?#].*)?$",
    Pattern.CASE_INSENSITIVE
  );

  private RutubeLink() {}

  public static Optional<String> videoId(String url) {
    var matcher = VIDEO_ID_PATTERN.matcher(url.trim());
    if (!matcher.matches()) {
      return Optional.empty();
    }
    return Optional.of(matcher.group(1));
  }

  public static boolean isRutubeUrl(String url) {
    return (
      url != null && url.toLowerCase(Locale.ROOT).contains("rutube.ru")
    );
  }

  public static String embedUrl(String id) {
    return "https://rutube.ru/play/embed/%s".formatted(id);
  }
}
