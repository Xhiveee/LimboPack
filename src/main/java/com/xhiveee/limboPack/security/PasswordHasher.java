package com.xhiveee.limboPack.security;

import at.favre.lib.crypto.bcrypt.BCrypt;
import java.nio.charset.StandardCharsets;

public final class PasswordHasher {

  private static final BCrypt.Hasher HASHER = BCrypt.withDefaults();
  private static final BCrypt.Verifyer VERIFYER = BCrypt.verifyer();

  // Default cost used when no explicit cost is provided.
  public static final int DEFAULT_COST = 12;

  private PasswordHasher() {
  }

  public static String hash(String password) {
    return hash(password, DEFAULT_COST);
  }

  public static String hash(String password, int cost) {
    return HASHER.hashToString(clampCost(cost), password.toCharArray());
  }

  private static int clampCost(int cost) {
    // BCrypt cost must be between 4 and 31 (inclusive).
    if (cost < 4) {
      return 4;
    }
    if (cost > 31) {
      return 31;
    }
    return cost;
  }

  public static boolean verify(String password, String hash) {
    return VERIFYER.verify(
        password.getBytes(StandardCharsets.UTF_8),
        hash.getBytes(StandardCharsets.UTF_8)
    ).verified;
  }

  /**
   * Extracts the bcrypt cost from a modular crypt format hash ({@code $2a$XX$...}).
   *
   * @return the cost, or {@code -1} if the hash is malformed
   */
  public static int extractCost(String hash) {
    // Format: $2a$XX$... — cost is the two-digit number at positions 4..6.
    if (hash == null || hash.length() < 7) {
      return -1;
    }
    try {
      return Integer.parseInt(hash.substring(4, 6));
    } catch (NumberFormatException e) {
      return -1;
    }
  }

  /**
   * Checks whether a stored hash should be re-hashed with the current cost.
   * Called after a successful login so passwords hashed with an outdated cost
   * are transparently upgraded without forcing a password reset.
   */
  public static boolean needsRehash(String hash, int targetCost) {
    int currentCost = extractCost(hash);
    return currentCost > 0 && currentCost != clampCost(targetCost);
  }
}

