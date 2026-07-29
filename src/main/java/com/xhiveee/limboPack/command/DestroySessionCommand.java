package com.xhiveee.limboPack.command;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.xhiveee.limboPack.LimboPack;

public class DestroySessionCommand extends RatelimitedCommand {

  private final LimboPack plugin;

  public DestroySessionCommand(LimboPack plugin) {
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

    if (source instanceof Player player) {
      this.plugin.removePlayerFromCache(player.getUsername());
      this.plugin.removeAuthenticated(player.getUniqueId());
      source.sendMessage(this.plugin.getAuthConfig().getMessage("destroy-session-successful"));
    } else {
      String[] args = invocation.arguments();
      if (args.length != 1) {
        source.sendMessage(this.plugin.getAuthConfig().getMessage("destroy-session-console-usage"));
        return;
      }
      String nickname = args[0];
      this.plugin.removePlayerFromCache(nickname);
      this.plugin.getServer().getPlayer(nickname).ifPresent(player -> {
        this.plugin.removeAuthenticated(player.getUniqueId());
      });
      source.sendMessage(this.plugin.getAuthConfig().getMessageArgs("destroy-session-successful-other",
          new Object[]{nickname}));
    }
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
    return CommandPermissionState.parse(this.plugin.getConfig().getPermissionState("destroysession"))
        .hasPermission(invocation.source(), "limbopack.commands.destroysession");
  }
}
