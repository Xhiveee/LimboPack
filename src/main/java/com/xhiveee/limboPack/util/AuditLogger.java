package com.xhiveee.limboPack.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Логирует административные (force-*) действия в файл {@code audit.log} рядом с
 * конфигом и одновременно в консоль плагина. Файл дополняется и ротируется
 * по размеру: при превышении {@link #MAX_FILE_SIZE_BYTES} текущий файл
 * переименовывается в {@code audit.log.1} (старый {@code .1} удаляется), и
 * запись продолжается в новый {@code audit.log}.
 */
public final class AuditLogger {

  private static final Logger LOGGER = LoggerFactory.getLogger("LimboPack-Audit");
  private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  /** Maximum audit.log size before rotation (10 MB). */
  private static final long MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024;

  /** Synchronizes rotation + append so concurrent admin commands don't corrupt the file. */
  private static final Object WRITE_LOCK = new Object();

  private AuditLogger() {
  }

  /**
   * Записывает строку аудита.
   *
   * @param dataDirectory папка данных плагина (где лежит config.yml)
   * @param actor         кто выполнил действие (ник игрока или "CONSOLE")
   * @param action        краткое имя действия (например "force-unregister")
   * @param target        ник цели действия (может быть пустым)
   * @param details       дополнительные детали (например новый пароль — НЕ логировать!)
   */
  public static void log(Path dataDirectory, String actor, String action, String target, String details) {
    String line = String.format("[%s] %s | %s | target=%s | %s",
        LocalDateTime.now().format(TS),
        actor == null ? "CONSOLE" : actor,
        action,
        target == null ? "" : target,
        details == null ? "" : details);

    // Always mirror to the plugin console for live visibility.
    LOGGER.info(line);

    Path file = dataDirectory.resolve("audit.log");
    try {
      synchronized (WRITE_LOCK) {
        if (!Files.exists(dataDirectory)) {
          Files.createDirectories(dataDirectory);
        }
        // Rotate if the current file exceeds the size limit.
        if (Files.exists(file) && Files.size(file) >= MAX_FILE_SIZE_BYTES) {
          rotate(dataDirectory, file);
        }
        Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      }
    } catch (IOException e) {
      // Audit failure must not break the calling command — log and continue.
      LOGGER.warn("Failed to append to audit.log", e);
    }
  }

  /**
   * Renames {@code audit.log} → {@code audit.log.1}, deleting any previous
   * {@code audit.log.1} first. If the rename fails (e.g. file is locked on
   * Windows), we continue writing to the current file — rotation will retry
   * on the next log entry.
   */
  private static void rotate(Path dataDirectory, Path current) {
    Path rotated = dataDirectory.resolve("audit.log.1");
    try {
      if (Files.exists(rotated)) {
        Files.delete(rotated);
      }
      Files.move(current, rotated);
    } catch (IOException e) {
      LOGGER.warn("Failed to rotate audit.log, continuing with current file", e);
    }
  }
}
