package com.xhiveee.limboPack.command;

import com.google.common.collect.ImmutableList;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import com.xhiveee.limboPack.LimboPack;
import com.xhiveee.limboPack.db.AuthUser;

public class LimboPackCommand implements SimpleCommand {

  private final LimboPack plugin;

  public LimboPackCommand(LimboPack plugin) {
    this.plugin = plugin;
  }

  @Override
  public List<String> suggest(Invocation invocation) {
    CommandSource source = invocation.source();
    String[] args = invocation.arguments();

    if (args.length == 0) {
      return Arrays.stream(Subcommand.values())
          .filter(cmd -> cmd.hasPermission(this.plugin, source))
          .map(Subcommand::getCommand)
          .collect(Collectors.toList());
    } else if (args.length == 1) {
      String arg = args[0];
      List<String> base = Arrays.stream(Subcommand.values())
          .filter(cmd -> cmd.hasPermission(this.plugin, source))
          .map(Subcommand::getCommand)
          .filter(str -> str.regionMatches(true, 0, arg, 0, arg.length()))
          .collect(Collectors.toList());
      // /limbopack who <nick> — suggest online player names for the first arg.
      if (!base.isEmpty()) {
        return base;
      }
      // Fall back to player name completion for subcommands that take a nick.
      return suggestPlayerNames(arg);
    } else if (args.length == 2 && args[0].equalsIgnoreCase("who")) {
      return suggestPlayerNames(args[1]);
    }
    return ImmutableList.of();
  }

  private List<String> suggestPlayerNames(String prefix) {
    String lower = prefix.toLowerCase(Locale.ROOT);
    return this.plugin.getServer().getAllPlayers().stream()
        .map(Player::getUsername)
        .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(lower))
        .collect(Collectors.toList());
  }

  @Override
  public void execute(Invocation invocation) {
    CommandSource source = invocation.source();
    String[] args = invocation.arguments();

    if (args.length > 0) {
      try {
        Subcommand subcommand = Subcommand.valueOf(args[0].toUpperCase(Locale.ROOT));
        if (!subcommand.hasPermission(this.plugin, source)) {
          showHelp(source);
          return;
        }
        subcommand.executor.execute(this, source, args);
        return;
      } catch (IllegalArgumentException e) {
        // fall through to help
      }
    }
    showHelp(source);
  }

  @Override
  public boolean hasPermission(Invocation invocation) {
    return CommandPermissionState.parse(this.plugin.getConfig().getPermissionState("help"))
        .hasPermission(invocation.source(), "limbopack.commands.help");
  }

  private void showHelp(CommandSource source) {
    source.sendMessage(this.plugin.getGlobalMessages().getMessage("help-header"));

    List<Subcommand> available = Arrays.stream(Subcommand.values())
        .filter(cmd -> cmd.hasPermission(this.plugin, source))
        .collect(Collectors.toList());

    if (!available.isEmpty()) {
      source.sendMessage(this.plugin.getGlobalMessages().getMessage("help-available"));
      available.forEach(cmd -> source.sendMessage(cmd.getMessageLine(this.plugin)));
    } else {
      source.sendMessage(this.plugin.getGlobalMessages().getMessage("help-no-available"));
    }
  }

  private void showInfo(CommandSource source) {
    if (this.plugin.getDatabase() == null) {
      source.sendMessage(this.plugin.getGlobalMessages().getMessageArgs("info-db-offline", new Object[0]));
      return;
    }
    // countAll() is a blocking DB call — offload to the DB thread pool.
    this.plugin.getDbExecutor().submit(() -> {
      int totalAccounts;
      try {
        totalAccounts = this.plugin.getDatabase().countAll();
      } catch (RuntimeException e) {
        this.plugin.getLogger().error("Failed to count accounts", e);
        source.sendMessage(this.plugin.getGlobalMessages().getMessage("database-error"));
        return;
      }
      source.sendMessage(this.plugin.getGlobalMessages().getMessageArgs("info-summary",
          new Object[]{
              totalAccounts,
              this.plugin.getOnlineCount(),
              this.plugin.getAuthenticatingCount(),
              this.plugin.getAuthenticatedCount()
          }));
    });
  }

  private void showWho(CommandSource source, String[] args) {
    if (args.length < 2) {
      source.sendMessage(this.plugin.getGlobalMessages().getMessage("who-usage"));
      return;
    }
    String nickname = args[1];
    if (this.plugin.getDatabase() == null) {
      source.sendMessage(this.plugin.getGlobalMessages().getMessage("database-error"));
      return;
    }
    // findByUsername is a blocking DB call — offload to the DB thread pool.
    this.plugin.getDbExecutor().submit(() -> {
      AuthUser user = this.plugin.getDatabase().findByUsername(nickname);
      if (user == null) {
        source.sendMessage(this.plugin.getGlobalMessages().getMessageArgs("who-not-found",
            new Object[]{nickname}));
        return;
      }
      boolean online = this.plugin.getServer().getPlayer(nickname).isPresent();
      boolean authed = online && this.plugin.getServer().getPlayer(nickname).get().getUniqueId() != null
          && this.plugin.isAuthenticated(this.plugin.getServer().getPlayer(nickname).get().getUniqueId());
      source.sendMessage(this.plugin.getGlobalMessages().getMessageArgs("who-summary",
          new Object[]{
              user.getNickname(),
              user.getUuid(),
              user.getRegIp() == null ? "" : user.getRegIp(),
              user.getLoginIp() == null ? "" : user.getLoginIp(),
              user.getRegDate(),
              user.getLoginDate(),
              online ? "yes" : "no",
              authed ? "yes" : "no"
          }));
    });
  }

  private enum Subcommand {
    RELOAD("Reload config.", "reload",
        (LimboPackCommand parent, CommandSource source, String[] args) -> {
          parent.plugin.reload();
          source.sendMessage(parent.plugin.getGlobalMessages().getMessage("reload"));
        }),
    INFO("Show plugin statistics.", "info",
        (LimboPackCommand parent, CommandSource source, String[] args) -> {
          parent.showInfo(source);
        }),
    WHO("Show player auth status.", "who",
        (LimboPackCommand parent, CommandSource source, String[] args) -> {
          parent.showWho(source, args);
        });

    private final String command;
    private final String description;
    private final String permissionKey;
    private final SubcommandExecutor executor;

    Subcommand(String description, String permissionKey, SubcommandExecutor executor) {
      this.command = this.name().toLowerCase(Locale.ROOT);
      this.description = description;
      this.permissionKey = permissionKey;
      this.executor = executor;
    }

    public boolean hasPermission(LimboPack plugin, CommandSource source) {
      return CommandPermissionState.parse(plugin.getConfig().getPermissionState(this.permissionKey))
          .hasPermission(source, "limbopack.admin." + this.command);
    }

    public net.kyori.adventure.text.Component getMessageLine(LimboPack plugin) {
      return plugin.getGlobalMessages().getMessage("help-" + this.command);
    }

    public String getCommand() {
      return this.command;
    }
  }

  private interface SubcommandExecutor {
    void execute(LimboPackCommand parent, CommandSource source, String[] args);
  }
}
