package io.github.opendonationassistant.media.parsers;

import io.github.opendonationassistant.commons.logging.ODALogger;
import io.github.opendonationassistant.events.history.HistoryFacade;
import io.github.opendonationassistant.integration.vk.VKApi;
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
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.zalando.problem.Problem;

@Singleton
@Order(2)
public class VKLiveParser implements VideoParser {

  public static final Pattern SRC_PATTERN = Pattern.compile(
    ".*src=\\\"(.*?)\\\".*",
    Pattern.MULTILINE
  );

  private final ODALogger log = new ODALogger(this);
  private final VKApi vk;
  private final MediaSettingsRepository settingsRepository;
  private final VideoDataRepository dataRepository;
  private final ReadyVideoNotificationSender notificationSender;
  private final HistoryFacade historyFacade;

  @Inject
  public VKLiveParser(
    VKApi vk,
    MediaSettingsRepository settingsRepository,
    VideoDataRepository dataRepository,
    ReadyVideoNotificationSender notificationSender,
    HistoryFacade historyFacade
  ) {
    this.vk = vk;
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
    if (url == null || !url.contains("vkvideo.ru")) {
      return CompletableFuture.completedFuture(Optional.empty());
    }
    final MediaSettings settings = settingsRepository.getByRecipientId(
      recipientId
    );
    if (!settings.getData().vkvideoEnabled()) {
      throw Problem.builder()
        .withTitle("Incorrect media")
        .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
        .withDetail("VK Video requests are disabled")
        .build();
    }
    var originId = url.replaceAll("https://vkvideo.ru/video", "");
    return vk
      .getEmbeddedInfo(Map.of("url", url, "v", "5.199"))
      .thenApply(response -> response.response())
      .thenApply(info -> {
        log.debug("Got vk video info", Map.of("info", info));
        if (!settings.passWordsBlacklist(info.title())) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Video contains blacklisted words")
            .build();
        }
        var matcher = SRC_PATTERN.matcher(info.html().replaceAll("\\n", ""));
        if (!matcher.matches()) {
          throw Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Unable to parse video")
            .build();
        }
        return new VideoData(
          id,
          originId,
          "vk",
          matcher.group(1),
          info.title(),
          info.thumbnailUrl(),
          "prepared",
          null,
          null,
          null,
          null,
          "ODA"
        );
      })
      .thenApply(dataRepository::save)
      .thenApply(data ->
        new PreparedVideo(
          data,
          dataRepository,
          notificationSender,
          historyFacade
        )
      )
      .thenApply(Optional::of);
  }
}
