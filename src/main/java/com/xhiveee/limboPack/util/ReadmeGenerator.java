package com.xhiveee.limboPack.util;

import com.xhiveee.limboPack.config.MainConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Генерирует README.md рядом с config.yml со списком команд и пермишений плагина.
 * Файл обновляется при каждой перезагрузке, чтобы отражать актуальные состояния прав.
 */
public final class ReadmeGenerator {

  private ReadmeGenerator() {
  }

  /**
   * Описание команды плагина.
   *
   * @param primary     основная команда (без /)
   * @param aliases     алиасы (без /)
   * @param description описание на русском
   * @param permissionKey ключ в секции permissions конфига
   * @param permissionNode узел права (limbopack.commands.* / limbopack.admin.*)
   * @param requiresAuth требует включённого модуля аутентификации
   * @param subcommands подкоманды (для /limbopack)
   */
  private record CommandInfo(
      String primary,
      List<String> aliases,
      String description,
      String permissionKey,
      String permissionNode,
      boolean requiresAuth,
      List<String> subcommands
  ) {
  }

  private static final List<CommandInfo> COMMANDS = List.of(
      new CommandInfo(
          "limbopack", List.of(),
          "Главная административная команда плагина.",
          "help", "limbopack.commands.help",
          false,
          List.of(
              "reload — перезагрузить конфигурацию (право: limbopack.admin.reload, ключ: reload)",
              "info — статистика плагина (право: limbopack.admin.info, ключ: info)",
              "who — проверка статуса игрока (право: limbopack.admin.who, ключ: who)"
          )
      ),
      new CommandInfo(
          "changepassword", List.of("changepass", "cp"),
          "Сменить свой пароль. Использование: /changepassword [старый] [новый] "
              + "(старый пароль требуется, если в конфиге change-password-need-old=true).",
          "changepassword", "limbopack.commands.changepassword",
          true, List.of()
      ),
      new CommandInfo(
          "unregister", List.of("unreg"),
          "Удалить свой аккаунт. Использование: /unregister [пароль] confirm.",
          "unregister", "limbopack.commands.unregister",
          true, List.of()
      ),
      new CommandInfo(
          "destroysession", List.of("logout"),
          "Уничтожить текущую сессию — следующий вход потребует повторной авторизации.",
          "destroysession", "limbopack.commands.destroysession",
          true, List.of()
      ),
      new CommandInfo(
          "forcelogin", List.of("fl"),
          "Принудительно авторизовать игрока, находящегося в лимбо. "
              + "Использование: /forcelogin [ник].",
          "forcelogin", "limbopack.admin.forcelogin",
          true, List.of()
      ),
      new CommandInfo(
          "forceregister", List.of("fr"),
          "Принудительно зарегистрировать игрока. "
              + "Использование: /forceregister [ник] [пароль].",
          "forceregister", "limbopack.admin.forceregister",
          true, List.of()
      ),
      new CommandInfo(
          "forcechangepassword", List.of("fcp", "forcechangepass"),
          "Принудительно сменить пароль игрока. "
              + "Использование: /forcechangepassword [ник] [новый].",
          "forcechangepassword", "limbopack.admin.forcechangepassword",
          true, List.of()
      ),
      new CommandInfo(
          "forceunregister", List.of("funreg", "fu"),
          "Принудительно удалить аккаунт игрока. "
              + "Использование: /forceunregister [ник].",
          "forceunregister", "limbopack.admin.forceunregister",
          true, List.of()
      )
  );

  /**
   * Генерирует README.md в указанной директории.
   *
   * @param dataDirectory папка данных плагина (где лежит config.yml)
   * @param config        загруженный главный конфиг
   * @param authEnabled   включён ли модуль аутентификации
   */
  public static void generate(Path dataDirectory, MainConfig config, boolean authEnabled)
      throws IOException {
    StringBuilder sb = new StringBuilder();

    sb.append("# LimboPack — справка для администратора\n\n");
    sb.append("Этот файл сгенерирован автоматически плагином LimboPack ")
      .append("и обновляется при каждой перезагрузке конфигурации (`/limbopack reload`).\n");
    sb.append("Не редактируйте его вручную — изменения будут потеряны.\n\n");

    sb.append("## Состояние модулей\n\n");
    sb.append("- **Аутентификация:** ").append(authEnabled ? "включён" : "выключен").append("\n\n");

    if (!authEnabled) {
      sb.append("> Модуль аутентификации выключен (`modules.auth.enabled: false` в `config.yml`).\n");
      sb.append("> Команды, помеченные \"требует auth\", недоступны до включения модуля.\n\n");
    }

    sb.append("## Команды\n\n");
    for (CommandInfo cmd : COMMANDS) {
      writeCommand(sb, cmd, config, authEnabled);
    }

    sb.append("## Права (permissions)\n\n");
    sb.append("Состояния берутся из секции `permissions` файла `config.yml`.\n");
    sb.append("Возможные значения:\n");
    sb.append("- `TRUE` — доступна всем\n");
    sb.append("- `FALSE` — недоступна никому\n");
    sb.append("- `PERMISSION` — требуется соответствующее право\n\n");

    sb.append("| Команда / Подкоманда | Ключ в конфиге | Узел права | Состояние |\n");
    sb.append("|----------------------|----------------|------------|-----------|\n");
    for (CommandInfo cmd : COMMANDS) {
      String state = config.getPermissionState(cmd.permissionKey());
      sb.append("| `").append(cmd.primary()).append("` | `").append(cmd.permissionKey())
        .append("` | `").append(cmd.permissionNode()).append("` | ")
        .append(formatState(state, cmd.permissionNode())).append(" |\n");
    }

    // Подкоманды /limbopack
    String reloadState = config.getPermissionState("reload");
    sb.append("| `/limbopack reload` | `reload` | `limbopack.admin.reload` | ")
      .append(formatState(reloadState, "limbopack.admin.reload")).append(" |\n");

    String infoState = config.getPermissionState("info");
    sb.append("| `/limbopack info` | `info` | `limbopack.admin.info` | ")
      .append(formatState(infoState, "limbopack.admin.info")).append(" |\n");

    String whoState = config.getPermissionState("who");
    sb.append("| `/limbopack who` | `who` | `limbopack.admin.who` | ")
      .append(formatState(whoState, "limbopack.admin.who")).append(" |\n");

    sb.append("\n### Специальные права\n\n");
    sb.append("- `limbopack.auth.bypass` — обход авторизации в Limbo.\n");
    sb.append("- `limbopack.admin.*` — полный доступ к административным командам.\n");

    sb.append("\n## Чат-команды в лимбо (для игроков)\n\n");
    sb.append("Эти команды отправляются в чат во время нахождения в auth-лимбо. ")
      .append("Алиасы настраиваются в `modules/auth.yml` в секции `commands`.\n\n");
    sb.append("- `register` (алиасы: `reg`, `r`) — регистрация. ")
      .append("Использование: `/register [пароль] [повтор]`.\n");
    sb.append("- `login` (алиасы: `log`, `l`) — вход. ")
      .append("Использование: `/login [пароль]`.\n\n");

    sb.append("## Конфигурация\n\n");
    sb.append("- `config.yml` — глобальные настройки: префикс, toggle модулей, БД, права.\n");
    sb.append("- `modules/auth.yml` — настройки модуля аутентификации ")
      .append("(тайминги, пароли, bruteforce, сессии, мир лимбо, сообщения, палитра).\n\n");

    sb.append("---\n");
    sb.append("LimboPack · Velocity-плагин · автор: xhiveee\n");

    Files.writeString(dataDirectory.resolve("README.md"), sb.toString(),
        StandardCharsets.UTF_8);
  }

  private static void writeCommand(StringBuilder sb, CommandInfo cmd, MainConfig config,
      boolean authEnabled) {
    sb.append("### `/").append(cmd.primary()).append("`");
    if (!cmd.aliases().isEmpty()) {
      sb.append("  *(алиасы: ");
      for (int i = 0; i < cmd.aliases().size(); i++) {
        if (i > 0) {
          sb.append(", ");
        }
        sb.append("`/").append(cmd.aliases().get(i)).append("`");
      }
      sb.append(")*");
    }
    sb.append("\n\n");

    sb.append(cmd.description()).append("\n\n");

    if (cmd.requiresAuth() && !authEnabled) {
      sb.append("> ⚠️ Требует включённого модуля аутентификации.\n\n");
    }

    String state = config.getPermissionState(cmd.permissionKey());
    sb.append("- **Право:** `").append(cmd.permissionNode()).append("` — ")
      .append(formatState(state, cmd.permissionNode())).append("\n");

    if (!cmd.subcommands().isEmpty()) {
      sb.append("- **Подкоманды:**\n");
      for (String sub : cmd.subcommands()) {
        sb.append("  - ").append(sub).append("\n");
      }
    }
    sb.append("\n");
  }

  private static String formatState(String state, String permissionNode) {
    if (state == null) {
      return "требуется право `" + permissionNode + "`";
    }
    switch (state.toUpperCase(java.util.Locale.ROOT)) {
      case "TRUE":
        return "доступна всем";
      case "FALSE":
        return "недоступна никому";
      case "PERMISSION":
      default:
        return "требуется право `" + permissionNode + "`";
    }
  }
}
