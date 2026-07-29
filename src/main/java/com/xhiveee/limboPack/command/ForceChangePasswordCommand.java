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
import com.xhiveee.limboPack.security.PasswordValidator;
import com.xhiveee.limboPack.util.AuditLogger;

public class ForceChangePasswordCommand extends RatelimitedCommand {

  private final LimboPack plugin;

  public ForceChangePasswordCommand(LimboPack plugin) {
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
    if (args.length != 2) {
      source.sendMessage(this.plugin.getAuthConfig().getMessage("force-change-password-usage"));
      return;
    }

    String nickname = args[0];
    String newPassword = args[1];
    String lowercase = nickname.toLowerCase(Locale.ROOT);

    if (!PasswordValidator.validate(this.plugin, source, newPassword)) {
      return;
    }

    int cost = this.plugin.getAuthConfig().getBcryptCost();
    String actor = actorName(source);

    this.plugin.getDbExecutor().submit(() -> {
      try {
        AuthUser user = this.plugin.getDatabase().findByUsername(nickname);
        if (user == null) {
          source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-change-password-not-registered",
              new Object[]{nickname}));
          return;
        }

        String newHash = PasswordHasher.hash(newPassword, cost);
        this.plugin.getDatabase().updatePassword(lowercase, newHash);
        this.plugin.removePlayerFromCache(nickname);
        AuditLogger.log(this.plugin.getDataDirectory(), actor, "force-changepassword", nickname, "");

        // Notify the target player WITHOUT revealing the new password — sending
        // it in chat leaves it in the client chat history and server logs.
        this.plugin.getServer().getPlayer(nickname).ifPresent(player ->
            player.sendMessage(this.plugin.getAuthConfig().getMessage("force-change-password-message")));

        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-change-password-successful",
            new Object[]{nickname}));
      } catch (DatabaseException e) {
        this.plugin.getLogger().error("Failed to force change password", e);
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-change-password-not-successful",
            new Object[]{nickname}));
      }
    });
  }

  @Override
  public boolean hasPermission(Invocation invocation) {
    return CommandPermissionState.parse(this.plugin.getConfig().getPermissionState("forcechangepassword"))
        .hasPermission(invocation.source(), "limbopack.admin.forcechangepassword");
  }

  @Override
  public List<String> suggest(Invocation invocation) {
    if (invocation.arguments().length > 1) {
      return super.suggest(invocation);
    }
    String prefix = invocation.arguments().length == 0 ? "" : invocation.arguments()[0].toLowerCase(Locale.ROOT);
    List<String> result = new ArrayList<>();
    for (Player player : this.plugin.getServer().getAllPlayers()) {
      if (player.getUsername().toLowerCase(Locale.ROOT).startsWith(prefix)) {
        result.add(player.getUsername());
      }
    }
    return result;
  }
}
