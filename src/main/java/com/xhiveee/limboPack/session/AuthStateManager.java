package com.xhiveee.limboPack.session;

import com.xhiveee.limboPack.limbo.AuthSessionHandler;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Holds the two core auth-state maps that used to live directly in {@code LimboPack}:
 * <ul>
 *   <li>{@code authenticated} — UUIDs of players who have completed auth this session.</li>
 *   <li>{@code authenticatingPlayers} — players currently inside the auth limbo,
 *       keyed by lowercase nickname.</li>
 * </ul>
 *
 * <p>Extracted as a standalone class so that {@code LimboPack} is no longer a
 * god-object and the state can be tested in isolation.</p>
 */
public class AuthStateManager {

  private final Set<UUID> authenticated = ConcurrentHashMap.newKeySet();
  private final Map<String, AuthSessionHandler> authenticatingPlayers = new ConcurrentHashMap<>();

  // --- Authenticated players ---

  public void markAuthenticated(UUID uuid) {
    this.authenticated.add(uuid);
  }

  public void removeAuthenticated(UUID uuid) {
    this.authenticated.remove(uuid);
  }

  public boolean isAuthenticated(UUID uuid) {
    return this.authenticated.contains(uuid);
  }

  public int getAuthenticatedCount() {
    return this.authenticated.size();
  }

  // --- Authenticating players (in limbo) ---

  public void addAuthenticatingPlayer(String username, AuthSessionHandler handler) {
    this.authenticatingPlayers.put(username.toLowerCase(Locale.ROOT), handler);
  }

  public void removeAuthenticatingPlayer(String username) {
    if (username != null) {
      this.authenticatingPlayers.remove(username.toLowerCase(Locale.ROOT));
    }
  }

  public AuthSessionHandler getAuthenticatingPlayer(String username) {
    return this.authenticatingPlayers.get(username.toLowerCase(Locale.ROOT));
  }

  public Map<String, AuthSessionHandler> getAuthenticatingPlayers() {
    return this.authenticatingPlayers;
  }

  public int getAuthenticatingCount() {
    return this.authenticatingPlayers.size();
  }

  public boolean isAuthenticating(String username) {
    return this.authenticatingPlayers.containsKey(username.toLowerCase(Locale.ROOT));
  }

  public void clearAll() {
    this.authenticated.clear();
    this.authenticatingPlayers.clear();
  }
}
