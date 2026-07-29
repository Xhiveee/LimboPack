package com.xhiveee.limboPack.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/**
 * Глобальные сообщения плагина (не относятся к конкретному модулю).
 * Загружается из messages.yml рядом с config.yml. Имеет собственную палитру.
 * Префикс берётся из MainConfig и применяется с палитрой этого конфига.
 *
 * <p>Вся логика форматирования (палитра, плейсхолдеры, экранирование аргументов)
 * вынесена в {@link MessageConfig}.</p>
 */
public class GlobalMessagesConfig extends MessageConfig {

  public GlobalMessagesConfig(File file, InputStream defaultResource, MainConfig mainConfig)
      throws IOException {
    super(file, defaultResource, mainConfig);
  }
}
