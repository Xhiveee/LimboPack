package com.xhiveee.limboPack.event;

import com.velocitypowered.api.proxy.Player;
import java.net.InetAddress;

/**
 * Fired when a player fails to log in (wrong password).
 *
 * <p>This is a notification-only event. The bruteforce counter has already been
 * incremented and the player may have been kicked depending on the configured
 * limits.</p>
 */
public class AuthFailedEvent {

  private final Player player;
  private final InetAddress address;
  private final int attemptsLeft;

  public AuthFailedEvent(Player player, InetAddress address, int attemptsLeft) {
    this.player = player;
    this.address = address;
    this.attemptsLeft = attemptsLeft;
  }

  public Player getPlayer() {
    return this.player;
  }

  public InetAddress getAddress() {
    return this.address;
  }

  public int getAttemptsLeft() {
    return this.attemptsLeft;
  }
}
