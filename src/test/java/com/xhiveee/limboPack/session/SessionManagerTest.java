package com.xhiveee.limboPack.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.junit.jupiter.api.Test;

class SessionManagerTest {

  private static final int MAX_ATTEMPTS = 3;
  private static final long BLOCK_MS = 10_000L;

  private InetAddress addr(String s) throws UnknownHostException {
    return InetAddress.getByName(s);
  }

  @Test
  void isBlockedReturnsFalseForUnknownAddress() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    assertFalse(sm.isBlocked(addr("10.0.0.1"), BLOCK_MS));
  }

  @Test
  void incrementsUntilBlock() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    InetAddress a = addr("10.0.0.2");

    sm.incrementBruteforce(a, MAX_ATTEMPTS, BLOCK_MS);
    assertFalse(sm.isBlocked(a, BLOCK_MS));
    assertEquals(1, sm.getBruteforceAttempts(a));

    sm.incrementBruteforce(a, MAX_ATTEMPTS, BLOCK_MS);
    assertFalse(sm.isBlocked(a, BLOCK_MS));
    assertEquals(2, sm.getBruteforceAttempts(a));

    // Third attempt triggers the block and resets the counter to 0.
    sm.incrementBruteforce(a, MAX_ATTEMPTS, BLOCK_MS);
    assertTrue(sm.isBlocked(a, BLOCK_MS));
    assertEquals(0, sm.getBruteforceAttempts(a));
  }

  @Test
  void doesNotIncrementWhileBlocked() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    InetAddress a = addr("10.0.0.3");

    for (int i = 0; i < MAX_ATTEMPTS; i++) {
      sm.incrementBruteforce(a, MAX_ATTEMPTS, BLOCK_MS);
    }
    assertTrue(sm.isBlocked(a, BLOCK_MS));

    // Further increments while blocked must be no-ops.
    sm.incrementBruteforce(a, MAX_ATTEMPTS, BLOCK_MS);
    sm.incrementBruteforce(a, MAX_ATTEMPTS, BLOCK_MS);
    assertEquals(0, sm.getBruteforceAttempts(a));
    assertTrue(sm.isBlocked(a, BLOCK_MS));
  }

  @Test
  void clearAttemptsRemovesEntry() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    InetAddress a = addr("10.0.0.4");
    sm.incrementBruteforce(a, MAX_ATTEMPTS, BLOCK_MS);
    sm.clearAttempts(a);
    assertFalse(sm.isBlocked(a, BLOCK_MS));
    assertEquals(0, sm.getBruteforceAttempts(a));
  }

  @Test
  void isBlockedIsPureGetterDoesNotMutate() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    InetAddress a = addr("10.0.0.5");
    for (int i = 0; i < MAX_ATTEMPTS; i++) {
      sm.incrementBruteforce(a, MAX_ATTEMPTS, BLOCK_MS);
    }
    // Repeated reads must not change state.
    assertTrue(sm.isBlocked(a, BLOCK_MS));
    assertTrue(sm.isBlocked(a, BLOCK_MS));
    assertEquals(0, sm.getBruteforceAttempts(a));
  }

  @Test
  void authCacheRequiresAuthForUnknownUser() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    InetAddress a = addr("10.0.0.6");
    assertTrue(sm.needAuth("Player", a));
  }

  @Test
  void authCacheSkipsAuthForSameAddress() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    InetAddress a = addr("10.0.0.7");
    sm.cacheAuthUser("Player", a);
    assertFalse(sm.needAuth("Player", a));
    // Case-insensitive lookup.
    assertFalse(sm.needAuth("player", a));
  }

  @Test
  void authCacheRequiresAuthForDifferentAddress() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    sm.cacheAuthUser("Player", addr("10.0.0.8"));
    assertTrue(sm.needAuth("Player", addr("10.0.0.9")));
  }

  @Test
  void removeAuthUserFromCacheForcesReauth() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    InetAddress a = addr("10.0.0.10");
    sm.cacheAuthUser("Player", a);
    sm.removeAuthUserFromCache("Player");
    assertTrue(sm.needAuth("Player", a));
  }

  @Test
  void purgeBruteforceCacheReapsExpiredBlocks() throws UnknownHostException {
    SessionManager sm = new SessionManager();
    InetAddress a = addr("10.0.0.11");
    // Block with a 1 ms duration so it expires immediately.
    for (int i = 0; i < MAX_ATTEMPTS; i++) {
      sm.incrementBruteforce(a, MAX_ATTEMPTS, 1L);
    }
    assertTrue(sm.isBlocked(a, 1L));
    // Wait for the block to expire.
    try {
      Thread.sleep(20L);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    sm.purgeBruteforceCache(60_000L);
    assertFalse(sm.isBlocked(a, 1L));
  }

  @Test
  void concurrentIncrementsDoNotLoseCount() throws Exception {
    // Regression test for the race condition in incrementBruteforce:
    // before the synchronized fix, concurrent increments from the same IP
    // could lose counts, allowing an attacker to exceed maxAttempts.
    SessionManager sm = new SessionManager();
    InetAddress a = addr("10.0.0.12");

    // Use a high maxAttempts so no thread triggers a block — we want to verify
    // that every single increment is counted.
    int maxAttempts = 1000;
    int threadCount = 10;
    int incrementsPerThread = 100;

    Thread[] threads = new Thread[threadCount];
    for (int t = 0; t < threadCount; t++) {
      threads[t] = new Thread(() -> {
        for (int i = 0; i < incrementsPerThread; i++) {
          sm.incrementBruteforce(a, maxAttempts, BLOCK_MS);
        }
      });
      threads[t].start();
    }

    for (Thread thread : threads) {
      thread.join();
    }

    // Total increments = threadCount * incrementsPerThread = 1000.
    // With maxAttempts=1000, the 1000th increment triggers a block and resets
    // the counter to 0, so we expect 0 remaining attempts.
    // If any increments were lost, the counter would be > 0 (block not triggered)
    // or the block would have triggered prematurely.
    assertEquals(0, sm.getBruteforceAttempts(a),
        "Concurrent increments must not be lost — block should trigger exactly at maxAttempts");
    assertTrue(sm.isBlocked(a, BLOCK_MS));
  }
}
