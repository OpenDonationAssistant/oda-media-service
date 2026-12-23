package io.github.opendonationassistant.settings.repository;

import io.github.opendonationassistant.commons.StringListConverter;
import io.micronaut.data.annotation.Id;
import io.micronaut.data.annotation.MappedEntity;
import io.micronaut.data.annotation.MappedProperty;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.annotation.Nullable;
import java.util.List;

@Serdeable
@MappedEntity("settings")
public record MediaSettingsData(
  @Id @MappedProperty("id") String id,
  @MappedProperty("recipient_id") String recipientId,
  @MappedProperty("song_request_cost") @Nullable Integer songRequestCost,
  @MappedProperty("tarification") TARIFICATION tarification,
  @MappedProperty("max_len") @Nullable Integer maxLen,
  @MappedProperty("max_amount") Integer maxAmount,
  @MappedProperty("request_view_amount") Integer requestViewAmount,
  @MappedProperty("requests_enabled") Boolean requestsEnabled,
  @MappedProperty("youtube_enabled") Boolean youtubeEnabled,
  @MappedProperty("vkvideo_enabled") Boolean vkvideoEnabled,
  @MappedProperty("rutube_enabled") Boolean rutubeEnabled,
  @MappedProperty("request_tooltip") String requestTooltip,
  @MappedProperty(
    value = "wordsblacklist",
    converter = StringListConverter.class
  )
  List<String> wordsBlacklist
) {
  @Serdeable
  public static enum TARIFICATION {
    PER_LINK,
    PER_MINUTE,
  }
}
