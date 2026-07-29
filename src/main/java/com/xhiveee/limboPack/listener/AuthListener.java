package com.xhiveee.limboPack.listener;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import net.elytrium.limboapi.api.event.LoginLimboRegisterEvent;
import com.xhiveee.limboPack.LimboPack;

public class AuthListener {

  private final LimboPack plugin;

  public AuthListener(LimboPack plugin) {
    this.plugin = plugin;
  }

  @Subscribe(order = PostOrder.LATE)
  public void onPreLogin(PreLoginEvent event) {
    if (!event.getResult().isAllowed()) {
      return;
    }

    String username = event.getUsername();
    InetAddress address = ((InetSocketAddress) event.getConnection().getRemoteAddress()).getAddress();

    // Already-online check
    ProxyServer server = this.plugin.getServer();
    for (Player player : server.getAllPlayers()) {
      if (player.getUsername().equalsIgnoreCase(username)) {
        event.setResult(PreLoginEvent.PreLoginComponentResult.denied(
            this.plugin.getAuthConfig().getKickMessage("already-online")
        ));
        return;
      }
    }

    // Nickname validation
    if (!this.plugin.isNicknameValid(username)) {
      event.setResult(PreLoginEvent.PreLoginComponentResult.denied(
          this.plugin.getAuthConfig().getKickMessage("nickname-invalid-kick")
      ));
      return;
    }

    // Bruteforce block
    if (this.plugin.getSessionManager().isBlocked(address, this.plugin.getAuthConfig().getBlockDurationMs())) {
      event.setResult(PreLoginEvent.PreLoginComponentResult.denied(
          this.plugin.getAuthConfig().getKickMessage("bruteforce-attempt-kick")
      ));
      return;
    }
  }

  // Strip skins (textures) from game profile to save resources
  // NOTE: Skin stripping was removed — it broke skins for all players (including
  // authenticated ones with a valid session). GameProfileRequestEvent fires before
  // the auth cache is populated, so we cannot reliably tell who needs auth here.

  @Subscribe
  public void onLoginLimboRegister(LoginLimboRegisterEvent event) {
    Player player = event.getPlayer();
    // Admins with the bypass permission skip the auth limbo entirely.
    if (player.hasPermission("limbopack.auth.bypass")) {
      return;
    }
    if (this.plugin.needAuth(player)) {
      event.addOnJoinCallback(() -> this.plugin.authPlayer(player));
    }
  }

  @Subscribe
  public void onDisconnect(DisconnectEvent event) {
    Player player = event.getPlayer();
    this.plugin.removeAuthenticated(player.getUniqueId());
    this.plugin.removeAuthenticatingPlayer(player.getUsername());
  }
}
