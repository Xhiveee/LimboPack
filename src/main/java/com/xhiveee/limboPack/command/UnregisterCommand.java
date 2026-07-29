package com.xhiveee.limboPack.command;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.xhiveee.limboPack.LimboPack;
import com.xhiveee.limboPack.db.AuthUser;
import com.xhiveee.limboPack.db.DatabaseException;
import com.xhiveee.limboPack.security.PasswordHasher;

public class UnregisterCommand extends RatelimitedCommand {

  private final LimboPack plugin;

  public UnregisterCommand(LimboPack plugin) {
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

    if (source instanceof Player player) {
      unregisterSelf(player, args, source);
    } else {
      unregisterConsole(args, source);
    }
  }

  private void unregisterSelf(Player player, String[] args, CommandSource source) {
    String confirmKeyword = this.plugin.getAuthConfig().getConfirmKeyword();

    if (args.length != 2 || !confirmKeyword.equalsIgnoreCase(args[1])) {
      source.sendMessage(this.plugin.getAuthConfig().getMessage("unregister-usage"));
      return;
    }

    String usernameLowercase = player.getUsername().toLowerCase(Locale.ROOT);
    String passwordInput = args[0];

    this.plugin.getDbExecutor().submit(() -> {
      AuthUser user = this.plugin.getDatabase().findByUsername(player.getUsername());
      if (user == null) {
        source.sendMessage(this.plugin.getAuthConfig().getMessage("not-registered"));
        return;
      }

      if (!PasswordHasher.verify(passwordInput, user.getPasswordHash())) {
        source.sendMessage(this.plugin.getAuthConfig().getMessage("wrong-password"));
        return;
      }

      try {
        this.plugin.getDatabase().deleteUser(usernameLowercase);
        this.plugin.removePlayerFromCache(player.getUsername());
        player.disconnect(this.plugin.getAuthConfig().getMessage("unregister-successful"));
      } catch (DatabaseException e) {
        this.plugin.getLogger().error("Failed to unregister user", e);
        source.sendMessage(this.plugin.getGlobalMessages().getMessage("database-error"));
      }
    });
  }

  private void unregisterConsole(String[] args, CommandSource source) {
    if (args.length != 1) {
      source.sendMessage(this.plugin.getAuthConfig().getMessage("unregister-console-usage"));
      return;
    }

    String nickname = args[0];
    String lowercase = nickname.toLowerCase(Locale.ROOT);

    this.plugin.getDbExecutor().submit(() -> {
      try {
        if (!this.plugin.getDatabase().userExists(lowercase)) {
          source.sendMessage(this.plugin.getAuthConfig().getMessage("not-registered"));
          return;
        }
        this.plugin.getDatabase().deleteUser(lowercase);
        this.plugin.removePlayerFromCache(nickname);
        this.plugin.getServer().getPlayer(nickname).ifPresent(player ->
            player.disconnect(this.plugin.getAuthConfig().getMessage("force-unregister-kick")));
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-unregister-successful",
            new Object[]{nickname}));
      } catch (DatabaseException e) {
        this.plugin.getLogger().error("Failed to unregister user from console", e);
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-unregister-not-successful",
            new Object[]{nickname}));
      }
    });
  }

  @Override
  public List<String> suggest(Invocation invocation) {
    if (!(invocation.source() instanceof Player) && invocation.arguments().length <= 1) {
      String prefix = invocation.arguments().length == 0 ? "" : invocation.arguments()[0].toLowerCase(Locale.ROOT);
      List<String> result = new ArrayList<>();
      for (Player p : this.plugin.getServer().getAllPlayers()) {
        if (p.getUsername().toLowerCase(Locale.ROOT).startsWith(prefix)) {
          result.add(p.getUsername());
        }
      }
      return result;
    }
    return super.suggest(invocation);
  }

  @Override
  public boolean hasPermission(Invocation invocation) {
    return CommandPermissionState.parse(this.plugin.getConfig().getPermissionState("unregister"))
        .hasPermission(invocation.source(), "limbopack.commands.unregister");
  }
}
