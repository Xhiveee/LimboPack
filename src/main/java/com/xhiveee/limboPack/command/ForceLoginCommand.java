package com.xhiveee.limboPack.command;

import com.velocitypowered.api.command.CommandSource;
import java.util.ArrayList;
import java.util.List;
import com.xhiveee.limboPack.LimboPack;
import com.xhiveee.limboPack.limbo.AuthSessionHandler;
import com.xhiveee.limboPack.util.AuditLogger;

public class ForceLoginCommand extends RatelimitedCommand {

  private final LimboPack plugin;

  public ForceLoginCommand(LimboPack plugin) {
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
      source.sendMessage(this.plugin.getAuthConfig().getMessage("force-login-usage"));
      return;
    }

    String nickname = args[0];
    AuthSessionHandler handler = this.plugin.getAuthenticatingPlayer(nickname);
    if (handler == null) {
      source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-login-unknown-player",
          new Object[]{nickname}));
      return;
    }

    // finishLogin() calls completeAuth() which does blocking DB writes — offload
    // to the DB thread pool so the command thread (Velocity event loop) is not stalled.
    this.plugin.getDbExecutor().submit(handler::finishLogin);
    AuditLogger.log(this.plugin.getDataDirectory(), actorName(source), "force-login", nickname, "");
    source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("force-login-successful",
        new Object[]{nickname}));
  }

  @Override
  public boolean hasPermission(Invocation invocation) {
    return CommandPermissionState.parse(this.plugin.getConfig().getPermissionState("forcelogin"))
        .hasPermission(invocation.source(), "limbopack.admin.forcelogin");
  }

  @Override
  public List<String> suggest(Invocation invocation) {
    if (invocation.arguments().length > 1) {
      return super.suggest(invocation);
    }
    String prefix = invocation.arguments().length == 0 ? "" : invocation.arguments()[0].toLowerCase(java.util.Locale.ROOT);
    List<String> result = new ArrayList<>();
    for (String username : this.plugin.getAuthenticatingPlayers().keySet()) {
      if (username.startsWith(prefix)) {
        result.add(username);
      }
    }
    return result;
  }
}
