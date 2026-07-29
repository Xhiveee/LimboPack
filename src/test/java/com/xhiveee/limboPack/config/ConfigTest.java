package com.xhiveee.limboPack.config;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

public class ConfigTest {

  @TempDir
  Path tempDir;

  private File configFile;
  private File messagesFile;
  private File authConfigFile;

  @BeforeEach
  void setUp() throws Exception {
    configFile = tempDir.resolve("config.yml").toFile();
    messagesFile = tempDir.resolve("messages.yml").toFile();
    authConfigFile = tempDir.resolve("modules").resolve("auth.yml").toFile();
  }

  @Test
  void testMainConfigDefaultsAndCustoms() throws Exception {
    String yamlContent = """
        config-version: 1
        prefix: "{primary}TestPrefix {neutral}»"
        modules:
          auth:
            enabled: true
            config: "modules/auth.yml"
        database:
          type: MYSQL
          sqlite:
            file: "custom_db.db"
          mysql:
            host: "127.0.0.1"
            port: 3306
            database: "test_db"
            user: "test_user"
            password: "secret_pass"
            parameters: "?useSSL=false&serverTimezone=UTC"
          postgresql:
            host: "db.local"
            port: 5432
            database: "pg_db"
            user: "postgres_user"
            password: "pg_password"
            parameters: "?sslmode=require"
        permissions:
          changepassword: "PERMISSION"
          destroysession: "TRUE"
          unregister: "FALSE"
          forcechangepassword: "OP"
          forceregister: "PERMISSION"
          forcelogin: "PERMISSION"
          forceunregister: "PERMISSION"
          reload: "PERMISSION"
          info: "PERMISSION"
          who: "PERMISSION"
          help: "TRUE"
        """.stripIndent();

    Files.writeString(configFile.toPath(), yamlContent, StandardCharsets.UTF_8);

    MainConfig config = new MainConfig(configFile, null);

    assertEquals(1, config.getConfigVersion());
    assertFalse(config.isConfigOutdated());
    assertEquals("{primary}TestPrefix {neutral}»", config.getPrefixRaw());

    assertTrue(config.isAuthEnabled());
    assertEquals("modules/auth.yml", config.getAuthConfigPath());

    assertEquals("MYSQL", config.getDatabaseType());
    assertEquals("custom_db.db", config.getSqliteFile());
    assertEquals("127.0.0.1", config.getDatabaseHost());
    assertEquals(3306, config.getDatabasePort());
    assertEquals("test_db", config.getDatabaseName());
    assertEquals("test_user", config.getDatabaseUser());
    assertEquals("secret_pass", config.getDatabasePassword());
    assertEquals("?useSSL=false&serverTimezone=UTC", config.getDatabaseParameters());

    assertEquals("PERMISSION", config.getPermissionState("changepassword"));
    assertEquals("TRUE", config.getPermissionState("destroysession"));
    assertEquals("FALSE", config.getPermissionState("unregister"));
    assertEquals("OP", config.getPermissionState("forcechangepassword"));
    assertEquals("TRUE", config.getPermissionState("help"));
  }

  @Test
  void testAuthConfigParametersAndValidation() throws Exception {
    String mainYaml = """
        prefix: "{primary}LimboPack {neutral}»"
        """.stripIndent();
    Files.writeString(configFile.toPath(), mainYaml, StandardCharsets.UTF_8);
    MainConfig mainConfig = new MainConfig(configFile, null);

    String authYaml = """
        config-version: 1
        palette:
          primary: "#123456"
          secondary: "#654321"
          success: "#00FF00"
          error: "#FF0000"
        auth-time: "90s"
        login-attempts: 5
        disable-registrations: true
        title:
          fade-in: 15
          stay: 80
          fade-out: 25
        password:
          min-length: 6
          max-length: 50
          unsafe-check: false
          unsafe-file: "my_unsafe.txt"
          register-need-repeat: false
          change-password-need-old: false
        bruteforce:
          max-attempts: 10
          block-duration: "2h"
        session:
          enabled: false
          duration: "3d"
        ip-limit:
          registrations: 5
          valid-time: "12h"
        rate-limit: "10s"
        confirm-keyword: "yes"
        cache:
          purge-auth: "30m"
          purge-bruteforce: "4h"
        bcrypt-cost: 11
        limbo:
          dimension: "OVERWORLD"
          world-time: 6000
          game-mode: "SURVIVAL"
          spawn:
            x: 100.5
            y: 70.0
            z: -200.5
            yaw: 90.0
            pitch: 45.0
        commands:
          register: ["register", "reg"]
          login: ["login", "l"]
        allowed-nickname-regex: "^[a-zA-Z0-9_]{4,12}$"
        messages:
          login: "{primary}Hello {0}!"
          login-title: "{primary}Welcome"
          login-subtitle: "{secondary}Please login"
        """.stripIndent();

    Files.createDirectories(authConfigFile.getParentFile().toPath());
    Files.writeString(authConfigFile.toPath(), authYaml, StandardCharsets.UTF_8);

    AuthConfig authConfig = new AuthConfig(authConfigFile, null, mainConfig);

    assertEquals(1, authConfig.getConfigVersion());
    assertFalse(authConfig.isConfigOutdated());

    assertEquals(90_000L, authConfig.getAuthTimeMs());
    assertEquals(5, authConfig.getLoginAttempts());
    assertTrue(authConfig.isDisableRegistrations());

    assertEquals(15, authConfig.getTitleFadeIn());
    assertEquals(80, authConfig.getTitleStay());
    assertEquals(25, authConfig.getTitleFadeOut());

    assertEquals(6, authConfig.getMinPasswordLength());
    assertEquals(50, authConfig.getMaxPasswordLength());
    assertFalse(authConfig.isUnsafeCheck());
    assertEquals("my_unsafe.txt", authConfig.getUnsafeFile());
    assertFalse(authConfig.isRegisterNeedRepeat());
    assertFalse(authConfig.isChangePasswordNeedOld());

    assertEquals(10, authConfig.getBruteforceMaxAttempts());
    assertEquals(7200_000L, authConfig.getBlockDurationMs());

    assertFalse(authConfig.isSessionEnabled());
    assertEquals(259200_000L, authConfig.getSessionDurationMs());

    assertEquals(5, authConfig.getIpLimitRegistrations());
    assertEquals(43200_000L, authConfig.getIpLimitValidTimeMs());

    assertEquals(10_000L, authConfig.getRateLimitMs());
    assertEquals("yes", authConfig.getConfirmKeyword());

    assertEquals(1800_000L, authConfig.getPurgeCacheMs());
    assertEquals(14400_000L, authConfig.getPurgeBruteforceCacheMs());

    assertEquals(11, authConfig.getBcryptCost());

    assertEquals(6000L, authConfig.getWorldTime());
    assertEquals(100.5, authConfig.getSpawnX());
    assertEquals(70.0, authConfig.getSpawnY());
    assertEquals(-200.5, authConfig.getSpawnZ());
    assertEquals(90.0F, authConfig.getSpawnYaw());
    assertEquals(45.0F, authConfig.getSpawnPitch());

    assertTrue(authConfig.isRegisterCommand("register"));
    assertTrue(authConfig.isRegisterCommand("reg"));
    assertTrue(authConfig.isLoginCommand("login"));
    assertTrue(authConfig.isLoginCommand("l"));

    assertEquals("^[a-zA-Z0-9_]{4,12}$", authConfig.getAllowedNicknameRegex());
  }

  @Test
  void testAuthConfigInvalidValueFallback() throws Exception {
    String mainYaml = "prefix: 'test'";
    Files.writeString(configFile.toPath(), mainYaml, StandardCharsets.UTF_8);
    MainConfig mainConfig = new MainConfig(configFile, null);

    String invalidAuthYaml = """
        bcrypt-cost: 50
        password:
          min-length: 100
          max-length: 10
        login-attempts: 0
        bruteforce:
          max-attempts: -5
        auth-time: "-10s"
        """.stripIndent();

    Files.createDirectories(authConfigFile.getParentFile().toPath());
    Files.writeString(authConfigFile.toPath(), invalidAuthYaml, StandardCharsets.UTF_8);

    AuthConfig authConfig = new AuthConfig(authConfigFile, null, mainConfig);

    assertEquals(10, authConfig.getBcryptCost());
    assertEquals(4, authConfig.getMinPasswordLength());
    assertEquals(71, authConfig.getMaxPasswordLength());
    assertEquals(3, authConfig.getLoginAttempts());
    assertEquals(10, authConfig.getBruteforceMaxAttempts());
    assertEquals(60_000L, authConfig.getAuthTimeMs());
  }
}
