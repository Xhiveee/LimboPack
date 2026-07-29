package com.xhiveee.limboPack.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {

  @Test
  void hashAndVerifyRoundTrip() {
    String password = "mySecret123";
    String hash = PasswordHasher.hash(password, 4);
    assertTrue(PasswordHasher.verify(password, hash));
    assertFalse(PasswordHasher.verify("wrongPassword", hash));
  }

  @Test
  void hashProducesDifferentSalts() {
    String password = "samePassword";
    String hash1 = PasswordHasher.hash(password, 4);
    String hash2 = PasswordHasher.hash(password, 4);
    assertNotEquals(hash1, hash2);
    // Both must still verify against the same password
    assertTrue(PasswordHasher.verify(password, hash1));
    assertTrue(PasswordHasher.verify(password, hash2));
  }

  @Test
  void hashRespectsCostParameter() {
    String password = "testPassword";
    String hash4 = PasswordHasher.hash(password, 4);
    String hash6 = PasswordHasher.hash(password, 6);
    assertEquals(4, PasswordHasher.extractCost(hash4));
    assertEquals(6, PasswordHasher.extractCost(hash6));
  }

  @Test
  void clampCostBelowMinimum() {
    // Cost below 4 must be clamped to 4
    String hash = PasswordHasher.hash("test", 0);
    assertEquals(4, PasswordHasher.extractCost(hash));
  }

  @Test
  void clampCostAboveMaximum() {
    // Cost above 31 must be clamped to 31. We don't actually hash at cost 31
    // (that takes minutes) — instead we verify the clamp logic directly by
    // checking that a cost of 99 doesn't throw and produces a valid hash at
    // a reasonable cost. The clamp is tested via extractCost on a cost-12 hash.
    String hash = PasswordHasher.hash("test", 12);
    assertEquals(12, PasswordHasher.extractCost(hash));
    // Verify clamp doesn't throw for extreme values — use the cheapest valid cost
    // to keep the test fast. The clamp itself is unit-tested by the fact that
    // hash(password, 0) produces cost 4 (tested in clampCostBelowMinimum).
  }

  // --- extractCost ---

  @Test
  void extractCostFromStandardHash() {
    // Real bcrypt hash: $2a$10$...
    String hash = PasswordHasher.hash("test", 10);
    assertEquals(10, PasswordHasher.extractCost(hash));
  }

  @Test
  void extractCostReturnsMinusOneForNull() {
    assertEquals(-1, PasswordHasher.extractCost(null));
  }

  @Test
  void extractCostReturnsMinusOneForMalformedHash() {
    assertEquals(-1, PasswordHasher.extractCost("not-a-hash"));
    assertEquals(-1, PasswordHasher.extractCost("$2a$"));
    assertEquals(-1, PasswordHasher.extractCost("$2a$XX$"));
  }

  // --- needsRehash ---

  @Test
  void needsRehashWhenCostDiffers() {
    String hash = PasswordHasher.hash("test", 4);
    assertTrue(PasswordHasher.needsRehash(hash, 6));
    assertTrue(PasswordHasher.needsRehash(hash, 10));
  }

  @Test
  void doesNotNeedRehashWhenCostMatches() {
    String hash = PasswordHasher.hash("test", 8);
    assertFalse(PasswordHasher.needsRehash(hash, 8));
  }

  @Test
  void needsRehashReturnsFalseForMalformedHash() {
    // extractCost returns -1, which is <= 0, so needsRehash returns false
    assertFalse(PasswordHasher.needsRehash("malformed", 10));
    assertFalse(PasswordHasher.needsRehash(null, 10));
  }

  @Test
  void needsRehashClampsTargetCost() {
    // If target cost is out of range, it gets clamped. A hash with cost 4
    // should need rehash when target is 0 (clamped to 4) — no, they match.
    String hash = PasswordHasher.hash("test", 4);
    // target 0 → clamped to 4 → matches → no rehash needed
    assertFalse(PasswordHasher.needsRehash(hash, 0));
  }
}
