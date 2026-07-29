package com.xhiveee.limboPack.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TimeUtil {

  private static final Logger LOGGER = LoggerFactory.getLogger(TimeUtil.class);

  private TimeUtil() {
  }

  public static long parseDuration(String input) {
    return parseDuration(input, 0L);
  }

  /**
   * Парсит длительность вида {@code "5s"}, {@code "2h"}, {@code "1d"} и т.п.
   * При некорректном значении логирует предупреждение и возвращает {@code def}.
   */
  public static long parseDuration(String input, long def) {
    if (input == null || input.isBlank()) {
      return def;
    }

    String trimmed = input.trim().toLowerCase(java.util.Locale.ROOT);
    long multiplier;

    try {
      if (trimmed.endsWith("ms")) {
        multiplier = 1L;
        trimmed = trimmed.substring(0, trimmed.length() - 2);
      } else if (trimmed.endsWith("s")) {
        multiplier = 1000L;
        trimmed = trimmed.substring(0, trimmed.length() - 1);
      } else if (trimmed.endsWith("m")) {
        multiplier = 60L * 1000L;
        trimmed = trimmed.substring(0, trimmed.length() - 1);
      } else if (trimmed.endsWith("h")) {
        multiplier = 60L * 60L * 1000L;
        trimmed = trimmed.substring(0, trimmed.length() - 1);
      } else if (trimmed.endsWith("d")) {
        multiplier = 24L * 60L * 60L * 1000L;
        trimmed = trimmed.substring(0, trimmed.length() - 1);
      } else if (trimmed.endsWith("w")) {
        multiplier = 7L * 24L * 60L * 60L * 1000L;
        trimmed = trimmed.substring(0, trimmed.length() - 1);
      } else {
        return Long.parseLong(trimmed);
      }

      double value = Double.parseDouble(trimmed);
      return (long) (value * multiplier);
    } catch (NumberFormatException e) {
      LOGGER.warn("Invalid duration value '{}', falling back to default {}", input, def);
      return def;
    }
  }
}

