package io.github.opendonationassistant.media.video.prepared;

import io.github.opendonationassistant.commons.logging.ODALogger;
import io.github.opendonationassistant.events.history.HistoryFacade;
import io.github.opendonationassistant.events.history.event.MediaHistoryEvent;
import io.github.opendonationassistant.events.media.ReadyVideoNotification;
import io.github.opendonationassistant.media.repository.VideoData;
import io.github.opendonationassistant.media.repository.VideoDataRepository;
import io.github.opendonationassistant.media.senders.ReadyVideoNotificationSender;
import io.github.opendonationassistant.media.video.HasVideoData;
import io.github.opendonationassistant.media.video.ready.ReadyVideo;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public class PreparedVideo implements HasVideoData {

  private static final ODALogger log = new ODALogger(PreparedVideo.class);
  private VideoData data;
  private final VideoDataRepository repository;
  private final ReadyVideoNotificationSender notificationSender;
  private final HistoryFacade historyFacade;
  private final @Nullable Long duration;

  public PreparedVideo(
    VideoData data,
    VideoDataRepository repository,
    ReadyVideoNotificationSender notificationSender,
    HistoryFacade historyFacade
  ) {
    this(data, repository, notificationSender, historyFacade, null);
  }

  public PreparedVideo(
    VideoData data,
    VideoDataRepository repository,
    ReadyVideoNotificationSender notificationSender,
    HistoryFacade historyFacade,
    @Nullable Long duration
  ) {
    this.data = data;
    this.repository = repository;
    this.notificationSender = notificationSender;
    this.historyFacade = historyFacade;
    this.duration = duration;
  }

  public Optional<Long> duration() {
    return Optional.ofNullable(duration);
  }

  public void linkPayment(String paymentId) {
    this.data = data.withPaymentId(paymentId);
    this.save();
  }

  public void save() {
    log.info("Saving prepared video", Map.of("video", data));
    repository.update(data);
  }

  public ReadyVideo makeReady(
    String owner,
    String recipient,
    @Nullable String paymentId
  ) {
    log.info("Make video ready", Map.of("id", data.id()));
    var updated = data
      .withOwner(owner)
      .withRecipientId(recipient)
      .withStatus("ready")
      .withReadyTimestamp(Instant.now());
    if (paymentId != null) {
      updated = updated.withPaymentId(paymentId);
    }
    var video = new ReadyVideo(updated, repository);
    video.save();
    historyFacade
      .sendEvent(
        new MediaHistoryEvent(
          "payment",
          paymentId,
          recipient,
          video.data().id(),
          video.data().url(),
          video.data().title(),
          video.data().thumbnail()
        )
      )
      .thenComposeAsync(it -> {
        log.info(
          "Send notification to recipient",
          Map.of("recipient", recipient, "video", video.data())
        );
        var readyData = video.data();
        return notificationSender
          .send(
            "%smedia".formatted(recipient),
            new ReadyVideoNotification(
              readyData.id(),
              readyData.originId(),
              readyData.provider(),
              readyData.url(),
              readyData.title(),
              readyData.thumbnail(),
              readyData.status(),
              readyData.owner(),
              readyData.recipientId(),
              readyData.readyTimestamp(),
              readyData.paymentId(),
              readyData.system()
            )
          )
          .thenAccept(ignore ->
            log.info("Notification sent", Map.of("recipient", recipient))
          );
      })
      .join();
    return video;
  }

  @Override
  public VideoData data() {
    return this.data;
  }
}
