package io.github.opendonationassistant.media.repository;

import io.github.opendonationassistant.commons.logging.ODALogger;
import io.github.opendonationassistant.events.history.HistoryFacade;
import io.github.opendonationassistant.media.parsers.VideoParser;
import io.github.opendonationassistant.media.senders.ReadyVideoNotificationSender;
import io.github.opendonationassistant.media.video.HandledVideo;
import io.github.opendonationassistant.media.video.HasVideoData;
import io.github.opendonationassistant.media.video.prepared.PreparedVideo;
import io.github.opendonationassistant.media.video.ready.ReadyVideo;
import io.micronaut.data.model.Page;
import io.micronaut.data.model.Pageable;
import io.micronaut.http.HttpStatus;
import io.micronaut.problem.HttpStatusType;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;
import org.zalando.problem.Problem;

@Singleton
public class VideoRepository {

  private final ODALogger log = new ODALogger(this);
  private final VideoDataRepository dataRepository;
  private final ReadyVideoNotificationSender notificationSender;
  private final HistoryFacade historyFacade;
  private final List<VideoParser> parsers;

  @Inject
  public VideoRepository(
    VideoDataRepository dataRepository,
    ReadyVideoNotificationSender notificationSender,
    HistoryFacade historyFacade,
    List<VideoParser> parsers
  ) {
    this.dataRepository = dataRepository;
    this.notificationSender = notificationSender;
    this.historyFacade = historyFacade;
    this.parsers = parsers;
  }

  public Optional<HasVideoData> findById(String id) {
    return dataRepository.findById(id).map(this::convert);
  }

  private HasVideoData convert(VideoData data) {
    switch (data.status()) {
      case "ready":
        return new ReadyVideo(data, dataRepository);
      case "handled":
        return new HandledVideo(data, dataRepository);
      case "prepared":
      default:
        return new PreparedVideo(
          data,
          dataRepository,
          notificationSender,
          historyFacade
        );
    }
  }

  public CompletableFuture<List<PreparedVideo>> findPreparedVideosForPayment(
    @Nullable String paymentId
  ) {
    if (paymentId == null) {
      return CompletableFuture.completedFuture(List.of());
    }
    log.debug(
      "Getting prepared videos for payment",
      Map.of("paymentId", paymentId)
    );
    return CompletableFuture.supplyAsync(() -> {
      var videos = dataRepository.findByPaymentId(paymentId);
      log.debug(
        "Found videos for payment",
        Map.of("paymentId", paymentId, "videos", videos)
      );
      return videos
        .stream()
        .map(data -> {
          log.debug(
            "Found prepared video for payment",
            Map.of("paymentId", paymentId, "video", data)
          );
          return new PreparedVideo(
            data,
            dataRepository,
            notificationSender,
            historyFacade
          );
        })
        .toList();
    });
  }

  public CompletableFuture<Long> countReadyVideosForRecipientId(
    String recipientId
  ) {
    return dataRepository.countByRecipientIdAndStatus(recipientId, "ready");
  }

  public CompletableFuture<List<ReadyVideo>> findReadyVideosForRecipientId(
    String recipientId
  ) {
    return dataRepository
      .findByRecipientIdAndStatusOrderByReadyTimestamp(recipientId, "ready")
      .thenApply(videos ->
        videos
          .stream()
          .map(data -> new ReadyVideo(data, dataRepository))
          .toList()
      );
  }

  public CompletableFuture<Page<HandledVideo>> findHandledVideosForRecipientId(
    String recipientId,
    Pageable pageable
  ) {
    return dataRepository
      .findByRecipientIdAndStatusOrderByReadyTimestamp(
        recipientId,
        "handled",
        pageable
      )
      .thenApply(videos ->
        videos.map(data -> new HandledVideo(data, dataRepository))
      );
  }

  public CompletableFuture<PreparedVideo> create(
    String id,
    String recipientId,
    String url
  ) {
    if (url == null || url.isBlank()) {
      return CompletableFuture.failedFuture(
        Problem.builder()
          .withTitle("Incorrect media")
          .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
          .withDetail("URL is empty")
          .build()
      );
    }
    log.info(
      "Creating video",
      Map.of("id", id, "url", url, "recipientId", recipientId)
    );
    var parsed = parsers
      .stream()
      .map(parser -> parse(parser, id, url, recipientId))
      .toList();
    return CompletableFuture.allOf(
      parsed.toArray(CompletableFuture[]::new)
    ).thenApply(ignored ->
      parsed
        .stream()
        .map(CompletableFuture::join)
        .flatMap(Optional::stream)
        .findFirst()
        .orElseThrow(() ->
          Problem.builder()
            .withTitle("Incorrect media")
            .withStatus(new HttpStatusType(HttpStatus.BAD_REQUEST))
            .withDetail("Unable to parse video")
            .build()
        )
    );
  }

  private CompletableFuture<Optional<PreparedVideo>> parse(
    VideoParser parser,
    String id,
    String url,
    String recipientId
  ) {
    try {
      return parser.parse(id, url, recipientId);
    } catch (RuntimeException e) {
      return CompletableFuture.failedFuture(e);
    }
  }
}
