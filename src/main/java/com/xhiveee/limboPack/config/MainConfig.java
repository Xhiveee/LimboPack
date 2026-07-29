package com.xhiveee.limboPack.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

public class MainConfig extends BaseYamlConfig {

  // Cached uppercase database type — rebuilt on reload() so the per-database
  // getters don't re-parse the config on every call.
  private String databaseType;

  public static final int EXPECTED_CONFIG_VERSION = 1;

  public MainConfig(File file, InputStream defaultResource) throws IOException {
    super(file, defaultResource);
    this.databaseType = getString("database.type", "SQLITE").toUpperCase(Locale.ROOT);
  }

  @Override
  public void reload() throws IOException {
    super.reload();
    this.databaseType = getString("database.type", "SQLITE").toUpperCase(Locale.ROOT);
  }

  /**
   * @return значение поля {@code config-version} из файла, или 0 если поле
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

  // --- Global prefix (palette tags resolved by each module's palette) ---
  public String getPrefixRaw() {
    return getString("prefix", "{primary}LimboPack {neutral}»");
  }

  // --- Modules ---
  public boolean isAuthEnabled() {
    return getBoolean("modules.auth.enabled", true);
  }

  public String getAuthConfigPath() {
    return getString("modules.auth.config", "modules/auth.yml");
  }

  // --- Database ---
  public String getDatabaseType() {
    return this.databaseType;
  }

  public String getSqliteFile() {
    return getString("database.sqlite.file", "database.db");
  }

  private String dbPrefix() {
    return "database." + this.databaseType.toLowerCase(Locale.ROOT);
  }

  public String getDatabaseHost() {
    return getString(dbPrefix() + ".host", "localhost");
  }

  public int getDatabasePort() {
    return getInt(dbPrefix() + ".port", "MYSQL".equals(this.databaseType) ? 3306 : 5432);
  }

  public String getDatabaseName() {
    return getString(dbPrefix() + ".database", "LimboPack");
  }

  public String getDatabaseUser() {
    return getString(dbPrefix() + ".user", "root");
  }

  public String getDatabasePassword() {
    return getString(dbPrefix() + ".password", "password");
  }

  public String getDatabaseParameters() {
    return getString(dbPrefix() + ".parameters", "");
  }

  // --- Permissions ---
  public String getPermissionState(String key) {
    return getString("permissions." + key, "PERMISSION").toUpperCase(Locale.ROOT);
  }
}
