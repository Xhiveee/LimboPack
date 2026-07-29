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

public class ChangePasswordCommand extends RatelimitedCommand {

  private final LimboPack plugin;

  public ChangePasswordCommand(LimboPack plugin) {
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
    boolean needOld = this.plugin.getAuthConfig().isChangePasswordNeedOld();

    if (source instanceof Player player) {
      // Player changing own password: /changepassword [old] [new]  (or /changepassword [new] if needOld=false)
      changeOwnPassword(player, args, needOld, source);
    } else {
      // Console changing a player's password: /changepassword [ник] [новый]
      changePlayerPasswordConsole(args, source);
    }
  }

  private void changeOwnPassword(Player player, String[] args, boolean needOld, CommandSource source) {
    if (needOld && args.length < 2) {
      source.sendMessage(this.plugin.getAuthConfig().getMessage("change-password-usage"));
      return;
    }
    if (!needOld && args.length < 1) {
      source.sendMessage(this.plugin.getAuthConfig().getMessage("change-password-usage"));
      return;
    }

    String newPassword = needOld ? args[1] : args[0];
    if (!PasswordValidator.validate(this.plugin, source, newPassword)) {
      return;
    }

    String usernameLowercase = player.getUsername().toLowerCase(Locale.ROOT);
    int cost = this.plugin.getAuthConfig().getBcryptCost();

    this.plugin.getDbExecutor().submit(() -> {
      AuthUser user = this.plugin.getDatabase().findByUsername(player.getUsername());
      if (user == null) {
        source.sendMessage(this.plugin.getAuthConfig().getMessage("not-registered"));
        return;
      }

      if (needOld && !PasswordHasher.verify(args[0], user.getPasswordHash())) {
        source.sendMessage(this.plugin.getAuthConfig().getMessage("wrong-password"));
        return;
      }

      try {
        String newHash = PasswordHasher.hash(newPassword, cost);
        this.plugin.getDatabase().updatePassword(usernameLowercase, newHash);
        this.plugin.removePlayerFromCache(player.getUsername());
        source.sendMessage(this.plugin.getAuthConfig().getMessage("change-password-successful"));
      } catch (DatabaseException e) {
        this.plugin.getLogger().error("Failed to change password", e);
        source.sendMessage(this.plugin.getGlobalMessages().getMessage("database-error"));
      }
    });
  }

  private void changePlayerPasswordConsole(String[] args, CommandSource source) {
    if (args.length < 2) {
      source.sendMessage(this.plugin.getAuthConfig().getMessage("change-password-console-usage"));
      return;
    }

    String nickname = args[0];
    String newPassword = args[1];
    String lowercase = nickname.toLowerCase(Locale.ROOT);

    if (!PasswordValidator.validate(this.plugin, source, newPassword)) {
      return;
    }

    int cost = this.plugin.getAuthConfig().getBcryptCost();

    this.plugin.getDbExecutor().submit(() -> {
      AuthUser user = this.plugin.getDatabase().findByUsername(nickname);
      if (user == null) {
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-change-password-not-registered",
            new Object[]{nickname}));
        return;
      }

      try {
        String newHash = PasswordHasher.hash(newPassword, cost);
        this.plugin.getDatabase().updatePassword(lowercase, newHash);
        this.plugin.removePlayerFromCache(nickname);
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-change-password-successful",
            new Object[]{nickname}));
      } catch (DatabaseException e) {
        this.plugin.getLogger().error("Failed to change password from console", e);
        source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-change-password-not-successful",
            new Object[]{nickname}));
      }
    });
  }

  @Override
  public List<String> suggest(Invocation invocation) {
    // Console: suggest online player names for first arg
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
    return CommandPermissionState.parse(this.plugin.getConfig().getPermissionState("changepassword"))
        .hasPermission(invocation.source(), "limbopack.commands.changepassword");
  }
}
