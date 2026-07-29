package com.xhiveee.limboPack.session;

import java.net.InetAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.xhiveee.limboPack.db.AuthUser;

public class SessionManager {

  private final Map<InetAddress, AttemptEntry> attempts = new ConcurrentHashMap<>();
  private final Map<String, CachedAuthUser> authCache = new ConcurrentHashMap<>();

  // --- Bruteforce ---
  public boolean isBlocked(InetAddress address, long blockDuration) {
    AttemptEntry entry = this.attempts.get(address);
    if (entry == null || entry.blockedUntil == 0) {
      return false;
    }
    // Pure check: do not mutate state here. Expired blocks are reaped by
    // incrementBruteforce / purgeBruteforceCache to keep this getter side-effect free.
    return System.currentTimeMillis() < entry.blockedUntil;
  }

  /**
   * Increments the failed-attempt counter for an address and blocks it once the
   * threshold is reached. No-op if the address is already blocked (the counter
   * is preserved until the block expires so callers can still read it).
   *
   * <p>Synchronized on the per-address {@link AttemptEntry} so concurrent
   * failed-login attempts from the same IP (e.g. multiple connections behind
   * NAT) cannot lose increments or double-trigger a block.</p>
   */
  public void incrementBruteforce(InetAddress address, int maxAttempts, long blockDuration) {
    AttemptEntry entry = this.attempts.computeIfAbsent(address, k -> new AttemptEntry());

    synchronized (entry) {
      // If a previous block has expired, reset the counter before counting anew.
      if (entry.blockedUntil != 0 && System.currentTimeMillis() >= entry.blockedUntil) {
        entry.blockedUntil = 0;
        entry.failedAttempts = 0;
      }

      if (entry.blockedUntil != 0) {
        // Already blocked — do not increment further.
        return;
      }

      entry.failedAttempts++;
      entry.lastAttemptTime = System.currentTimeMillis();

      if (entry.failedAttempts >= maxAttempts) {
        entry.blockedUntil = System.currentTimeMillis() + blockDuration;
        entry.failedAttempts = 0;
      }
    }
  }

  public void clearAttempts(InetAddress address) {
    this.attempts.remove(address);
  }

  public int getBruteforceAttempts(InetAddress address) {
    AttemptEntry entry = this.attempts.get(address);
    return entry == null ? 0 : entry.failedAttempts;
  }

  public void purgeBruteforceCache(long maxAge) {
    long now = System.currentTimeMillis();
    this.attempts.entrySet().removeIf(entry -> {
      AttemptEntry e = entry.getValue();
      // Reap expired blocks as well, not only idle entries.
      if (e.blockedUntil != 0) {
        return now >= e.blockedUntil;
      }
      return e.lastAttemptTime == 0 || now - e.lastAttemptTime > maxAge;
    });
  }

  // --- Auth cache (so reconnecting within session doesn't require re-auth) ---
  public void cacheAuthUser(String username, InetAddress address) {
    // Store the lowercase nickname only — nickname case is validated upstream
    // (LoginListener / authPlayer) and the cache key is already lowercase.
    this.authCache.put(username.toLowerCase(java.util.Locale.ROOT),
        new CachedAuthUser(System.currentTimeMillis(), address));
  }

  public void removeAuthUserFromCache(String username) {
    this.authCache.remove(username.toLowerCase(java.util.Locale.ROOT));
  }

  public boolean needAuth(String username, InetAddress address) {
    String lowercase = username.toLowerCase(java.util.Locale.ROOT);
    CachedAuthUser cached = this.authCache.get(lowercase);
    if (cached == null) {
      return true;
    }
    // Re-auth required if the connection comes from a different address.
    return !cached.address.equals(address);
  }

  public void purgeAuthCache(long maxAge) {
    long now = System.currentTimeMillis();
    this.authCache.entrySet().removeIf(entry -> now - entry.getValue().checkTime > maxAge);
  }

  // --- Session validity (DB-based session) ---
  public boolean isSessionValid(AuthUser user, String currentIp, long sessionDuration, boolean enabled) {
    if (!enabled || user == null) {
      return false;
    }

    long issued = user.getSessionIssuedAt();
    if (issued == 0) {
      return false;
    }

    if (System.currentTimeMillis() - issued > sessionDuration) {
      return false;
    }

    return currentIp.equals(user.getSessionIp());
  }

  private static class AttemptEntry {
    volatile int failedAttempts;
    volatile long blockedUntil;
    volatile long lastAttemptTime;
  }

  private static class CachedAuthUser {
    final long checkTime;
    final InetAddress address;

    CachedAuthUser(long checkTime, InetAddress address) {
      this.checkTime = checkTime;
      this.address = address;
    }
  }
}
