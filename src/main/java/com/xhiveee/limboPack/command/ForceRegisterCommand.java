package com.xhiveee.limboPack.command;

import com.velocitypowered.api.command.CommandSource;
import java.util.Locale;
import java.util.UUID;
import com.xhiveee.limboPack.LimboPack;
import com.xhiveee.limboPack.db.DatabaseException;
import com.xhiveee.limboPack.security.PasswordHasher;
import com.xhiveee.limboPack.security.PasswordValidator;
import com.xhiveee.limboPack.util.AuditLogger;

public class ForceRegisterCommand extends RatelimitedCommand {

  private final LimboPack plugin;

  public ForceRegisterCommand(LimboPack plugin) {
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
      source.sendMessage(this.plugin.getAuthConfig().getMessage("force-register-usage"));
      return;
    }

    String nickname = args[0];
    String password = args[1];

    if (!this.plugin.isNicknameValid(nickname)) {
      source.sendMessage(this.plugin.getAuthConfig().getMessage("force-register-incorrect-nickname"));
      return;
    }

    if (!PasswordValidator.validate(this.plugin, source, password)) {
      return;
    }

    String lowercase = nickname.toLowerCase(Locale.ROOT);
    int cost = this.plugin.getAuthConfig().getBcryptCost();
    String actor = actorName(source);

    this.plugin.getDbExecutor().submit(() -> {
      try {
        if (this.plugin.getDatabase().userExists(lowercase)) {
          source.sendMessage(this.plugin.getAuthConfig().getMessage("force-register-taken-nickname"));
          return;
        }

        String hash = PasswordHasher.hash(password, cost);
        // Generate an offline-mode UUID from the nickname so the account has a stable identity.
        // IP is left empty to avoid polluting the IP registration limit for real players.
        UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + nickname).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        this.plugin.getDatabase().createUser(nickname, uuid.toString(), "", hash, System.currentTimeMillis());
        AuditLogger.log(this.plugin.getDataDirectory(), actor, "force-register", nickname, "");
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-register-successful",
            new Object[]{nickname}));
      } catch (DatabaseException e) {
        this.plugin.getLogger().error("Failed to force register user", e);
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-register-not-successful",
            new Object[]{nickname}));
      }
    });
  }

  @Override
  public boolean hasPermission(Invocation invocation) {
    return CommandPermissionState.parse(this.plugin.getConfig().getPermissionState("forceregister"))
        .hasPermission(invocation.source(), "limbopack.admin.forceregister");
  }
}
