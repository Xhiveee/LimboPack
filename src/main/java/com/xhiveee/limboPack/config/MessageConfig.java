package com.xhiveee.limboPack.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.MessageFormat;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Базовый класс для конфигов, содержащих сообщения (prefix + секция messages).
 * Объединяет общую логику форматирования: применение палитры, подстановку
 * именованных плейсхолдеров, нумерованных аргументов через {@link MessageFormat}
 * и экранирование аргументов перед MiniMessage, чтобы пользовательский ввод
 * (ники, пароли в сообщениях об ошибках) не мог внедрить MiniMessage-теги.
 */
public abstract class MessageConfig extends BaseYamlConfig {

  private static final Logger LOGGER = LoggerFactory.getLogger(MessageConfig.class);

  protected final MainConfig mainConfig;

  protected MessageConfig(File file, InputStream defaultResource, MainConfig mainConfig)
      throws IOException {
    super(file, defaultResource);
    this.mainConfig = mainConfig;
  }

  // --- Prefix (resolved from MainConfig with this module's palette) ---
  public Component getPrefix() {
    String raw = this.mainConfig.getPrefixRaw();
    return MiniMessage.miniMessage().deserialize(applyPalette(raw));
  }

  // --- Component message (with prefix) ---
  public Component getMessage(String key) {
    return getMessage(key, Collections.emptyMap());
  }

  public Component getMessage(String key, Map<String, String> placeholders) {
    String raw = getString("messages." + key, key);
    String processed = applyPalette(raw);
    processed = applyPlaceholders(processed, placeholders);
    Component message = MiniMessage.miniMessage().deserialize(processed);
    return Component.empty().append(getPrefix()).append(Component.space()).append(message);
  }

  public Component getMessage(String key, String... pairs) {
    Map<String, String> placeholders = toPlaceholderMap(key, pairs);
    return getMessage(key, placeholders);
  }

  // Message with MessageFormat numbered args + named placeholders
  public Component getMessageArgs(String key, Object[] args, String... pairs) {
    String raw = getString("messages." + key, key);
    String processed = applyPalette(raw);
    if (args != null && args.length > 0) {
      // Escape each arg so user-supplied values (nicks, etc.) cannot inject
      // MiniMessage tags. MessageFormat uses {0}, {1}... placeholders, which
      // are not affected by escaping.
      Object[] escaped = new Object[args.length];
      for (int i = 0; i < args.length; i++) {
        escaped[i] = args[i] == null ? "" : MiniMessage.miniMessage().escapeTags(args[i].toString());
      }
      processed = MessageFormat.format(processed, escaped);
    }
    Map<String, String> placeholders = toPlaceholderMap(key, pairs);
    processed = applyPlaceholders(processed, placeholders);
    Component message = MiniMessage.miniMessage().deserialize(processed);
    return Component.empty().append(getPrefix()).append(Component.space()).append(message);
  }

  // --- Kick message (no prefix, raw component) ---
  public Component getKickMessage(String key, Object... args) {
    String raw = getString("messages." + key, key);
    String processed = applyPalette(raw);
    if (args != null && args.length > 0) {
      Object[] escaped = new Object[args.length];
      for (int i = 0; i < args.length; i++) {
        escaped[i] = args[i] == null ? "" : MiniMessage.miniMessage().escapeTags(args[i].toString());
      }
      processed = MessageFormat.format(processed, escaped);
    }
    return MiniMessage.miniMessage().deserialize(processed);
  }

  private Map<String, String> toPlaceholderMap(String key, String[] pairs) {
    Map<String, String> placeholders = new HashMap<>();
    if (pairs == null) {
      return placeholders;
    }
    for (int i = 1; i < pairs.length; i += 2) {
      placeholders.put(pairs[i - 1], pairs[i]);
    }
    // Warn on an unpaired trailing key — it would be silently dropped otherwise.
    if (pairs.length % 2 == 1) {
      LOGGER.warn("Odd number of placeholder pairs for message key '{}' ({} args) — last key '{}' ignored",
          key, pairs.length, pairs[pairs.length - 1]);
    }
    return placeholders;
  }

  private String applyPlaceholders(String text, Map<String, String> placeholders) {
    if (placeholders == null || placeholders.isEmpty()) {
      return text;
    }
    String result = text;
    for (Map.Entry<String, String> entry : placeholders.entrySet()) {
      String value = entry.getValue() == null ? "" : MiniMessage.miniMessage().escapeTags(entry.getValue());
      result = result.replace("{" + entry.getKey() + "}", value);
    }
    return result;
  }
}
