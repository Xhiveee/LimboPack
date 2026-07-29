package com.xhiveee.limboPack.command;

import com.velocitypowered.api.command.CommandSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.xhiveee.limboPack.LimboPack;
import com.xhiveee.limboPack.db.DatabaseException;
import com.xhiveee.limboPack.util.AuditLogger;

public class ForceUnregisterCommand extends RatelimitedCommand {

  private final LimboPack plugin;

  public ForceUnregisterCommand(LimboPack plugin) {
    super(plugin);
    this.plugin = plugin;
  }

  @Override
  public void execute(Invocation invocation) {
    CommandSource source = invocation.source();
    if (!checkRatelimit(source)) {
      return;
    }
    if (!requireDatabase(source)) {
      return;
    }

    String[] args = invocation.arguments();
    if (args.length != 1) {
      source.sendMessage(this.plugin.getAuthConfig().getMessage("force-unregister-usage"));
      return;
    }

    String nickname = args[0];
    String lowercase = nickname.toLowerCase(Locale.ROOT);
    String actor = actorName(source);

    this.plugin.getDbExecutor().submit(() -> {
      try {
        if (!this.plugin.getDatabase().userExists(lowercase)) {
          source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-change-password-not-registered",
              new Object[]{nickname}));
          return;
        }
        // Warn if the target holds admin permissions — deleting the only admin
        // can lock the server out of management. We don't block the action
        // (the admin may intentionally be cleaning up), just make it loud.
        this.plugin.getServer().getPlayer(nickname).ifPresent(p -> {
          if (p.hasPermission("limbopack.admin.*")) {
            this.plugin.getLogger().warn("Force-unregister targets an admin account: {} (by {})", nickname, actor);
          }
        });
        this.plugin.getDatabase().deleteUser(lowercase);
        this.plugin.removePlayerFromCache(nickname);
        AuditLogger.log(this.plugin.getDataDirectory(), actor, "force-unregister", nickname, "");
        this.plugin.getServer().getPlayer(nickname).ifPresent(player ->
            player.disconnect(this.plugin.getAuthConfig().getMessage("force-unregister-kick")));
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-unregister-successful",
            new Object[]{nickname}));
      } catch (DatabaseException e) {
        this.plugin.getLogger().error("Failed to force unregister user", e);
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-unregister-not-successful",
            new Object[]{nickname}));
      }
    });
  }

  @Override
  public boolean hasPermission(Invocation invocation) {
    return CommandPermissionState.parse(this.plugin.getConfig().getPermissionState("forceunregister"))
        .hasPermission(invocation.source(), "limbopack.admin.forceunregister");
  }

  @Override
  public List<String> suggest(Invocation invocation) {
    if (invocation.arguments().length > 1) {
      return super.suggest(invocation);
    }
    String prefix = invocation.arguments().length == 0 ? "" : invocation.arguments()[0].toLowerCase(Locale.ROOT);
    List<String> result = new ArrayList<>();
    for (com.velocitypowered.api.proxy.Player player : this.plugin.getServer().getAllPlayers()) {
      if (player.getUsername().toLowerCase(Locale.ROOT).startsWith(prefix)) {
        result.add(player.getUsername());
      }
    }
    return result;
  }
}
