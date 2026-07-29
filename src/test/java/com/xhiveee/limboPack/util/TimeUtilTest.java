package com.xhiveee.limboPack.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TimeUtilTest {

  @Test
  void parsesMilliseconds() {
    assertEquals(500L, TimeUtil.parseDuration("500ms"));
  }

  @Test
  void parsesSeconds() {
    assertEquals(5_000L, TimeUtil.parseDuration("5s"));
  }

  @Test
  void parsesMinutes() {
    assertEquals(2 * 60_000L, TimeUtil.parseDuration("2m"));
  }

  @Test
  void parsesHours() {
    assertEquals(3 * 3_600_000L, TimeUtil.parseDuration("3h"));
  }

  @Test
  void parsesDays() {
    assertEquals(7 * 86_400_000L, TimeUtil.parseDuration("7d"));
  }

  @Test
  void parsesWeeks() {
    assertEquals(2 * 604_800_000L, TimeUtil.parseDuration("2w"));
  }

  @Test
  void parsesBareNumberAsMillis() {
    assertEquals(123L, TimeUtil.parseDuration("123"));
  }

  @Test
  void parsesDecimalSeconds() {
    assertEquals(1_500L, TimeUtil.parseDuration("1.5s"));
  }

  @Test
  void returnsDefaultForNull() {
    assertEquals(0L, TimeUtil.parseDuration(null));
    assertEquals(99L, TimeUtil.parseDuration(null, 99L));
  }

  @Test
  void returnsDefaultForBlank() {
    assertEquals(0L, TimeUtil.parseDuration("   "));
    assertEquals(42L, TimeUtil.parseDuration("   ", 42L));
  }

  @Test
  void returnsDefaultForInvalidValue() {
    // Non-numeric input must not throw — it falls back to the default.
    assertEquals(0L, TimeUtil.parseDuration("abc"));
    assertEquals(7_000L, TimeUtil.parseDuration("nope", 7_000L));
  }

  @Test
  void returnsDefaultForInvalidNumberWithSuffix() {
    assertEquals(0L, TimeUtil.parseDuration("xxs"));
  }

  @Test
  void isCaseInsensitive() {
    assertEquals(5_000L, TimeUtil.parseDuration("5S"));
    assertEquals(5_000L, TimeUtil.parseDuration("  5s "));
  }
}
