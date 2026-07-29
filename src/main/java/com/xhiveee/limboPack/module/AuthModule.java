package com.xhiveee.limboPack.module;

import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.event.EventManager;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.scheduler.ScheduledTask;
import com.xhiveee.limboPack.LimboPack;
import com.xhiveee.limboPack.command.ChangePasswordCommand;
import com.xhiveee.limboPack.command.DestroySessionCommand;
import com.xhiveee.limboPack.command.ForceChangePasswordCommand;
import com.xhiveee.limboPack.command.ForceLoginCommand;
import com.xhiveee.limboPack.command.ForceRegisterCommand;
import com.xhiveee.limboPack.command.ForceUnregisterCommand;
import com.xhiveee.limboPack.command.RatelimitedCommand;
import com.xhiveee.limboPack.command.UnregisterCommand;
import com.xhiveee.limboPack.config.AuthConfig;
import com.xhiveee.limboPack.db.AuthUser;
import com.xhiveee.limboPack.db.DatabaseException;
import com.xhiveee.limboPack.event.AuthLoginEvent;
import com.xhiveee.limboPack.limbo.AuthSessionHandler;
import com.xhiveee.limboPack.listener.AuthListener;
import com.xhiveee.limboPack.security.UnsafePasswords;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import net.elytrium.limboapi.api.Limbo;
import net.elytrium.limboapi.api.chunk.VirtualWorld;
import net.elytrium.limboapi.api.command.LimboCommandMeta;
import net.elytrium.limboapi.api.player.LimboPlayer;

/**
 * The authentication module. Owns the auth limbo world, auth-specific commands,
 * the auth event listener, scheduled purge tasks, and the auth flow itself
 * (register / login / session validation).
 *
 * <p>Lifecycle is managed by {@link LimboPack#reload()} which calls
 * {@link #onEnable}/{@link #onDisable}/{@link #onReload} based on the
 * {@code modules.auth.enabled} config flag.</p>
 */
public class AuthModule implements Module {

  private static final String DEFAULT_NICKNAME_REGEX = "^[a-zA-Z0-9_]{3,16}$";

  private static final List<String> AUTH_COMMANDS = List.of(
      "changepassword", "unregister", "destroysession",
      "forcelogin", "forceregister", "forcechangepassword", "forceunregister"
  );

  private final LimboPack plugin;

  private AuthConfig authConfig;
  private UnsafePasswords unsafePasswords;
  private Limbo authServer;
  private Pattern nicknamePattern;

  private boolean commandsRegistered = false;
  private boolean listenerRegistered = false;

  private ScheduledTask purgeAuthCacheTask;
  private ScheduledTask purgeBruteforceCacheTask;
  private ScheduledTask purgeRateLimitTask;

  public AuthModule(LimboPack plugin) {
    this.plugin = plugin;
  }

  @Override
  public String getId() {
    return "auth";
  }

  @Override
  public void onEnable() throws Exception {
    File dataDir = this.plugin.getDataDirectory().toFile();

    // Load auth config
    this.authConfig = new AuthConfig(
        new File(dataDir, this.plugin.getConfig().getAuthConfigPath()),
        this.plugin.getResource("/modules/auth.yml"),
        this.plugin.getConfig()
    );

    // Load unsafe passwords list
    this.unsafePasswords = new UnsafePasswords();
    this.unsafePasswords.load(
        this.plugin.getDataDirectory().resolve(this.authConfig.getUnsafeFile()),
        this.plugin.getResource("/unsafe_passwords.txt")
    );

    this.nicknamePattern = compileNicknamePattern(this.authConfig.getAllowedNicknameRegex());

    buildLimbo();
    registerCommands();
    registerListener();
    schedulePurgeTasks();

    if (this.authConfig.isConfigOutdated()) {
      this.plugin.getLogger().warn(
          "auth.yml устарел (найдена версия {}, ожидается {}). "
              + "Удалите или переименуйте modules/auth.yml и перезагрузите плагин, "
              + "чтобы сгенерировать актуальный конфиг.",
          this.authConfig.getConfigVersion(),
          AuthConfig.EXPECTED_CONFIG_VERSION);
    }
  }

  @Override
  public void onDisable() {
    teardown();
  }

  @Override
  public void onReload() throws Exception {
    if (this.authConfig == null) {
      onEnable();
      return;
    }

    this.authConfig.reload();

    this.unsafePasswords.load(
        this.plugin.getDataDirectory().resolve(this.authConfig.getUnsafeFile()),
        this.plugin.getResource("/unsafe_passwords.txt")
    );

    this.nicknamePattern = compileNicknamePattern(this.authConfig.getAllowedNicknameRegex());

    // Rebuild limbo world (picks up new spawn/dimension/gamemode settings)
    buildLimbo();

    // Re-register listener (old one is unregistered first to avoid duplicates)
    unregisterListener();
    registerListener();

    // Reschedule purge tasks with potentially new intervals
    schedulePurgeTasks();

    if (this.authConfig.isConfigOutdated()) {
      this.plugin.getLogger().warn(
          "auth.yml устарел (найдена версия {}, ожидается {}). "
              + "Удалите или переименуйте modules/auth.yml и перезагрузите плагин, "
              + "чтобы сгенерировать актуальный конфиг.",
          this.authConfig.getConfigVersion(),
          AuthConfig.EXPECTED_CONFIG_VERSION);
    }
  }

  // --- Teardown ---

  private void teardown() {
    if (this.authServer != null) {
      // Kick players still in the auth limbo before disposing it.
      for (AuthSessionHandler handler : this.plugin.getAuthStateManager().getAuthenticatingPlayers().values()) {
        if (handler != null && handler.getProxyPlayer() != null) {
          handler.getProxyPlayer().disconnect(this.authConfig.getKickMessage("reload-kick"));
        }
      }
      this.plugin.getAuthStateManager().clearAll();
      this.authServer.dispose();
      this.authServer = null;
    }
    unregisterCommands();
    unregisterListener();
    cancelPurgeTasks();
    this.nicknamePattern = null;
  }

  // --- Limbo world ---

  private void buildLimbo() {
    if (this.authServer != null) {
      this.authServer.dispose();
      this.authServer = null;
    }

    VirtualWorld world = this.plugin.getFactory().createVirtualWorld(
        this.authConfig.getDimension(),
        this.authConfig.getSpawnX(),
        this.authConfig.getSpawnY(),
        this.authConfig.getSpawnZ(),
        this.authConfig.getSpawnYaw(),
        this.authConfig.getSpawnPitch()
    );

    Limbo limbo = this.plugin.getFactory().createLimbo(world)
        .setName("LimboPack")
        .setWorldTime(this.authConfig.getWorldTime())
        .setGameMode(this.authConfig.getGameMode());

    limbo.registerCommand(new LimboCommandMeta(filterCommands(this.authConfig.getRegisterCommands())));
    limbo.registerCommand(new LimboCommandMeta(filterCommands(this.authConfig.getLoginCommands())));

    this.authServer = limbo;
  }

  private List<String> filterCommands(List<String> commands) {
    return commands.stream()
        .map(c -> c.startsWith("/") ? c.substring(1) : c)
        .filter(c -> !c.isEmpty())
        .toList();
  }

  // --- Commands ---

  private void registerCommands() {
    if (this.commandsRegistered) {
      return;
    }
    CommandManager cm = this.plugin.getServer().getCommandManager();
    cm.register("changepassword", new ChangePasswordCommand(this.plugin), "changepass", "cp");
    cm.register("unregister", new UnregisterCommand(this.plugin), "unreg");
    cm.register("destroysession", new DestroySessionCommand(this.plugin), "logout");
    cm.register("forcelogin", new ForceLoginCommand(this.plugin), "fl");
    cm.register("forceregister", new ForceRegisterCommand(this.plugin), "fr");
    cm.register("forcechangepassword", new ForceChangePasswordCommand(this.plugin), "fcp", "forcechangepass");
    cm.register("forceunregister", new ForceUnregisterCommand(this.plugin), "funreg", "fu");
    this.commandsRegistered = true;
  }

  private void unregisterCommands() {
    if (!this.commandsRegistered) {
      return;
    }
    CommandManager cm = this.plugin.getServer().getCommandManager();
    AUTH_COMMANDS.forEach(cm::unregister);
    this.commandsRegistered = false;
  }

  // --- Listener ---

  private void registerListener() {
    EventManager em = this.plugin.getServer().getEventManager();
    em.register(this.plugin, new AuthListener(this.plugin));
    this.listenerRegistered = true;
  }

  private void unregisterListener() {
    if (this.listenerRegistered) {
      this.plugin.getServer().getEventManager().unregisterListeners(this.plugin);
      this.listenerRegistered = false;
    }
  }

  // --- Scheduled tasks ---

  private void cancelPurgeTasks() {
    if (this.purgeAuthCacheTask != null) {
      this.purgeAuthCacheTask.cancel();
      this.purgeAuthCacheTask = null;
    }
    if (this.purgeBruteforceCacheTask != null) {
      this.purgeBruteforceCacheTask.cancel();
      this.purgeBruteforceCacheTask = null;
    }
    if (this.purgeRateLimitTask != null) {
      this.purgeRateLimitTask.cancel();
      this.purgeRateLimitTask = null;
    }
  }

  private void schedulePurgeTasks() {
    cancelPurgeTasks();

    long authPurge = this.authConfig.getPurgeCacheMs();
    this.purgeAuthCacheTask = this.plugin.getServer().getScheduler()
        .buildTask(this.plugin, () -> this.plugin.getSessionManager().purgeAuthCache(authPurge))
        .delay(authPurge, TimeUnit.MILLISECONDS)
        .repeat(authPurge, TimeUnit.MILLISECONDS)
        .schedule();

    long bruteforcePurge = this.authConfig.getPurgeBruteforceCacheMs();
    this.purgeBruteforceCacheTask = this.plugin.getServer().getScheduler()
        .buildTask(this.plugin, () -> this.plugin.getSessionManager().purgeBruteforceCache(bruteforcePurge))
        .delay(bruteforcePurge, TimeUnit.MILLISECONDS)
        .repeat(bruteforcePurge, TimeUnit.MILLISECONDS)
        .schedule();

    long ratePurgeRaw = this.authConfig.getRateLimitMs() * 4;
    final long ratePurge = Math.max(ratePurgeRaw, 1000L);
    this.purgeRateLimitTask = this.plugin.getServer().getScheduler()
        .buildTask(this.plugin, () -> RatelimitedCommand.purgeRateLimit(ratePurge))
        .delay(ratePurge, TimeUnit.MILLISECONDS)
        .repeat(ratePurge, TimeUnit.MILLISECONDS)
        .schedule();
  }

  // --- Auth flow ---

  public void authPlayer(Player player) {
    // Admins with the bypass permission skip the auth limbo entirely.
    if (player.hasPermission("limbopack.auth.bypass")) {
      this.plugin.getAuthStateManager().markAuthenticated(player.getUniqueId());
      this.plugin.getSessionManager().cacheAuthUser(
          player.getUsername(), player.getRemoteAddress().getAddress());
      this.plugin.getFactory().passLoginLimbo(player);
      return;
    }

    String nickname = player.getUsername();
    String ip = player.getRemoteAddress().getAddress().getHostAddress();

    if (this.plugin.getSessionManager().isBlocked(player.getRemoteAddress().getAddress(),
        this.authConfig.getBlockDurationMs())) {
      player.disconnect(this.authConfig.getKickMessage("bruteforce-attempt-kick"));
      return;
    }

    if (!this.nicknamePattern.matcher(nickname).matches()) {
      player.disconnect(this.authConfig.getKickMessage("nickname-invalid-kick"));
      return;
    }

    // DB lookup is blocking — offload to the DB thread pool.
    this.plugin.getDbExecutor().submit(() -> {
      if (!player.isActive()) {
        return;
      }

      AuthUser user = this.plugin.getDatabase().findByUsername(nickname);

      if (user != null && this.plugin.getSessionManager().isSessionValid(user, ip,
          this.authConfig.getSessionDurationMs(), this.authConfig.isSessionEnabled())) {
        completeAuth(player, null, user);
        return;
      }

      if (user != null && !user.isRegistered()) {
        user = null;
      }

      if (user != null && !user.getNickname().equals(nickname)) {
        player.disconnect(this.authConfig.getKickMessage("wrong-nickname-case-kick",
            user.getNickname(), nickname));
        return;
      }

      if (!player.isActive()) {
        return;
      }

      AuthSessionHandler handler = new AuthSessionHandler(this.plugin, player, user);
      this.plugin.getAuthStateManager().addAuthenticatingPlayer(nickname, handler);
      this.authServer.spawnPlayer(player, handler);
    });
  }

  public void completeAuth(Player player, LimboPlayer limboPlayer, AuthUser user) {
    String ip = player.getRemoteAddress().getAddress().getHostAddress();
    long now = System.currentTimeMillis();

    try {
      this.plugin.getDatabase().updateLogin(user.getLowercaseNickname(), ip, now);
      this.plugin.getDatabase().updateSession(user.getLowercaseNickname(), ip, now);
    } catch (DatabaseException e) {
      this.plugin.getLogger().error("Failed to update auth data", e);
      player.disconnect(this.plugin.getGlobalMessages().getKickMessage("database-error-kick"));
      return;
    }

    this.plugin.getAuthStateManager().markAuthenticated(player.getUniqueId());
    this.plugin.getSessionManager().clearAttempts(player.getRemoteAddress().getAddress());
    this.plugin.getSessionManager().cacheAuthUser(player.getUsername(), player.getRemoteAddress().getAddress());
    this.plugin.getAuthStateManager().removeAuthenticatingPlayer(player.getUsername());

    // Notify other plugins that the player has logged in.
    this.plugin.getServer().getEventManager().fireAndForget(new AuthLoginEvent(player, user));

    if (limboPlayer != null) {
      limboPlayer.disconnect();
    } else {
      this.plugin.getFactory().passLoginLimbo(player);
    }
  }

  // --- Nickname validation ---

  public boolean isNicknameValid(String nickname) {
    return this.nicknamePattern != null && this.nicknamePattern.matcher(nickname).matches();
  }

  private static Pattern compileNicknamePattern(String regex) {
    try {
      return Pattern.compile(regex);
    } catch (java.util.regex.PatternSyntaxException e) {
      return Pattern.compile(DEFAULT_NICKNAME_REGEX);
    }
  }

  // --- Getters ---

  public AuthConfig getAuthConfig() {
    return this.authConfig;
  }

  public UnsafePasswords getUnsafePasswords() {
    return this.unsafePasswords;
  }
}
