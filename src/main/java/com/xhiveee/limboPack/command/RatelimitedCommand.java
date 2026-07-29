package com.xhiveee.limboPack.command;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import java.net.InetAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.xhiveee.limboPack.LimboPack;

public abstract class RatelimitedCommand implements SimpleCommand {

  private static final Map<InetAddress, Long> LAST_USAGE = new ConcurrentHashMap<>();

  private final LimboPack plugin;

  protected RatelimitedCommand(LimboPack plugin) {
    this.plugin = plugin;
  }

  protected boolean checkRatelimit(CommandSource source) {
    if (!(source instanceof com.velocitypowered.api.proxy.Player player)) {
      return true;
    }
    InetAddress address = player.getRemoteAddress().getAddress();
    long now = System.currentTimeMillis();
    long limit = this.plugin.getAuthConfig().getRateLimitMs();
    Long last = LAST_USAGE.get(address);
    if (last != null && now - last < limit) {
      source.sendMessage(this.plugin.getGlobalMessages().getMessage("ratelimited"));
      return false;
    }
    // Intentionally stamp the timestamp on every invocation, including ones that
    // later fail argument validation: in the auth limbo this is the primary spam
    // protection vector, and we want to throttle malformed attempts as well.
    LAST_USAGE.put(address, now);
    return true;
  }

  /**
   * Проверяет, что БД доступна. Если нет — отправляет источнику сообщение об ошибке
   * и возвращает {@code false}. Должен вызываться в начале {@code execute} команд,
   * которым нужен доступ к базе.
   */
  protected boolean requireDatabase(CommandSource source) {
    if (this.plugin.getDatabase() == null) {
      source.sendMessage(this.plugin.getGlobalMessages().getMessage("database-error"));
      return false;
    }
    return true;
  }

  /** Возвращает имя источника команды для аудита (ник игрока или CONSOLE). */
  protected static String actorName(CommandSource source) {
    if (source instanceof com.velocitypowered.api.proxy.Player player) {
      return player.getUsername();
    }
    return "CONSOLE";
  }

  public static void purgeRateLimit(long maxAge) {
    long now = System.currentTimeMillis();
    LAST_USAGE.entrySet().removeIf(entry -> now - entry.getValue() > maxAge);
  }
}
