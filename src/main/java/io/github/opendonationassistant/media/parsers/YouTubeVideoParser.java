package io.github.opendonationassistant.media.parsers;

import io.github.opendonationassistant.commons.logging.ODALogger;
import io.github.opendonationassistant.events.history.HistoryFacade;
import io.github.opendonationassistant.integration.youtube.ContentDetails;
import io.github.opendonationassistant.integration.youtube.Statistics;
import io.github.opendonationassistant.integration.youtube.Video;
import io.github.opendonationassistant.integration.youtube.YouTube;
import io.github.opendonationassistant.media.repository.VideoData;
import io.github.opendonationassistant.media.repository.VideoDataRepository;
import io.github.opendonationassistant.media.senders.ReadyVideoNotificationSender;
import io.github.opendonationassistant.media.video.prepared.PreparedVideo;
import io.github.opendonationassistant.settings.repository.MediaSettings;
import io.github.opendonationassistant.settings.repository.MediaSettingsRepository;
import io.micronaut.core.annotation.Order;
import io.micronaut.http.HttpStatus;
import io.micronaut.problem.HttpStatusType;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.zalando.problem.Problem;

@Singleton
@Order(3)
public class YouTubeVideoParser implements VideoParser {

  public static final String YOUTUBE_REGEX =
    "^((?:https?:)?\\/\\/)?((?:www|m)\\.)?((?:youtube(-nocookie)?\\.com|youtu.be))(\\/(?:[\\w\\-]+\\?v=|embed\\/|live\\/|v\\/)?)([\\w\\-]+)(\\S+)?$";

  public static final Pattern YOUTUBE_PATTERN = Pattern.compile(
    YOUTUBE_REGEX,
    Pattern.MULTILINE
  );

  private final ODALogger log = new ODALogger(this);
  private final YouTube youTube;
  private final MediaSettingsRepository settingsRepository;
  private final VideoDataRepository dataRepository;
  private final ReadyVideoNotificationSender notificationSender;
  private final HistoryFacade historyFacade;

  @Inject
  public YouTubeVideoParser(
    YouTube youTube,
    MediaSettingsRepository settingsRepository,
    VideoDataRepository dataRepository,
    ReadyVideoNotificationSender notificationSender,
    HistoryFacade historyFacade
  ) {
    this.youTube = youTube;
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
    if (url == null || url.isBlank()) {
      return CompletableFuture.completedFuture(Optional.empty());
    }
    Matcher matcher = YOUTUBE_PATTERN.matcher(url);
    if (!matcher.matches()) {
      return CompletableFuture.completedFuture(Optional.empty());
    }
    final MediaSettings settings = settingsRepository.getByRecipientId(
      recipientId
    );
    if (!settings.getData().youtubeEnabled()) {
      throw Problem.builder()
        .withTitle("Incorrect media")
        .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
        .withDetail("YouTube requests are disabled")
        .build();
    }
    String videoId = matcher.group(6);

    return youTube
      .list(videoId)
      .thenApply(found -> {
        log.debug("YouTube video search result", Map.of("videoId", videoId));
        if (found.items() == null || found.items().isEmpty()) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video not found on YouTube")
            .build();
        }
        Video video = found.items().iterator().next();

        final Long duration = Optional.ofNullable(video.contentDetails())
          .map(ContentDetails::duration)
          .map(Duration::parse)
          .map(Duration::toSeconds)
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

        var viewCount = Optional.ofNullable(video.statistics())
          .map(Statistics::viewCount)
          .map(Long::parseLong)
          .orElse(0L);
        if (viewCount < settings.minViewAmount()) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video has too few views")
            .build();
        }

        if (
          Optional.ofNullable(video.snippet())
            .map(it -> it.title())
            .filter(title -> settings.passWordsBlacklist(title))
            .isEmpty()
        ) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video contains blacklisted words")
            .build();
        }

        if (
          Optional.ofNullable(video.contentDetails())
            .map(ContentDetails::contentRating)
            .map(it -> it.get("ytRating"))
            .map(it -> "ytAgeRestricted".equals(it))
            .orElse(false)
        ) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video must not be age-restricted")
            .build();
        }

        var snippet = video.snippet();
        if (snippet == null) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Invalid video")
            .build();
        }

        return new ParsedVideo(
          new VideoData(
            id,
            videoId,
            "youtube",
            "https://www.youtube.com/watch?v=%s".formatted(videoId),
            Optional.ofNullable(snippet.title()).orElse(""),
            Optional.ofNullable(snippet.thumbnails())
              .map(it -> it.get("default"))
              .map(it -> it.url())
              .orElse(""),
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
