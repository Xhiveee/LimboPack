package com.xhiveee.limboPack;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.PluginContainer;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.elytrium.limboapi.api.LimboFactory;
import net.elytrium.limboapi.api.player.LimboPlayer;
import org.slf4j.Logger;
import com.xhiveee.limboPack.command.LimboPackCommand;
import com.xhiveee.limboPack.config.AuthConfig;
import com.xhiveee.limboPack.config.GlobalMessagesConfig;
import com.xhiveee.limboPack.config.MainConfig;
import com.xhiveee.limboPack.db.AuthUser;
import com.xhiveee.limboPack.db.Database;
import com.xhiveee.limboPack.db.DatabaseException;
import com.xhiveee.limboPack.db.SqlDatabase;
import com.xhiveee.limboPack.limbo.AuthSessionHandler;
import com.xhiveee.limboPack.module.AuthModule;
import com.xhiveee.limboPack.session.AuthStateManager;
import com.xhiveee.limboPack.session.SessionManager;
import com.xhiveee.limboPack.util.ReadmeGenerator;

@Plugin(
    id = "limbopack",
    name = "LimboPack",
    version = BuildConstants.VERSION,
    description = "Velocity limbo authentication module for LimboPack.",
    authors = {"xhiveee"},
    dependencies = {
        @Dependency(id = "limboapi")
    }
)
public class LimboPack {

  private final ProxyServer server;
  private final Logger logger;
  private final Path dataDirectory;

  private LimboFactory factory;
  private MainConfig mainConfig;
  private GlobalMessagesConfig globalMessages;
  private Database database;
  private final SessionManager sessionManager = new SessionManager();
  private final AuthStateManager authStateManager = new AuthStateManager();

  // The auth module — owns authConfig, unsafePasswords, auth limbo, commands,
  // listener, purge tasks, and the auth flow itself.
  private AuthModule authModule;
  private boolean authEnabled = false;

  private boolean limbopackCommandRegistered = false;

  // Dedicated thread pool for blocking DB / CPU-intensive bcrypt operations.
  // These MUST NOT run on the Netty event loop (LimboPlayer.getScheduledExecutor),
  // otherwise a slow query or a high bcrypt cost lags packet processing for every
  // player on that connection. Bounded at 2 threads — auth operations are short
  // and rare, and we don't want an unbounded pool masking missing backpressure.
  private final ExecutorService dbExecutor = Executors.newFixedThreadPool(2, r -> {
    Thread t = new Thread(r, "LimboPack-DB-Worker");
    t.setDaemon(true);
    return t;
  });

  @Inject
  public LimboPack(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
    this.server = server;
    this.logger = logger;
    this.dataDirectory = dataDirectory;
  }

  @Subscribe
  public void onProxyInitialize(ProxyInitializeEvent event) {
    this.factory = (LimboFactory) this.server.getPluginManager().getPlugin("limboapi")
        .flatMap(PluginContainer::getInstance)
        .orElseThrow(() -> new IllegalStateException("LimboAPI not found"));
    this.reload();
  }

  @Subscribe
  public void onProxyShutdown(ProxyShutdownEvent event) {
    // Graceful teardown: disable the auth module, flush/stop worker threads, close DB pool.
    if (this.authEnabled && this.authModule != null) {
      this.authModule.onDisable();
    }
    this.dbExecutor.shutdown();
    try {
      if (!this.dbExecutor.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS)) {
        this.dbExecutor.shutdownNow();
      }
    } catch (InterruptedException e) {
      this.dbExecutor.shutdownNow();
      Thread.currentThread().interrupt();
    }
    if (this.database != null) {
      this.database.close();
      this.database = null;
    }
  }

  public void reload() {
    try {
      File dataDir = this.dataDirectory.toFile();
      if (!dataDir.exists()) {
        dataDir.mkdirs();
      }

      // --- Global config ---
      if (this.mainConfig == null) {
        this.mainConfig = new MainConfig(new File(dataDir, "config.yml"), getResource("/config.yml"));
      } else {
        this.mainConfig.reload();
      }

      // Warn if the config schema is outdated — the user should delete/rename
      // their old config so the plugin can write the fresh default with new keys.
      if (this.mainConfig.isConfigOutdated()) {
        this.logger.warn(
            "config.yml устарел (найдена версия {}, ожидается {}). "
                + "Удалите или переименуйте config.yml и перезагрузите плагин, "
                + "чтобы сгенерировать актуальный конфиг.",
            this.mainConfig.getConfigVersion(),
            MainConfig.EXPECTED_CONFIG_VERSION);
      }

      // --- Global messages ---
      if (this.globalMessages == null) {
        this.globalMessages = new GlobalMessagesConfig(
            new File(dataDir, "messages.yml"),
            getResource("/messages.yml"),
            this.mainConfig
        );
      } else {
        this.globalMessages.reload();
      }

      // --- Database (shared across modules) ---
      if (this.database != null) {
        this.database.close();
      }
      this.database = new SqlDatabase();
      // Silence HikariCP *before* creating the pool so its INFO logs never show up.
      silenceHikariLogs();
      try {
        this.database.init(this.dataDirectory, this.mainConfig);
        consoleInfo("console-db-connected");
      } catch (DatabaseException e) {
        this.database = null;
        consoleDbError(e.getMessage());
        return;
      }

      // --- Auth module ---
      boolean wantAuth = this.mainConfig.isAuthEnabled();

      if (!wantAuth && this.authEnabled) {
        // Module was enabled, now disabled — tear it down.
        this.authModule.onDisable();
        this.authEnabled = false;
      }

      if (wantAuth) {
        if (this.authModule == null) {
          // First enable — create and enable the module.
          this.authModule = new AuthModule(this);
          this.authModule.onEnable();
        } else {
          // Already enabled — reload config and refresh state.
          this.authModule.onReload();
        }
        this.authEnabled = true;
        consoleInfo("console-auth-enabled");
      } else {
        consoleInfo("console-auth-disabled");
      }

      // --- /limbopack admin command (always available) ---
      if (!this.limbopackCommandRegistered) {
        this.server.getCommandManager().register("limbopack", new LimboPackCommand(this));
        this.limbopackCommandRegistered = true;
      }

      // --- Refresh admin README ---
      try {
        ReadmeGenerator.generate(this.dataDirectory, this.mainConfig, this.authEnabled);
      } catch (Exception e) {
        this.logger.warn("Failed to generate README.md", e);
      }

      consoleInfo("console-reloaded");
    } catch (Exception e) {
      this.logger.error("Failed to reload LimboPack", e);
      throw new RuntimeException(e);
    }
  }

  // --- Auth flow (delegated to AuthModule) ---
  public void authPlayer(Player player) {
    if (this.authModule != null) {
      this.authModule.authPlayer(player);
    }
  }

  public void completeAuth(Player player, LimboPlayer limboPlayer, AuthUser user) {
    if (this.authModule != null) {
      this.authModule.completeAuth(player, limboPlayer, user);
    }
  }

  public void cacheAuthUser(Player player) {
    this.sessionManager.cacheAuthUser(player.getUsername(), player.getRemoteAddress().getAddress());
  }

  public void removePlayerFromCache(String username) {
    this.sessionManager.removeAuthUserFromCache(username);
  }

  public boolean needAuth(Player player) {
    return this.sessionManager.needAuth(player.getUsername(), player.getRemoteAddress().getAddress());
  }

  // --- Authenticating players (handlers) — delegated to AuthStateManager ---
  public void addAuthenticatingPlayer(String username, AuthSessionHandler handler) {
    this.authStateManager.addAuthenticatingPlayer(username, handler);
  }

  public void removeAuthenticatingPlayer(String username) {
    this.authStateManager.removeAuthenticatingPlayer(username);
  }

  public AuthSessionHandler getAuthenticatingPlayer(String username) {
    return this.authStateManager.getAuthenticatingPlayer(username);
  }

  public Map<String, AuthSessionHandler> getAuthenticatingPlayers() {
    return this.authStateManager.getAuthenticatingPlayers();
  }

  public void removeAuthenticating(String username) {
    this.authStateManager.removeAuthenticatingPlayer(username);
  }

  public boolean isAuthenticating(String username) {
    return this.authStateManager.isAuthenticating(username);
  }

  public void markAuthenticated(UUID uuid) {
    this.authStateManager.markAuthenticated(uuid);
  }

  public void removeAuthenticated(UUID uuid) {
    this.authStateManager.removeAuthenticated(uuid);
  }

  public boolean isAuthenticated(UUID uuid) {
    return this.authStateManager.isAuthenticated(uuid);
  }

  // --- Statistics for /limbopack info ---
  public int getAuthenticatedCount() {
    return this.authStateManager.getAuthenticatedCount();
  }

  public int getAuthenticatingCount() {
    return this.authStateManager.getAuthenticatingCount();
  }

  public int getOnlineCount() {
    return this.server.getPlayerCount();
  }

  public boolean isNicknameValid(String nickname) {
    return this.authModule != null && this.authModule.isNicknameValid(nickname);
  }

  // --- Console logging with palette/prefix (Component-based, colored) ---
  private void consoleInfo(String key) {
    this.server.getConsoleCommandSource().sendMessage(this.globalMessages.getMessage(key));
  }

  private void consoleDbError(String detail) {
    this.server.getConsoleCommandSource()
        .sendMessage(this.globalMessages.getMessageArgs("console-db-error", new Object[]{detail}));
  }

  /**
   * Suppresses HikariCP logs entirely (Start completed, Added connection, etc.).
   * After relocation the logger name is com.xhiveee.limboPack.lib.hikari.*.
   * We surface DB errors ourselves with meaningful messages, so Hikari logs are
   * reduced to ERROR only (kept for unexpected pool failures).
   * Uses reflection against Log4j2 Configurator.setLevel to avoid a compile-time
   * dependency on log4j-core (shipped by Velocity at runtime).
   */
  private void silenceHikariLogs() {
    String loggerName = "com.xhiveee.limboPack.lib.hikari";
    try {
      Class<?> levelClass = Class.forName("org.apache.logging.log4j.Level");
      Object errorLevel = levelClass.getField("ERROR").get(null);

      Class<?> configurator = Class.forName("org.apache.logging.log4j.core.config.Configurator");
      configurator.getMethod("setLevel", String.class, levelClass)
          .invoke(null, loggerName, errorLevel);
    } catch (Throwable t) {
      this.logger.debug("Could not silence HikariCP logs via Log4j2", t);
    }
  }

  // --- Resource access (needed by AuthModule) ---
  public InputStream getResource(String path) {
    return LimboPack.class.getResourceAsStream(path);
  }

  // --- Getters ---
  public ProxyServer getServer() {
    return this.server;
  }

  public Logger getLogger() {
    return this.logger;
  }

  public LimboFactory getFactory() {
    return this.factory;
  }

  public MainConfig getConfig() {
    return this.mainConfig;
  }

  public Path getDataDirectory() {
    return this.dataDirectory;
  }

  public GlobalMessagesConfig getGlobalMessages() {
    return this.globalMessages;
  }

  public AuthConfig getAuthConfig() {
    return this.authModule != null ? this.authModule.getAuthConfig() : null;
  }

  public Database getDatabase() {
    return this.database;
  }

  public SessionManager getSessionManager() {
    return this.sessionManager;
  }

  public AuthStateManager getAuthStateManager() {
    return this.authStateManager;
  }

  public com.xhiveee.limboPack.security.UnsafePasswords getUnsafePasswords() {
    return this.authModule != null ? this.authModule.getUnsafePasswords() : null;
  }

  /**
   * Bounded thread pool for blocking DB / CPU-intensive bcrypt operations.
   * Use this instead of running on the Netty event loop.
   */
  public ExecutorService getDbExecutor() {
    return this.dbExecutor;
  }

  public AuthModule getAuthModule() {
    return this.authModule;
  }

  public boolean isAuthEnabled() {
    return this.authEnabled;
  }
}
