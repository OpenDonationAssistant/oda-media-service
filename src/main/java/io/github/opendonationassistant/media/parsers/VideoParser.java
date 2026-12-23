package io.github.opendonationassistant.media.parsers;

import io.github.opendonationassistant.media.video.prepared.PreparedVideo;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;

public interface VideoParser {
  CompletableFuture<Optional<PreparedVideo>> parse(
    String id,
    @Nullable String url,
    String recipientId
  );
}
