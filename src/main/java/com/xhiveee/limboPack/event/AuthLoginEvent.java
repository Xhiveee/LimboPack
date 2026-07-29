package com.xhiveee.limboPack.event;

import com.velocitypowered.api.proxy.Player;
import com.xhiveee.limboPack.db.AuthUser;
import java.util.Optional;

/**
 * Fired after a player successfully logs in (password verified, session updated).
 *
 * <p>This is a notification-only event — the login has already completed and
 * cannot be cancelled. To intercept the login <em>before</em> it finalises,
 * listen to {@code PreLoginEvent} from Velocity instead.</p>
 */
public class AuthLoginEvent {

  private final Player player;
  private final AuthUser user;

  public AuthLoginEvent(Player player, AuthUser user) {
    this.player = player;
    this.user = user;
  }

  public Player getPlayer() {
    return this.player;
  }

  public Optional<AuthUser> getUser() {
    return Optional.ofNullable(this.user);
  }
}
