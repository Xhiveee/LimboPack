package com.xhiveee.limboPack.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import net.elytrium.limboapi.api.chunk.Dimension;
import net.elytrium.limboapi.api.player.GameMode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;
import com.xhiveee.limboPack.util.TimeUtil;

public class AuthConfig extends MessageConfig {

  private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(AuthConfig.class);

  // Default sane values used when config values fail validation.
  private static final int DEFAULT_BCRYPT_COST = 10;
  private static final int DEFAULT_MIN_PASSWORD = 4;
  private static final int DEFAULT_MAX_PASSWORD = 71;
  private static final int DEFAULT_LOGIN_ATTEMPTS = 3;
  private static final int DEFAULT_BRUTEFORCE_ATTEMPTS = 10;
  private static final long DEFAULT_AUTH_TIME_MS = 60_000L;

  /**
   * Текущая версия схемы конфига auth.yml, ожидаемая плагином.
   */
  public static final int EXPECTED_CONFIG_VERSION = 1;

  private Set<String> registerAliases;
  private Set<String> loginAliases;

  // Validated/cached values — rebuilt on reload() so getters are cheap and safe.
  private int bcryptCost = DEFAULT_BCRYPT_COST;
  private int minPasswordLength = DEFAULT_MIN_PASSWORD;
  private int maxPasswordLength = DEFAULT_MAX_PASSWORD;
  private int loginAttempts = DEFAULT_LOGIN_ATTEMPTS;
  private int bruteforceMaxAttempts = DEFAULT_BRUTEFORCE_ATTEMPTS;
  private long authTimeMs = DEFAULT_AUTH_TIME_MS;

  public AuthConfig(File file, InputStream defaultResource, MainConfig mainConfig) throws IOException {
    super(file, defaultResource, mainConfig);
    loadAliases();
    validateConfig();
  }

  @Override
  public void reload() throws IOException {
    super.reload();
    loadAliases();
    validateConfig();
  }

  private void loadAliases() {
    this.registerAliases = lowerSet(getStringList("commands.register"));
    this.loginAliases = lowerSet(getStringList("commands.login"));
  }

  /**
   * @return значение поля {@code config-version} из auth.yml, или 0 если поле
   *         отсутствует (старый конфиг, созданный до введения версионирования).
   */
  public int getConfigVersion() {
    return getInt("config-version", 0);
  }

  /**
   * @return {@code true} если версия конфига устарела или отсутствует.
   */
  public boolean isConfigOutdated() {
    return getConfigVersion() < EXPECTED_CONFIG_VERSION;
  }

  /**
   * Validates critical config values and caches safe defaults when the
   * configured value is out of range or nonsensical. Logs a WARNING for each
   * correction so admins can spot misconfigurations without the plugin
   * crashing on reload.
   */
  private void validateConfig() {
    // Bcrypt cost: 4..31. Higher than ~12 causes multi-second hashes and
    // effectively DoSes the auth flow.
    int rawCost = getInt("bcrypt-cost", DEFAULT_BCRYPT_COST);
    if (rawCost < 4 || rawCost > 12) {
      LOGGER.warn("bcrypt-cost={} is out of safe range [4..12], falling back to {}", rawCost, DEFAULT_BCRYPT_COST);
      this.bcryptCost = DEFAULT_BCRYPT_COST;
    } else {
      this.bcryptCost = rawCost;
    }

    // Password length: min <= max, both positive, max <= 71 (bcrypt limit).
    int rawMin = getInt("password.min-length", DEFAULT_MIN_PASSWORD);
    int rawMax = getInt("password.max-length", DEFAULT_MAX_PASSWORD);
    if (rawMin < 1) {
      LOGGER.warn("password.min-length={} must be >= 1, falling back to {}", rawMin, DEFAULT_MIN_PASSWORD);
      rawMin = DEFAULT_MIN_PASSWORD;
    }
    if (rawMax > 71) {
      LOGGER.warn("password.max-length={} exceeds bcrypt limit (71), clamping to 71", rawMax);
      rawMax = 71;
    }
    if (rawMin > rawMax) {
      LOGGER.warn("password.min-length={} > password.max-length={}, swapping to defaults", rawMin, rawMax);
      rawMin = DEFAULT_MIN_PASSWORD;
      rawMax = DEFAULT_MAX_PASSWORD;
    }
    this.minPasswordLength = rawMin;
    this.maxPasswordLength = rawMax;

    // Login attempts per session: must be >= 1, otherwise the player is
    // disconnected on the first typo with no chance to retry.
    int rawLoginAttempts = getInt("login-attempts", DEFAULT_LOGIN_ATTEMPTS);
    if (rawLoginAttempts < 1) {
      LOGGER.warn("login-attempts={} must be >= 1, falling back to {}", rawLoginAttempts, DEFAULT_LOGIN_ATTEMPTS);
      this.loginAttempts = DEFAULT_LOGIN_ATTEMPTS;
    } else {
      this.loginAttempts = rawLoginAttempts;
    }

    // Bruteforce threshold: must be >= 1, otherwise every IP is instantly blocked.
    int rawBruteforce = getInt("bruteforce.max-attempts", DEFAULT_BRUTEFORCE_ATTEMPTS);
    if (rawBruteforce < 1) {
      LOGGER.warn("bruteforce.max-attempts={} must be >= 1, falling back to {}", rawBruteforce, DEFAULT_BRUTEFORCE_ATTEMPTS);
      this.bruteforceMaxAttempts = DEFAULT_BRUTEFORCE_ATTEMPTS;
    } else {
      this.bruteforceMaxAttempts = rawBruteforce;
    }

    // Auth time: must be > 0, otherwise players are kicked immediately on join.
    long rawAuthTime = TimeUtil.parseDuration(getString("auth-time", "60s"), DEFAULT_AUTH_TIME_MS);
    if (rawAuthTime <= 0) {
      LOGGER.warn("auth-time resolved to {} ms, falling back to {} ms", rawAuthTime, DEFAULT_AUTH_TIME_MS);
      this.authTimeMs = DEFAULT_AUTH_TIME_MS;
    } else {
      this.authTimeMs = rawAuthTime;
    }
  }

  private Set<String> lowerSet(List<String> list) {
    return list.stream()
        .map(s -> s.toLowerCase(Locale.ROOT))
        .map(s -> s.startsWith("/") ? s.substring(1) : s)
        .collect(Collectors.toSet());
  }

  public boolean isRegisterCommand(String command) {
    return this.registerAliases.contains(command.toLowerCase(Locale.ROOT));
  }

  public boolean isLoginCommand(String command) {
    return this.loginAliases.contains(command.toLowerCase(Locale.ROOT));
  }

  public List<String> getRegisterCommands() {
    return getStringList("commands.register");
  }

  public List<String> getLoginCommands() {
    return getStringList("commands.login");
  }

  // --- Auth timing ---
  public long getAuthTimeMs() {
    return this.authTimeMs;
  }

  public int getLoginAttempts() {
    return this.loginAttempts;
  }

  public boolean isDisableRegistrations() {
    return getBoolean("disable-registrations", false);
  }

  // --- Titles ---
  public int getTitleFadeIn() {
    return getInt("title.fade-in", 10);
  }

  public int getTitleStay() {
    return getInt("title.stay", 70);
  }

  public int getTitleFadeOut() {
    return getInt("title.fade-out", 20);
  }

  // --- Password ---
  public int getMinPasswordLength() {
    return this.minPasswordLength;
  }

  public int getMaxPasswordLength() {
    return this.maxPasswordLength;
  }

  public boolean isUnsafeCheck() {
    return getBoolean("password.unsafe-check", true);
  }

  public String getUnsafeFile() {
    return getString("password.unsafe-file", "unsafe_passwords.txt");
  }

  public boolean isRegisterNeedRepeat() {
    return getBoolean("password.register-need-repeat", true);
  }

  public boolean isChangePasswordNeedOld() {
    return getBoolean("password.change-password-need-old", true);
  }

  // --- Bruteforce ---
  public int getBruteforceMaxAttempts() {
    return this.bruteforceMaxAttempts;
  }

  public long getBlockDurationMs() {
    return TimeUtil.parseDuration(getString("bruteforce.block-duration", "4h"));
  }

  // --- Session ---
  public boolean isSessionEnabled() {
    return getBoolean("session.enabled", true);
  }

  public long getSessionDurationMs() {
    return TimeUtil.parseDuration(getString("session.duration", "7d"));
  }

  // --- IP limit ---
  public int getIpLimitRegistrations() {
    return getInt("ip-limit.registrations", 3);
  }

  public long getIpLimitValidTimeMs() {
    return TimeUtil.parseDuration(getString("ip-limit.valid-time", "6h"));
  }

  // --- Rate limit (chat commands in limbo) ---
  public long getRateLimitMs() {
    return TimeUtil.parseDuration(getString("rate-limit", "5s"));
  }

  // --- Confirm keyword ---
  public String getConfirmKeyword() {
    return getString("confirm-keyword", "confirm");
  }

  // --- Cache purge ---
  public long getPurgeCacheMs() {
    return TimeUtil.parseDuration(getString("cache.purge-auth", "1h"));
  }

  public long getPurgeBruteforceCacheMs() {
    return TimeUtil.parseDuration(getString("cache.purge-bruteforce", "8h"));
  }

  // --- Bcrypt cost ---
  public int getBcryptCost() {
    return this.bcryptCost;
  }

  // --- Limbo world ---
  public Dimension getDimension() {
    try {
      return Dimension.valueOf(getString("limbo.dimension", "THE_END").toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      return Dimension.THE_END;
    }
  }

  public long getWorldTime() {
    return getLong("limbo.world-time", 1000L);
  }

  public GameMode getGameMode() {
    try {
      return GameMode.valueOf(getString("limbo.game-mode", "ADVENTURE").toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      return GameMode.ADVENTURE;
    }
  }

  public double getSpawnX() {
    Object value = get("limbo.spawn.x");
    return value instanceof Number ? ((Number) value).doubleValue() : 0.5;
  }

  public double getSpawnY() {
    Object value = get("limbo.spawn.y");
    return value instanceof Number ? ((Number) value).doubleValue() : 64.0;
  }

  public double getSpawnZ() {
    Object value = get("limbo.spawn.z");
    return value instanceof Number ? ((Number) value).doubleValue() : 0.5;
  }

  public float getSpawnYaw() {
    Object value = get("limbo.spawn.yaw");
    return value instanceof Number ? ((Number) value).floatValue() : 0.0F;
  }

  public float getSpawnPitch() {
    Object value = get("limbo.spawn.pitch");
    return value instanceof Number ? ((Number) value).floatValue() : 0.0F;
  }

  // --- Nicknames ---
  public String getAllowedNicknameRegex() {
    return getString("allowed-nickname-regex", "^[a-zA-Z0-9_]{3,16}$");
  }

  // --- Raw message string (palette applied, no prefix) ---
  public String getRaw(String key, Object... args) {
    String raw = getString("messages." + key, key);
    String processed = applyPalette(raw);
    if (args != null && args.length > 0) {
      processed = MessageFormat.format(processed, args);
    }
    return processed;
  }

  // --- Title (returns null if both title and subtitle are empty) ---
  public Title getTitle(String titleKey, String subtitleKey) {
    String titleRaw = getString("messages." + titleKey, "");
    String subtitleRaw = getString("messages." + subtitleKey, "");
    if ((titleRaw == null || titleRaw.isEmpty()) && (subtitleRaw == null || subtitleRaw.isEmpty())) {
      return null;
    }
    Component title = MiniMessage.miniMessage().deserialize(applyPalette(titleRaw));
    Component subtitle = MiniMessage.miniMessage().deserialize(applyPalette(subtitleRaw));
    Title.Times times = Title.Times.times(
        Ticks.duration(getTitleFadeIn()),
        Ticks.duration(getTitleStay()),
        Ticks.duration(getTitleFadeOut())
    );
    return Title.title(title, subtitle, times);
  }

  public Title getTitle(String titleKey, String subtitleKey, Object[] titleArgs, Object[] subtitleArgs) {
    String titleRaw = getString("messages." + titleKey, "");
    String subtitleRaw = getString("messages." + subtitleKey, "");
    if ((titleRaw == null || titleRaw.isEmpty()) && (subtitleRaw == null || subtitleRaw.isEmpty())) {
      return null;
    }
    String titleProcessed = applyPalette(titleRaw);
    String subtitleProcessed = applyPalette(subtitleRaw);
    if (titleArgs != null && titleArgs.length > 0) {
      titleProcessed = MessageFormat.format(titleProcessed, titleArgs);
    }
    if (subtitleArgs != null && subtitleArgs.length > 0) {
      subtitleProcessed = MessageFormat.format(subtitleProcessed, subtitleArgs);
    }
    Component title = MiniMessage.miniMessage().deserialize(titleProcessed);
    Component subtitle = MiniMessage.miniMessage().deserialize(subtitleProcessed);
    Title.Times times = Title.Times.times(
        Ticks.duration(getTitleFadeIn()),
        Ticks.duration(getTitleStay()),
        Ticks.duration(getTitleFadeOut())
    );
    return Title.title(title, subtitle, times);
  }

  // Title with custom stay duration (in ticks) — used for auth title that stays visible the whole time
  public Title getTitleWithStay(String titleKey, String subtitleKey, int stayTicks, Object[] titleArgs, Object[] subtitleArgs) {
    String titleRaw = getString("messages." + titleKey, "");
    String subtitleRaw = getString("messages." + subtitleKey, "");
    if ((titleRaw == null || titleRaw.isEmpty()) && (subtitleRaw == null || subtitleRaw.isEmpty())) {
      return null;
    }
    String titleProcessed = applyPalette(titleRaw);
    String subtitleProcessed = applyPalette(subtitleRaw);
    if (titleArgs != null && titleArgs.length > 0) {
      titleProcessed = MessageFormat.format(titleProcessed, titleArgs);
    }
    if (subtitleArgs != null && subtitleArgs.length > 0) {
      subtitleProcessed = MessageFormat.format(subtitleProcessed, subtitleArgs);
    }
    Component title = MiniMessage.miniMessage().deserialize(titleProcessed);
    Component subtitle = MiniMessage.miniMessage().deserialize(subtitleProcessed);
    Title.Times times = Title.Times.times(
        Ticks.duration(getTitleFadeIn()),
        Ticks.duration(stayTicks),
        Ticks.duration(getTitleFadeOut())
    );
    return Title.title(title, subtitle, times);
  }
}
