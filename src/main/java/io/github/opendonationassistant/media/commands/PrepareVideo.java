package io.github.opendonationassistant.media.commands;

import com.fasterxml.uuid.Generators;
import io.github.opendonationassistant.commons.Amount;
import io.github.opendonationassistant.commons.logging.ODALogger;
import io.github.opendonationassistant.media.repository.VideoRepository;
import io.github.opendonationassistant.settings.repository.MediaSettings;
import io.github.opendonationassistant.settings.repository.MediaSettingsData.TARIFICATION;
import io.github.opendonationassistant.settings.repository.MediaSettingsRepository;
import io.micronaut.core.util.StringUtils;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Put;
import io.micronaut.problem.HttpStatusType;
import io.micronaut.security.annotation.Secured;
import io.micronaut.security.rules.SecurityRule;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.zalando.problem.Problem;

@Controller
public class PrepareVideo {

  private final ODALogger log = new ODALogger(this);

  private final VideoRepository videoRepository;
  private final MediaSettingsRepository settingsRepository;

  @Inject
  public PrepareVideo(
    VideoRepository videoRepository,
    MediaSettingsRepository settingsRepository
  ) {
    this.videoRepository = videoRepository;
    this.settingsRepository = settingsRepository;
  }

  @Put("/media/video")
  @Secured(SecurityRule.IS_ANONYMOUS)
  public CompletableFuture<HttpResponse<PrepareVideoResponse>> prepareVideo(
    @Body PrepareVideoCommand command
  ) {
    if (!StringUtils.hasText(command.url())) {
      throw Problem.builder()
        .withTitle("Incorrect media")
        .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
        .withDetail("Отсутствует ссылка")
        .build();
    }
    log.info("Preparing media", Map.of("url", command.url()));
    var id = Generators.timeBasedEpochGenerator().generate().toString();
    return videoRepository
      .create(id, command.recipientId(), command.url())
      .thenApply(video -> {
        var settings = settingsRepository.getByRecipientId(
          command.recipientId()
        );
        var data = video.data();
        return HttpResponse.ok(
          new PrepareVideoResponse(
            data.id(),
            data.originId(),
            data.provider(),
            data.url(),
            data.title(),
            data.thumbnail(),
            cost(settings, video.duration())
          )
        );
      });
  }

  private Amount cost(MediaSettings settings, Optional<Long> duration) {
    var data = settings.getData();
    var songRequestCost = Optional.ofNullable(data.songRequestCost()).orElse(
      100
    );
    if (data.tarification() == TARIFICATION.PER_MINUTE) {
      return duration
        .map(seconds ->
          new Amount((int) ((seconds * songRequestCost) / 60), 0, "RUB")
        )
        .orElseGet(() -> new Amount(songRequestCost, 0, "RUB"));
    }
    return new Amount(songRequestCost, 0, "RUB");
  }

  @Serdeable
  public static record PrepareVideoResponse(
    String id,
    String originId,
    String provider,
    String url,
    String title,
    String thumbnail,
    Amount cost
  ) {}

  @Serdeable
  public static record PrepareVideoCommand(String url, String recipientId) {}
}
