package io.github.stcarolas.oda.media.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.opendonationassistant.commons.Amount;
import io.github.opendonationassistant.events.history.HistoryFacade;
import io.github.opendonationassistant.integration.rutube.RutubeApi;
import io.github.opendonationassistant.integration.rutube.RutubeApi.VideoInfo;
import io.github.opendonationassistant.integration.vk.VKApi;
import io.github.opendonationassistant.integration.youtube.YouTube;
import io.github.opendonationassistant.media.commands.PrepareVideo;
import io.github.opendonationassistant.media.commands.PrepareVideo.PrepareVideoCommand;
import io.github.opendonationassistant.media.parsers.RutubeVideoParser;
import io.github.opendonationassistant.media.parsers.VKLiveParser;
import io.github.opendonationassistant.media.parsers.VideoParser;
import io.github.opendonationassistant.media.parsers.YouTubeVideoParser;
import io.github.opendonationassistant.media.repository.VideoData;
import io.github.opendonationassistant.media.repository.VideoDataRepository;
import io.github.opendonationassistant.media.repository.VideoRepository;
import io.github.opendonationassistant.media.senders.ReadyVideoNotificationSender;
import io.github.opendonationassistant.settings.repository.MediaSettings;
import io.github.opendonationassistant.settings.repository.MediaSettingsData;
import io.github.opendonationassistant.settings.repository.MediaSettingsData.TARIFICATION;
import io.github.opendonationassistant.settings.repository.MediaSettingsRepository;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.zalando.problem.Problem;

public class PrepareVideoRutubeTest {

  private static final String VIDEO_ID = "0123456789abcdef0123456789abcdef";
  private static final String RUTUBE_URL = "https://rutube.ru/video/" + VIDEO_ID;
  private static final String EMBED_URL =
    "https://rutube.ru/play/embed/" + VIDEO_ID;
  private static final String RECIPIENT_ID = "recipient";

  private final YouTube youTube = mock(YouTube.class);
  private final VKApi vk = mock(VKApi.class);
  private final RutubeApi rutube = mock(RutubeApi.class);
  private final MediaSettingsRepository settingsRepository = mock(
    MediaSettingsRepository.class
  );
  private final VideoDataRepository videoDataRepository = mock(
    VideoDataRepository.class
  );
  private final ReadyVideoNotificationSender notificationSender = mock(
    ReadyVideoNotificationSender.class
  );
  private final HistoryFacade historyFacade = mock(HistoryFacade.class);
  private final MediaSettings settings = mock(MediaSettings.class);

  @Test
  public void prepareRutubeWithPerLinkTarification() {
    stubSettings(TARIFICATION.PER_LINK, true);
    stubRutubeVideo(90);
    stubSave();

    var response = controller()
      .prepareVideo(new PrepareVideoCommand(RUTUBE_URL, RECIPIENT_ID))
      .join();

    assertEquals(HttpStatus.OK, response.getStatus());
    var body = response.body();
    var saved = ArgumentCaptor.forClass(VideoData.class);
    verify(videoDataRepository).save(saved.capture());
    assertEquals(saved.getValue().id(), body.id());
    assertEquals(VIDEO_ID, body.originId());
    assertEquals("rutube", body.provider());
    assertEquals(EMBED_URL, body.url());
    assertEquals("Rutube title", body.title());
    assertEquals("https://rutube.ru/thumbnail.jpg", body.thumbnail());
    assertEquals(new Amount(100, 0, "RUB"), body.cost());
    assertEquals("rutube", saved.getValue().provider());
    assertEquals(VIDEO_ID, saved.getValue().originId());
    assertEquals(EMBED_URL, saved.getValue().url());
    assertEquals("prepared", saved.getValue().status());
  }

  @Test
  public void prepareRutubeWithPerMinuteTarification() {
    stubSettings(TARIFICATION.PER_MINUTE, true);
    stubRutubeVideo(90);
    stubSave();

    var response = controller()
      .prepareVideo(new PrepareVideoCommand(RUTUBE_URL, RECIPIENT_ID))
      .join();

    assertEquals(new Amount(150, 0, "RUB"), response.body().cost());
  }

  @Test
  public void prepareRutubeWithDisabledSettingThrowsProblem() {
    stubSettings(TARIFICATION.PER_LINK, false);

    var error = assertThrows(CompletionException.class, () ->
      controller()
        .prepareVideo(new PrepareVideoCommand(RUTUBE_URL, RECIPIENT_ID))
        .join()
    );

    var problem = assertInstanceOf(Problem.class, error.getCause());
    assertEquals("Rutube requests are disabled", problem.getDetail());
  }

  @Test
  public void prepareRutubeWithInvalidUrlThrowsProblem() {
    stubSettings(TARIFICATION.PER_LINK, true);

    var error = assertThrows(CompletionException.class, () ->
      controller()
        .prepareVideo(
          new PrepareVideoCommand(
            "https://rutube.ru/video/invalid",
            RECIPIENT_ID
          )
        )
        .join()
    );

    var problem = assertInstanceOf(Problem.class, error.getCause());
    assertEquals("Invalid Rutube URL", problem.getDetail());
  }

  @Test
  public void prepareRutubeWithBlacklistedTitleIsRejected() {
    stubSettings(TARIFICATION.PER_LINK, true);
    stubRutubeVideo(90);
    when(settings.passWordsBlacklist(any())).thenReturn(false);

    var error = assertThrows(CompletionException.class, () ->
      controller()
        .prepareVideo(new PrepareVideoCommand(RUTUBE_URL, RECIPIENT_ID))
        .join()
    );

    var problem = assertInstanceOf(Problem.class, error.getCause());
    assertEquals("Video contains blacklisted words", problem.getDetail());
  }

  @Test
  public void prepareRutubeWithoutVideoIsRejected() {
    stubSettings(TARIFICATION.PER_LINK, true);
    HttpResponse<VideoInfo> notFound = HttpResponse.status(HttpStatus.NOT_FOUND);
    when(rutube.video(VIDEO_ID)).thenReturn(
      CompletableFuture.completedFuture(notFound)
    );

    var error = assertThrows(CompletionException.class, () ->
      controller()
        .prepareVideo(new PrepareVideoCommand(RUTUBE_URL, RECIPIENT_ID))
        .join()
    );

    var problem = assertInstanceOf(Problem.class, error.getCause());
    assertEquals("Video not found on Rutube", problem.getDetail());
  }

  private PrepareVideo controller() {
    var parsers = List.<VideoParser>of(
      new RutubeVideoParser(
        rutube,
        settingsRepository,
        videoDataRepository,
        notificationSender,
        historyFacade
      ),
      new VKLiveParser(
        vk,
        settingsRepository,
        videoDataRepository,
        notificationSender,
        historyFacade
      ),
      new YouTubeVideoParser(
        youTube,
        settingsRepository,
        videoDataRepository,
        notificationSender,
        historyFacade
      )
    );
    return new PrepareVideo(
      new VideoRepository(
        videoDataRepository,
        notificationSender,
        historyFacade,
        parsers
      ),
      settingsRepository
    );
  }

  private void stubSettings(TARIFICATION tarification, boolean rutubeEnabled) {
    var data = new MediaSettingsData(
      "settings-1",
      RECIPIENT_ID,
      100,
      tarification,
      null,
      12,
      0,
      true,
      true,
      true,
      rutubeEnabled,
      "",
      List.of()
    );
    when(settings.getData()).thenReturn(data);
    when(settings.minViewAmount()).thenReturn(0);
    when(settings.passWordsBlacklist(any())).thenReturn(true);
    when(settingsRepository.getByRecipientId(RECIPIENT_ID)).thenReturn(settings);
  }

  private void stubRutubeVideo(Integer duration) {
    var info = new VideoInfo(
      VIDEO_ID,
      "Rutube title",
      "https://rutube.ru/thumbnail.jpg",
      null,
      duration,
      1000L,
      false,
      false,
      false
    );
    HttpResponse<VideoInfo> response = HttpResponse.ok(info);
    when(rutube.video(VIDEO_ID)).thenReturn(
      CompletableFuture.completedFuture(response)
    );
  }

  private void stubSave() {
    when(videoDataRepository.save(any(VideoData.class))).thenAnswer(
      invocation -> invocation.getArgument(0)
    );
  }
}
