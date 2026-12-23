package io.github.stcarolas.oda.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.opendonationassistant.events.history.HistoryFacade;
import io.github.opendonationassistant.integration.rutube.RutubeApi;
import io.github.opendonationassistant.integration.rutube.RutubeApi.VideoInfo;
import io.github.opendonationassistant.integration.vk.VKApi;
import io.github.opendonationassistant.integration.youtube.Snippet;
import io.github.opendonationassistant.integration.youtube.Statistics;
import io.github.opendonationassistant.integration.youtube.Video;
import io.github.opendonationassistant.integration.youtube.Videos;
import io.github.opendonationassistant.integration.youtube.YouTube;
import io.github.opendonationassistant.media.repository.VideoData;
import io.github.opendonationassistant.media.repository.VideoDataRepository;
import io.github.opendonationassistant.media.repository.VideoRepository;
import io.github.opendonationassistant.media.parsers.RutubeVideoParser;
import io.github.opendonationassistant.media.parsers.VKLiveParser;
import io.github.opendonationassistant.media.parsers.VideoParser;
import io.github.opendonationassistant.media.parsers.YouTubeVideoParser;
import io.github.opendonationassistant.media.senders.ReadyVideoNotificationSender;
import io.github.opendonationassistant.media.video.HandledVideo;
import io.github.opendonationassistant.media.video.prepared.PreparedVideo;
import io.github.opendonationassistant.media.video.ready.ReadyVideo;
import io.github.opendonationassistant.settings.repository.MediaSettings;
import io.github.opendonationassistant.settings.repository.MediaSettingsData;
import io.github.opendonationassistant.settings.repository.MediaSettingsData.TARIFICATION;
import io.github.opendonationassistant.settings.repository.MediaSettingsRepository;
import io.micronaut.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.zalando.problem.Problem;

public class VideoRepositoryCreateTest {

  private static final String RUTUBE_ID = "0123456789abcdef0123456789abcdef";

  private final VideoDataRepository dataRepository = mock(
    VideoDataRepository.class
  );
  private final YouTube youTube = mock(YouTube.class);
  private final RutubeApi rutube = mock(RutubeApi.class);
  private final MediaSettingsRepository settingsRepository = mock(
    MediaSettingsRepository.class
  );

  private VideoRepository repository() {
    var notificationSender = mock(ReadyVideoNotificationSender.class);
    var historyFacade = mock(HistoryFacade.class);
    var parsers = List.<VideoParser>of(
      new YouTubeVideoParser(
        youTube,
        settingsRepository,
        dataRepository,
        notificationSender,
        historyFacade
      ),
      new VKLiveParser(
        mock(VKApi.class),
        settingsRepository,
        dataRepository,
        notificationSender,
        historyFacade
      ),
      new RutubeVideoParser(
        rutube,
        settingsRepository,
        dataRepository,
        notificationSender,
        historyFacade
      )
    );
    return new VideoRepository(
      dataRepository,
      notificationSender,
      historyFacade,
      parsers
    );
  }

  @Test
  public void createWithNullUrlFailsWithoutNpe() {
    assertThrows(
      CompletionException.class,
      () -> repository().create("media-1", "recipient", null).join()
    );
  }

  @Test
  public void createWithBlankUrlFailsWithoutNpe() {
    assertThrows(
      CompletionException.class,
      () -> repository().create("media-1", "recipient", "   ").join()
    );
  }

  @Test
  public void createDoesNotBlockWhileParserFutureIsPending() {
    var pending = new CompletableFuture<Optional<PreparedVideo>>();
    VideoParser parser = (id, url, recipientId) -> pending;
    var repository = new VideoRepository(
      dataRepository,
      mock(ReadyVideoNotificationSender.class),
      mock(HistoryFacade.class),
      List.of(parser)
    );

    var future = repository.create(
      "media-1",
      "recipient",
      "https://example.com/video"
    );

    assertFalse(future.isDone());
    var video = mock(PreparedVideo.class);
    pending.complete(Optional.of(video));
    assertSame(video, future.join());
  }

  @Test
  public void createUsesSuppliedIdInsteadOfGeneratingOne() {
    stubYoutubeVideo();

    var created = repository()
      .create("supplied-id", "recipient", "https://youtu.be/kXYiU_JCYtU")
      .join();

    var saved = ArgumentCaptor.forClass(VideoData.class);
    verify(dataRepository).save(saved.capture());
    assertEquals("supplied-id", saved.getValue().id());
    assertEquals("supplied-id", created.data().id());
  }

  @Test
  public void createWithRutubeUrlSavesPreparedVideo() {
    stubRutubeSettings(true);
    var info = new VideoInfo(
      RUTUBE_ID,
      "rutube title",
      "https://rutube.ru/thumbnail.jpg",
      null,
      90,
      1000L,
      false,
      false,
      false
    );
    HttpResponse<VideoInfo> response = HttpResponse.ok(info);
    when(rutube.video(RUTUBE_ID)).thenReturn(
      CompletableFuture.completedFuture(response)
    );
    when(dataRepository.save(any(VideoData.class))).thenAnswer(invocation ->
      invocation.getArgument(0)
    );

    var created = repository()
      .create(
        "media-1",
        "recipient",
        "https://rutube.ru/video/" + RUTUBE_ID
      )
      .join();

    var saved = ArgumentCaptor.forClass(VideoData.class);
    verify(dataRepository).save(saved.capture());
    assertEquals("media-1", saved.getValue().id());
    assertEquals("rutube", saved.getValue().provider());
    assertEquals(RUTUBE_ID, saved.getValue().originId());
    assertEquals(
      "https://rutube.ru/play/embed/" + RUTUBE_ID,
      saved.getValue().url()
    );
    assertEquals("rutube title", saved.getValue().title());
    assertEquals(
      "https://rutube.ru/thumbnail.jpg",
      saved.getValue().thumbnail()
    );
    assertEquals("prepared", saved.getValue().status());
    assertEquals("media-1", created.data().id());
  }

  @Test
  public void createWithRutubeUrlFailsWhenRutubeIsDisabled() {
    stubRutubeSettings(false);

    var error = assertThrows(
      CompletionException.class,
      () ->
        repository()
          .create(
            "media-1",
            "recipient",
            "https://rutube.ru/video/" + RUTUBE_ID
          )
          .join()
    );

    var problem = assertInstanceOf(Problem.class, error.getCause());
    assertEquals("Rutube requests are disabled", problem.getDetail());
  }

  @Test
  public void findByIdMapsStoredStatusToVideoState() {
    when(dataRepository.findById("prepared")).thenReturn(
      Optional.of(videoData("prepared", "prepared"))
    );
    when(dataRepository.findById("ready")).thenReturn(
      Optional.of(videoData("ready", "ready"))
    );
    when(dataRepository.findById("handled")).thenReturn(
      Optional.of(videoData("handled", "handled"))
    );

    var repository = repository();

    assertInstanceOf(
      PreparedVideo.class,
      repository.findById("prepared").orElseThrow()
    );
    assertInstanceOf(
      ReadyVideo.class,
      repository.findById("ready").orElseThrow()
    );
    assertInstanceOf(
      HandledVideo.class,
      repository.findById("handled").orElseThrow()
    );
  }

  @Test
  public void findByIdIsEmptyWhenVideoDoesNotExist() {
    when(dataRepository.findById("missing")).thenReturn(Optional.empty());

    assertTrue(repository().findById("missing").isEmpty());
  }

  private VideoData videoData(String id, String status) {
    return new VideoData(
      id,
      "origin",
      "youtube",
      "https://youtu.be/" + id,
      "title",
      "thumbnail",
      status,
      null,
      "recipient",
      null,
      null,
      "ODA"
    );
  }

  private void stubRutubeSettings(boolean rutubeEnabled) {
    var data = new MediaSettingsData(
      "settings-1",
      "recipient",
      100,
      TARIFICATION.PER_LINK,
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
    var settings = mock(MediaSettings.class);
    when(settings.getData()).thenReturn(data);
    when(settings.minViewAmount()).thenReturn(0);
    when(settings.passWordsBlacklist(any())).thenReturn(true);
    when(settingsRepository.getByRecipientId("recipient")).thenReturn(settings);
  }

  private void stubYoutubeVideo() {
    var data = new MediaSettingsData(
      "settings-1",
      "recipient",
      100,
      TARIFICATION.PER_LINK,
      60,
      12,
      100,
      true,
      true,
      true,
      true,
      "",
      List.of()
    );
    var settings = mock(MediaSettings.class);
    when(settings.getData()).thenReturn(data);
    when(settings.minViewAmount()).thenReturn(100);
    when(settings.passWordsBlacklist(any())).thenReturn(true);
    when(settingsRepository.getByRecipientId("recipient")).thenReturn(settings);
    when(youTube.list("kXYiU_JCYtU")).thenReturn(
      CompletableFuture.completedFuture(
        new Videos(
          List.of(
            new Video(
              "kXYiU_JCYtU",
              new Snippet(null, "title", new HashMap<>()),
              null,
              new Statistics("100")
            )
          )
        )
      )
    );
    when(dataRepository.save(any(VideoData.class))).thenAnswer(invocation ->
      invocation.getArgument(0)
    );
  }
}
