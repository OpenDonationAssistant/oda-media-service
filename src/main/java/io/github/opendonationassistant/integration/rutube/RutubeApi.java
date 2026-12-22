package io.github.opendonationassistant.integration.rutube;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.PathVariable;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.serde.annotation.Serdeable;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;

@Client(id = "rutube")
public interface RutubeApi {
  @Get("/api/video/{id}/")
  CompletableFuture<HttpResponse<VideoInfo>> video(@PathVariable String id);

  @Serdeable
  public static record VideoInfo(
    @Nullable String id,
    @Nullable String title,
    @JsonProperty("thumbnail_url") @Nullable String thumbnailUrl,
    @JsonProperty("embed_url") @Nullable String embedUrl,
    @Nullable Integer duration,
    @Nullable Long hits,
    @JsonProperty("is_adult") @Nullable Boolean isAdult,
    @JsonProperty("is_deleted") @Nullable Boolean isDeleted,
    @JsonProperty("is_hidden") @Nullable Boolean isHidden
  ) {}
}
