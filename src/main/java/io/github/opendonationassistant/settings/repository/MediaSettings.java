package io.github.opendonationassistant.settings.repository;

import io.github.opendonationassistant.commons.ToString;
import io.github.opendonationassistant.events.config.ConfigCommand;
import io.github.opendonationassistant.events.config.ConfigCommandSender;
import io.github.opendonationassistant.events.widget.Widget;
import io.github.opendonationassistant.settings.repository.MediaSettingsData.TARIFICATION;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MediaSettings {

  private Logger log = LoggerFactory.getLogger(MediaSettings.class);

  private MediaSettingsData data;
  private MediaSettingsDataRepository repository;
  private ConfigCommandSender configCommandSender;

  public MediaSettings(
    MediaSettingsDataRepository repository,
    ConfigCommandSender configCommandSender,
    MediaSettingsData data
  ) {
    this.repository = repository;
    this.configCommandSender = configCommandSender;
    this.data = data;
  }

  public void update(MediaSettingsData data) {
    this.data = data;
  }

  public void save() {
    this.repository.findById(data.id()).ifPresentOrElse(
        old -> {
          log.info("Updating settings: {}", data.id());
          repository.update(data);
        },
        () -> {
          log.info("Saving new settings:{}", ToString.asJson(data));
          repository.save(data);
        }
      );
  }

  public void apply(Widget.WidgetConfig config) {
    var tooltip = get(config, "requestTooltip")
      .map(property -> (String) property.value())
      .orElse("");
    var tarification = get(config, "tarification").map(property ->
      (Map<String, Object>) property.value()
    );
    var requestCost = tarification
      .flatMap(value -> Optional.ofNullable((Integer) value.get("cost")))
      .orElse(100);
    var tarificationMode = tarification
      .flatMap(value -> Optional.ofNullable((String) value.get("method")))
      .orElse("perLink");
    Integer maxLen = get(config, "maxLen")
      .map(property -> (Map<String, Object>) property.value())
      .map(value -> {
        if ((Boolean) value.getOrDefault("limitLen", false)) {
          return (Integer) value.getOrDefault("limit", 60);
        }
        return null;
      })
      .orElse(null);
    var maxAmount = get(config, "songMaxAmount")
      .map(property -> (Integer) property.value())
      .orElse(12);
    var requestsEnabled = get(config, "requestsEnabled")
      .map(property -> (Boolean) property.value())
      .orElse(true);
    var showQueueSize = get(config, "showQueueSizeOnPage")
      .map(property -> (Boolean) property.value())
      .orElse(true);
    var updated = new MediaSettingsData(
      data.id(),
      data.recipientId(),
      requestCost,
      "perLink".equals(tarificationMode)
        ? TARIFICATION.PER_LINK
        : TARIFICATION.PER_MINUTE,
      maxLen,
      maxAmount,
      get(config, "requestViewAmount")
        .map(property -> (Integer) property.value())
        .orElse(0),
      requestsEnabled,
      get(config, "youtubeEnabled")
        .map(property -> (Boolean) property.value())
        .orElse(true),
      get(config, "vkvideoEnabled")
        .map(property -> (Boolean) property.value())
        .orElse(true),
      get(config, "rutubeEnabled")
        .map(property -> (Boolean) property.value())
        .orElse(false),
      tooltip,
      get(config, "wordsBlacklist")
        .map(property -> (String) property.value())
        .orElse("")
        .lines()
        .map(String::trim)
        .filter(word -> !word.isBlank())
        .toList()
    );

    configCommandSender.send(
      new ConfigCommand.PutKeyValue(
        data.recipientId(),
        "paymentpage",
        "media.requests.disabled.permanently",
        false
      )
    );
    configCommandSender.send(
      new ConfigCommand.PutKeyValue(
        data.recipientId(),
        "paymentpage",
        "media.requests.amount",
        maxAmount
      )
    );
    configCommandSender.send(
      new ConfigCommand.PutKeyValue(
        data.recipientId(),
        "paymentpage",
        "media.requests.tooltip",
        tooltip
      )
    );
    configCommandSender.send(
      new ConfigCommand.PutKeyValue(
        data.recipientId(),
        "paymentpage",
        "media.requests.cost",
        requestCost
      )
    );
    configCommandSender.send(
      new ConfigCommand.PutKeyValue(
        data.recipientId(),
        "paymentpage",
        "media.requests.enabled",
        requestsEnabled
      )
    );
    configCommandSender.send(
      new ConfigCommand.PutKeyValue(
        data.recipientId(),
        "paymentpage",
        "media.requests.showQueueSize",
        showQueueSize
      )
    );

    this.data = updated;
    this.save();
  }

  public MediaSettingsData getData() {
    return this.data;
  }

  public Integer minViewAmount() {
    return this.data.requestViewAmount();
  }

  public boolean passWordsBlacklist(String title) {
    var normalizedTitle = title.toLowerCase().trim();
    return this.data
      .wordsBlacklist()
      .stream()
      .filter(word -> word != null && !word.isBlank())
      .map(word -> word.toLowerCase().trim())
      .noneMatch(normalizedTitle::contains);
  }

  private Optional<Widget.WidgetProperty> get(
    Widget.WidgetConfig config,
    String property
  ) {
    return Optional.ofNullable(config.properties())
      .orElse(List.of())
      .stream()
      .filter(it -> property.equals(it.name()))
      .findFirst();
  }
}
