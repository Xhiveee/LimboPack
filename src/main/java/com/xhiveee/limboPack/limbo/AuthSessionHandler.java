package com.xhiveee.limboPack.limbo;

import com.velocitypowered.api.proxy.Player;
import java.net.InetAddress;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import net.elytrium.limboapi.api.Limbo;
import net.elytrium.limboapi.api.LimboSessionHandler;
import net.elytrium.limboapi.api.player.LimboPlayer;
import net.kyori.adventure.title.Title;
import com.xhiveee.limboPack.LimboPack;
import com.xhiveee.limboPack.config.AuthConfig;
import com.xhiveee.limboPack.db.AuthUser;
import com.xhiveee.limboPack.db.DatabaseException;
import com.xhiveee.limboPack.event.AuthFailedEvent;
import com.xhiveee.limboPack.event.AuthRegisterEvent;
import com.xhiveee.limboPack.security.PasswordHasher;
import com.xhiveee.limboPack.security.PasswordValidator;

public class AuthSessionHandler implements LimboSessionHandler {

  // Tolerance for movement — only teleport if player moved beyond this distance
  private static final double MOVE_TOLERANCE = 0.5;

  // Substrings of incoming packet class names that should be blocked in the auth
  // limbo (inventory interactions, item use, block interactions, player actions).
  // LimboSessionHandler.onGeneric receives a raw Object (no typed API), so we
  // match by class name to stay version-agnostic across mcprotocollib releases.
  // "Container" already covers ContainerClick/ContainerClose; "UseItem" covers
  // UseItemOn, so those redundant checks are omitted.
  private static final java.util.Set<String> BLOCKED_PACKET_SUBSTRINGS = java.util.Set.of(
      "Container", "Inventory", "UseItem", "Interact", "PlayerAction"
  );

  private final LimboPack plugin;
  private final Player proxyPlayer;
  private AuthUser user;
  private LimboPlayer limboPlayer;
  private ScheduledFuture<?> xpTask;
  private int attemptsLeft;
  private long lastChatTime = 0;
  private volatile boolean authed = false;
  // Set in onDisconnect so async DB callbacks can bail out early instead of
  // sending packets to a player who already left the limbo.
  private volatile boolean disconnected = false;

  // Spawn position — player is teleported back here on movement
  private final double spawnX;
  private final double spawnY;
  private final double spawnZ;
  private final float spawnYaw;
  private final float spawnPitch;

  public AuthSessionHandler(LimboPack plugin, Player proxyPlayer, AuthUser user) {
    this.plugin = plugin;
    this.proxyPlayer = proxyPlayer;
    this.user = user;
    this.attemptsLeft = plugin.getAuthConfig().getLoginAttempts();

    AuthConfig config = plugin.getAuthConfig();
    this.spawnX = config.getSpawnX();
    this.spawnY = config.getSpawnY();
    this.spawnZ = config.getSpawnZ();
    this.spawnYaw = config.getSpawnYaw();
    this.spawnPitch = config.getSpawnPitch();
  }

  @Override
  public void onSpawn(Limbo server, LimboPlayer player) {
    this.limboPlayer = player;

    // Disable falling — player floats at spawn
    this.limboPlayer.disableFalling();

    // IP registration limit check (only for new registrations)
    if (this.user == null) {
      try {
        String ip = this.proxyPlayer.getRemoteAddress().getAddress().getHostAddress();
        int count = this.plugin.getDatabase().countByIp(ip);
        long validTime = this.plugin.getAuthConfig().getIpLimitValidTimeMs();
        if (validTime > 0) {
          this.plugin.getDatabase().clearOldIpRegistrations(ip, System.currentTimeMillis() - validTime);
          count = this.plugin.getDatabase().countByIp(ip);
        }
        if (count >= this.plugin.getAuthConfig().getIpLimitRegistrations()) {
          this.proxyPlayer.disconnect(this.plugin.getAuthConfig().getKickMessage("ip-limit-kick"));
          return;
        }
      } catch (DatabaseException e) {
        this.plugin.getLogger().error("Failed to check IP limit", e);
        this.proxyPlayer.disconnect(this.plugin.getGlobalMessages().getKickMessage("database-error-kick"));
        return;
      }
    } else {
      // Wrong nickname case check
      if (!this.proxyPlayer.getUsername().equals(this.user.getNickname())) {
        this.proxyPlayer.disconnect(this.plugin.getAuthConfig().getKickMessage("wrong-nickname-case-kick",
            this.user.getNickname(), this.proxyPlayer.getUsername()));
        return;
      }
      this.plugin.addAuthenticatingPlayer(this.proxyPlayer.getUsername(), this);
    }

    startAuthTimer();
    sendMessage(true);
  }

  private void startAuthTimer() {
    long authTimeMs = this.plugin.getAuthConfig().getAuthTimeMs();
    int totalSeconds = (int) (authTimeMs / 1000L);
    final long joinTime = System.currentTimeMillis();

    // Initial XP bar: full bar, level = total seconds
    sendExperience(1.0F, totalSeconds, 0);

    // XP timer — use LimboPlayer's scheduled executor (Netty event loop), same as LimboAuth
    // Initial delay 0, period 1 second — exactly like LimboAuth's bossbar timer
    this.xpTask = this.limboPlayer.getScheduledExecutor().scheduleWithFixedDelay(() -> {
      if (this.authed) {
        return;
      }

      long elapsed = System.currentTimeMillis() - joinTime;
      if (elapsed >= authTimeMs) {
        this.proxyPlayer.disconnect(this.plugin.getAuthConfig().getKickMessage("times-up"));
        return;
      }

      // Calculate seconds left using integer division — drops by 1 each second
      long remainingMs = authTimeMs - elapsed;
      int secondsLeft = (int) (remainingMs / 1000L);
      float progress = (float) remainingMs / (float) authTimeMs;

      sendExperience(Math.max(0.0F, Math.min(1.0F, progress)), secondsLeft, 0);
    }, 0, 1, TimeUnit.SECONDS);
  }

  private void sendExperience(float expBar, int level, int totalExp) {
    try {
      Object packet = this.plugin.getFactory().getPacketFactory()
          .createSetExperiencePacket(expBar, level, totalExp);
      this.limboPlayer.writePacketAndFlush(packet);
    } catch (Throwable t) {
      this.plugin.getLogger().warn("Failed to send experience packet", t);
    }
  }

  // --- Block movement (with tolerance to avoid rapid teleport glitches) ---
  @Override
  public void onMove(double posX, double posY, double posZ) {
    if (movedBeyondTolerance(posX, posY, posZ)) {
      teleportBack();
    }
  }

  @Override
  public void onMove(double posX, double posY, double posZ, float yaw, float pitch) {
    if (movedBeyondTolerance(posX, posY, posZ)) {
      teleportBack();
    }
  }

  // --- Do NOT block rotation ---
  // Allowing camera rotation prevents third-person view glitches caused by rapid teleporting.

  // --- Block inventory interactions ---
  @Override
  public void onGeneric(Object packet) {
    String className = packet.getClass().getSimpleName();
    for (String substring : BLOCKED_PACKET_SUBSTRINGS) {
      if (className.contains(substring)) {
        teleportBack();
        return;
      }
    }
  }

  private boolean movedBeyondTolerance(double posX, double posY, double posZ) {
    double dx = posX - this.spawnX;
    double dy = posY - this.spawnY;
    double dz = posZ - this.spawnZ;
    return (dx * dx + dy * dy + dz * dz) > MOVE_TOLERANCE * MOVE_TOLERANCE;
  }

  private void teleportBack() {
    if (this.limboPlayer != null) {
      this.limboPlayer.teleport(this.spawnX, this.spawnY, this.spawnZ, this.spawnYaw, this.spawnPitch);
    }
  }

  @Override
  public void onChat(String message) {
    if (message == null || message.isBlank()) {
      sendMessage(false);
      return;
    }

    // Rate limit
    long now = System.currentTimeMillis();
    if (this.lastChatTime != 0 && now - this.lastChatTime < this.plugin.getAuthConfig().getRateLimitMs()) {
      this.proxyPlayer.sendMessage(this.plugin.getGlobalMessages().getMessage("ratelimited"));
      return;
    }
    this.lastChatTime = now;

    String[] args = message.trim().split("\\s+");
    if (args.length == 0) {
      sendMessage(false);
      return;
    }

    String label = args[0];
    if (label.startsWith("/")) {
      label = label.substring(1);
    }

    if (this.plugin.getAuthConfig().isRegisterCommand(label)) {
      handleRegister(args);
    } else if (this.plugin.getAuthConfig().isLoginCommand(label)) {
      handleLogin(args);
    } else {
      sendMessage(false);
    }
  }

  @Override
  public void onDisconnect() {
    this.disconnected = true;
    if (this.xpTask != null) {
      this.xpTask.cancel(true);
    }
    this.plugin.removeAuthenticatingPlayer(this.proxyPlayer.getUsername());
  }

  private void sendMessage(boolean sendTitle) {
    if (this.user == null) {
      this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessage("register"));
      if (sendTitle) {
        // Title stays visible for the entire auth time — no resend needed
        long authTimeMs = this.plugin.getAuthConfig().getAuthTimeMs();
        int totalSeconds = (int) (authTimeMs / 1000L);
        int titleStayTicks = totalSeconds * 20;
        Title title = this.plugin.getAuthConfig().getTitleWithStay(
            "register-title", "register-subtitle", titleStayTicks, null, null);
        if (title != null) {
          this.proxyPlayer.showTitle(title);
        }
      }
    } else {
      this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessageArgs("login",
          new Object[]{this.attemptsLeft}));
      if (sendTitle) {
        long authTimeMs = this.plugin.getAuthConfig().getAuthTimeMs();
        int totalSeconds = (int) (authTimeMs / 1000L);
        int titleStayTicks = totalSeconds * 20;
        Title title = this.plugin.getAuthConfig().getTitleWithStay(
            "login-title", "login-subtitle", titleStayTicks,
            new Object[]{this.attemptsLeft}, new Object[]{this.attemptsLeft});
        if (title != null) {
          this.proxyPlayer.showTitle(title);
        }
      }
    }
  }

  private void handleRegister(String[] args) {
    if (this.user != null) {
      this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessage("already-registered"));
      return;
    }

    if (this.plugin.getAuthConfig().isDisableRegistrations()) {
      this.proxyPlayer.disconnect(this.plugin.getAuthConfig().getKickMessage("registrations-disabled-kick"));
      return;
    }

    boolean needRepeat = this.plugin.getAuthConfig().isRegisterNeedRepeat();
    int expectedArgs = needRepeat ? 3 : 2;
    if (args.length < expectedArgs) {
      this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessage("usage-register"));
      return;
    }

    String password = args[1];
    if (needRepeat) {
      String repeat = args[2];
      if (!password.equals(repeat)) {
        this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessage("register-different-passwords"));
        return;
      }
    }

    if (!PasswordValidator.validate(this.plugin, this.proxyPlayer, password)) {
      return;
    }

    // bcrypt hashing + DB writes are blocking / CPU-intensive — offload to the
    // dedicated DB thread pool so the Netty event loop stays responsive.
    final String ip = this.proxyPlayer.getRemoteAddress().getAddress().getHostAddress();
    final String username = this.proxyPlayer.getUsername();
    final String uuid = this.proxyPlayer.getUniqueId().toString();
    final int bcryptCost = this.plugin.getAuthConfig().getBcryptCost();

    this.plugin.getDbExecutor().submit(() -> {
      if (this.disconnected || this.authed) {
        return;
      }

      String hash = PasswordHasher.hash(password, bcryptCost);
      long now = System.currentTimeMillis();

      try {
        this.plugin.getDatabase().createUser(username, uuid, ip, hash, now);
      } catch (com.xhiveee.limboPack.db.UserAlreadyExistsException e) {
        if (!this.disconnected) {
          this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessage("already-registered"));
        }
        return;
      } catch (DatabaseException e) {
        this.plugin.getLogger().error("Failed to create user", e);
        this.proxyPlayer.disconnect(this.plugin.getAuthConfig().getKickMessage("database-error-kick"));
        return;
      }

      AuthUser created = this.plugin.getDatabase().findByUsername(username);
      if (created == null) {
        // Race condition / DB failure: the row we just inserted is not retrievable.
        this.plugin.getLogger().error("Failed to reload user after registration");
        this.proxyPlayer.disconnect(this.plugin.getGlobalMessages().getKickMessage("database-error-kick"));
        return;
      }

      if (this.disconnected) {
        return;
      }

      this.user = created;
      this.authed = true;
      if (this.xpTask != null) {
        this.xpTask.cancel(true);
      }

      // Clear auth title, show success title
      this.proxyPlayer.clearTitle();

      this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessage("register-successful"));
      Title title = this.plugin.getAuthConfig().getTitle("register-successful-title", "register-successful-subtitle");
      if (title != null) {
        this.proxyPlayer.showTitle(title);
      }

      // Notify other plugins that a new account has been registered.
      this.plugin.getServer().getEventManager().fireAndForget(new AuthRegisterEvent(this.proxyPlayer, created));

      this.plugin.completeAuth(this.proxyPlayer, this.limboPlayer, this.user);
    });
  }

  private void handleLogin(String[] args) {
    if (this.user == null) {
      this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessage("not-registered"));
      return;
    }

    if (args.length < 2) {
      this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessage("usage-login"));
      return;
    }

    String password = args[1];

    InetAddress address = this.proxyPlayer.getRemoteAddress().getAddress();
    long blockDuration = this.plugin.getAuthConfig().getBlockDurationMs();
    int maxAttempts = this.plugin.getAuthConfig().getBruteforceMaxAttempts();

    if (this.plugin.getSessionManager().isBlocked(address, blockDuration)) {
      this.proxyPlayer.disconnect(this.plugin.getAuthConfig().getKickMessage("bruteforce-attempt-kick"));
      return;
    }

    // bcrypt verify is CPU-intensive (by design) — offload to the DB thread pool
    // so a high-cost hash doesn't stall the Netty event loop.
    final String storedHash = this.user.getPasswordHash();
    final int bcryptCost = this.plugin.getAuthConfig().getBcryptCost();
    final String lowercaseNickname = this.user.getLowercaseNickname();

    this.plugin.getDbExecutor().submit(() -> {
      if (this.disconnected || this.authed) {
        return;
      }

      boolean verified = PasswordHasher.verify(password, storedHash);

      if (!verified) {
        this.plugin.getSessionManager().incrementBruteforce(address, maxAttempts, blockDuration);
        this.attemptsLeft--;

        // Disconnect if the IP got blocked by bruteforce protection OR if the
        // per-session attempt budget is exhausted. Note: incrementBruteforce
        // resets the counter when it triggers a block, so checking getBruteforceAttempts
        // here would miss the block — isBlocked is the reliable signal.
        if (this.disconnected) {
          return;
        }

        // Notify other plugins about the failed login attempt.
        this.plugin.getServer().getEventManager().fireAndForget(
            new AuthFailedEvent(this.proxyPlayer, address, this.attemptsLeft));

        if (this.plugin.getSessionManager().isBlocked(address, blockDuration)
            || this.attemptsLeft <= 0) {
          this.proxyPlayer.disconnect(this.plugin.getAuthConfig().getKickMessage("login-wrong-password-kick"));
        } else {
          this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessageArgs("login-wrong-password",
              new Object[]{this.attemptsLeft}));
        }
        return;
      }

      // Transparently upgrade the password hash if the stored cost is outdated.
      // This runs in the DB thread pool, so the blocking re-hash + DB write
      // don't stall the event loop.
      if (PasswordHasher.needsRehash(storedHash, bcryptCost)) {
        try {
          String newHash = PasswordHasher.hash(password, bcryptCost);
          this.plugin.getDatabase().updatePassword(lowercaseNickname, newHash);
        } catch (DatabaseException e) {
          this.plugin.getLogger().warn("Failed to re-hash password after login", e);
        }
      }

      if (this.disconnected) {
        return;
      }
      finishLogin();
    });
  }

  public void finishLogin() {
    if (this.authed) {
      return;
    }
    this.authed = true;
    if (this.xpTask != null) {
      this.xpTask.cancel(true);
    }

    // Clear auth title, show success title
    this.proxyPlayer.clearTitle();

    this.proxyPlayer.sendMessage(this.plugin.getAuthConfig().getMessage("login-successful"));
    Title title = this.plugin.getAuthConfig().getTitle("login-successful-title", "login-successful-subtitle");
    if (title != null) {
      this.proxyPlayer.showTitle(title);
    }

    this.plugin.getSessionManager().clearAttempts(this.proxyPlayer.getRemoteAddress().getAddress());
    this.plugin.completeAuth(this.proxyPlayer, this.limboPlayer, this.user);
  }

  public AuthUser getUser() {
    return this.user;
  }

  public Player getProxyPlayer() {
    return this.proxyPlayer;
  }
}
