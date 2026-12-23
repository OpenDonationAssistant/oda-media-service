package io.github.opendonationassistant.media.parsers;

import io.github.opendonationassistant.events.history.HistoryFacade;
import io.github.opendonationassistant.integration.rutube.RutubeApi;
import io.github.opendonationassistant.integration.rutube.RutubeLink;
import io.github.opendonationassistant.media.repository.VideoData;
import io.github.opendonationassistant.media.repository.VideoDataRepository;
import io.github.opendonationassistant.media.senders.ReadyVideoNotificationSender;
import io.github.opendonationassistant.media.video.prepared.PreparedVideo;
import io.github.opendonationassistant.settings.repository.MediaSettings;
import io.github.opendonationassistant.settings.repository.MediaSettingsRepository;
import io.micronaut.core.annotation.Order;
import io.micronaut.core.util.StringUtils;
import io.micronaut.http.HttpStatus;
import io.micronaut.problem.HttpStatusType;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;
import org.zalando.problem.Problem;

@Singleton
@Order(1)
public class RutubeVideoParser implements VideoParser {

  private final RutubeApi rutube;
  private final MediaSettingsRepository settingsRepository;
  private final VideoDataRepository dataRepository;
  private final ReadyVideoNotificationSender notificationSender;
  private final HistoryFacade historyFacade;

  @Inject
  public RutubeVideoParser(
    RutubeApi rutube,
    MediaSettingsRepository settingsRepository,
    VideoDataRepository dataRepository,
    ReadyVideoNotificationSender notificationSender,
    HistoryFacade historyFacade
  ) {
    this.rutube = rutube;
    this.settingsRepository = settingsRepository;
    this.dataRepository = dataRepository;
    this.notificationSender = notificationSender;
    this.historyFacade = historyFacade;
  }

  @Override
  public CompletableFuture<Optional<PreparedVideo>> parse(
    String id,
    @Nullable String url,
    String recipientId
  ) {
    if (url == null || !RutubeLink.isRutubeUrl(url)) {
      return CompletableFuture.completedFuture(Optional.empty());
    }
    final MediaSettings settings = settingsRepository.getByRecipientId(
      recipientId
    );
    if (!settings.getData().rutubeEnabled()) {
      throw Problem.builder()
        .withTitle("Incorrect media")
        .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
        .withDetail("Rutube requests are disabled")
        .build();
    }
    var parsedOriginId = RutubeLink.videoId(url);
    if (parsedOriginId.isEmpty()) {
      throw Problem.builder()
        .withTitle("Incorrect media")
        .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
        .withDetail("Invalid Rutube URL")
        .build();
    }
    var originId = parsedOriginId.get();
    return rutube
      .video(originId)
      .thenApply(response -> {
        var info = response.body();
        var status = response.getStatus().getCode();
        if (status < 200 || status >= 300 || info == null) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video not found on Rutube")
            .build();
        }
        if (
          Boolean.TRUE.equals(info.isDeleted()) ||
          Boolean.TRUE.equals(info.isHidden())
        ) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video not found on Rutube")
            .build();
        }
        var title = Optional.ofNullable(info.title()).orElse("");
        if (!settings.passWordsBlacklist(title)) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video contains blacklisted words")
            .build();
        }
        if (Boolean.TRUE.equals(info.isAdult())) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video must not be age-restricted")
            .build();
        }
        long duration = Optional.ofNullable(info.duration())
          .map(Integer::longValue)
          .orElse(0L);
        if (
          settings.getData().maxLen() != null &&
          duration > settings.getData().maxLen()
        ) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video is too long")
            .build();
        }
        var viewCount = Optional.ofNullable(info.hits()).orElse(0L);
        if (viewCount < settings.minViewAmount()) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video has too few views")
            .build();
        }
        var embedUrl = Optional.ofNullable(info.embedUrl())
          .filter(StringUtils::hasText)
          .orElseGet(() -> RutubeLink.embedUrl(originId));
        var thumbnail = Optional.ofNullable(info.thumbnailUrl()).orElse("");
        return new ParsedVideo(
          new VideoData(
            id,
            originId,
            "rutube",
            embedUrl,
            title,
            thumbnail,
            "prepared",
            null,
            null,
            null,
            null,
            "ODA"
          ),
          duration
        );
      })
      .thenApply(parsed ->
        new ParsedVideo(
          dataRepository.save(parsed.data()),
          parsed.duration()
        )
      )
      .thenApply(parsed ->
        new PreparedVideo(
          parsed.data(),
          dataRepository,
          notificationSender,
          historyFacade,
          parsed.duration()
        )
      )
      .thenApply(Optional::of);
  }

  private record ParsedVideo(VideoData data, long duration) {}
}
