package com.xhiveee.limboPack.module;

/**
 * A LimboPack feature module. Modules are loaded/unloaded by the main plugin
 * class based on the {@code modules} section of {@code config.yml}.
 *
 * <p>Lifecycle:</p>
 * <ol>
 *   <li>{@link #onEnable()} — called when the module is first enabled or
 *       re-enabled after being disabled.</li>
 *   <li>{@link #onReload()} — called on every config reload while the module
 *       stays enabled. Used to refresh cached config values.</li>
 *   <li>{@link #onDisable()} — called when the module is disabled (either
 *       because the config turned it off or the proxy is shutting down).
 *       Must release all resources (limbo instances, listeners, commands,
 *       scheduled tasks).</li>
 * </ol>
 *
 * <p>Implementations MUST be idempotent: calling {@code onEnable} twice without
 * an intervening {@code onDisable} must not double-register listeners or
 * commands.</p>
 */
public interface Module {

  /**
   * @return the module identifier, matching the key under {@code modules:} in
   *         {@code config.yml} (e.g. {@code "auth"}).
   */
  String getId();

  /**
   * Enables the module: builds the limbo world, registers commands & listeners,
   * starts scheduled tasks.
   *
   * @throws Exception if the module cannot start (e.g. missing dependency);
   *                   the caller logs the error and leaves the module disabled.
   */
  void onEnable() throws Exception;

  /**
   * Disables the module: disposes the limbo, kicks players in auth flow,
   * unregisters commands & listeners, cancels scheduled tasks.
   */
  void onDisable();

  /**
   * Reloads the module's config and refreshes cached values. Called only while
   * the module is enabled.
   *
   * @throws Exception if the reload fails.
   */
  void onReload() throws Exception;
}
