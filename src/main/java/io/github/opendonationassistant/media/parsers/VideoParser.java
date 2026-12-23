package io.github.opendonationassistant.media.parsers;

import io.github.opendonationassistant.media.video.prepared.PreparedVideo;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface VideoParser {
  Optional<PreparedVideo> parse(
    String id,
    @Nullable String url,
    String recipientId
  );
}
