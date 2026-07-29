package com.xhiveee.limboPack.event;

import com.velocitypowered.api.proxy.Player;
import com.xhiveee.limboPack.db.AuthUser;

/**
 * Fired after a player successfully registers a new account.
 *
 * <p>This is a notification-only event — the registration has already been
 * written to the database and the player is about to be logged in.</p>
 */
public class AuthRegisterEvent {

  private final Player player;
  private final AuthUser user;

  public AuthRegisterEvent(Player player, AuthUser user) {
    this.player = player;
    this.user = user;
  }

  public Player getPlayer() {
    return this.player;
  }

  public AuthUser getUser() {
    return this.user;
  }
}
