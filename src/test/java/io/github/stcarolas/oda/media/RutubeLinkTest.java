package io.github.stcarolas.oda.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.opendonationassistant.integration.rutube.RutubeLink;
import java.util.Optional;
import org.junit.jupiter.api.Test;

public class RutubeLinkTest {

  private static final String VIDEO_ID = "0123456789abcdef0123456789abcdef";

  @Test
  public void extractsIdFromVideoUrl() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("https://rutube.ru/video/" + VIDEO_ID)
    );
  }

  @Test
  public void extractsIdFromVideoUrlWithTrailingSlash() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("https://rutube.ru/video/" + VIDEO_ID + "/")
    );
  }

  @Test
  public void extractsIdFromVideoUrlWithQuery() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("https://rutube.ru/video/" + VIDEO_ID + "?t=10")
    );
  }

  @Test
  public void extractsIdFromVideoUrlWithFragment() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("https://rutube.ru/video/" + VIDEO_ID + "#start")
    );
  }

  @Test
  public void extractsIdFromHttpUrl() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("http://rutube.ru/video/" + VIDEO_ID)
    );
  }

  @Test
  public void extractsIdFromWwwUrl() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("https://www.rutube.ru/video/" + VIDEO_ID)
    );
  }

  @Test
  public void extractsIdFromUrlWithoutScheme() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("rutube.ru/video/" + VIDEO_ID)
    );
  }

  @Test
  public void extractsIdFromEmbedUrl() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("https://rutube.ru/play/embed/" + VIDEO_ID)
    );
  }

  @Test
  public void extractsIdFromShortsUrl() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("https://rutube.ru/shorts/" + VIDEO_ID)
    );
  }

  @Test
  public void extractsIdFromUppercaseHost() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("https://RUTUBE.RU/video/" + VIDEO_ID)
    );
  }

  @Test
  public void trimsInput() {
    assertEquals(
      Optional.of(VIDEO_ID),
      RutubeLink.videoId("  https://rutube.ru/video/" + VIDEO_ID + "  ")
    );
  }

  @Test
  public void rejectsForeignHost() {
    assertTrue(
      RutubeLink.videoId("https://youtube.com/watch?v=" + VIDEO_ID).isEmpty()
    );
  }

  @Test
  public void rejectsLookalikeHost() {
    assertTrue(
      RutubeLink.videoId("https://rutube.ru.example.com/video/" + VIDEO_ID)
        .isEmpty()
    );
  }

  @Test
  public void rejectsShortId() {
    assertTrue(
      RutubeLink.videoId("https://rutube.ru/video/0123456789abcdef").isEmpty()
    );
  }

  @Test
  public void rejectsNonHexId() {
    assertTrue(
      RutubeLink.videoId(
        "https://rutube.ru/video/zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"
      )
        .isEmpty()
    );
  }

  @Test
  public void rejectsExtraPathSegment() {
    assertTrue(
      RutubeLink.videoId("https://rutube.ru/video/" + VIDEO_ID + "/extra")
        .isEmpty()
    );
  }

  @Test
  public void rejectsUnknownPath() {
    assertTrue(
      RutubeLink.videoId("https://rutube.ru/channel/" + VIDEO_ID).isEmpty()
    );
  }

  @Test
  public void rejectsEmptyUrl() {
    assertTrue(RutubeLink.videoId("").isEmpty());
  }

  @Test
  public void detectsRutubeUrl() {
    assertTrue(
      RutubeLink.isRutubeUrl("https://rutube.ru/video/" + VIDEO_ID)
    );
  }

  @Test
  public void detectsRutubeUrlCaseInsensitively() {
    assertTrue(
      RutubeLink.isRutubeUrl("https://RUTUBE.RU/video/" + VIDEO_ID)
    );
  }

  @Test
  public void doesNotDetectForeignUrl() {
    assertFalse(RutubeLink.isRutubeUrl("https://youtube.com/watch?v=abc"));
  }

  @Test
  public void doesNotDetectNullUrl() {
    assertFalse(RutubeLink.isRutubeUrl(null));
  }

  @Test
  public void buildsEmbedUrl() {
    assertEquals(
      "https://rutube.ru/play/embed/" + VIDEO_ID,
      RutubeLink.embedUrl(VIDEO_ID)
    );
  }
}
