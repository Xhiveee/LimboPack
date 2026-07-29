package com.xhiveee.limboPack.security;

import com.velocitypowered.api.command.CommandSource;
import com.xhiveee.limboPack.LimboPack;
import com.xhiveee.limboPack.config.AuthConfig;

/**
 * Единая валидация пароля для всех команд и обработчиков модуля аутентификации.
 * Проверяет длину (min/max), наличие в списке небезопасных паролей и возвращает
 * результат вместе с сообщением об ошибке, чтобы вызывающий код мог его показать.
 */
public final class PasswordValidator {

  /** Результат проверки без побочных эффектов — удобен для тестов. */
  public enum Result {
    OK,
    TOO_SHORT,
    TOO_LONG,
    UNSAFE
  }

  private PasswordValidator() {
  }

  /**
   * Чистая проверка пароля без отправки сообщений. Используется как в
   * {@link #validate}, так и в тестах.
   */
  public static Result check(String password, int min, int max,
      boolean unsafeCheck, UnsafePasswords unsafePasswords) {
    if (password.length() < min) {
      return Result.TOO_SHORT;
    }
    if (password.length() > max) {
      return Result.TOO_LONG;
    }
    if (unsafeCheck && unsafePasswords != null && unsafePasswords.isUnsafe(password)) {
      return Result.UNSAFE;
    }
    return Result.OK;
  }

  /**
   * Проверяет пароль по настройкам auth-модуля.
   *
   * @return {@code true}, если пароль прошёл все проверки; иначе {@code false},
   *         и источник получает соответствующее сообщение.
   */
  public static boolean validate(LimboPack plugin, CommandSource source, String password) {
    AuthConfig config = plugin.getAuthConfig();
    Result result = check(password,
        config.getMinPasswordLength(),
        config.getMaxPasswordLength(),
        config.isUnsafeCheck(),
        plugin.getUnsafePasswords());

    switch (result) {
      case TOO_SHORT -> source.sendMessage(config.getMessage("register-password-too-short"));
      case TOO_LONG -> source.sendMessage(config.getMessage("register-password-too-long"));
      case UNSAFE -> source.sendMessage(config.getMessage("register-password-unsafe"));
      case OK -> {
        return true;
      }
    }
    return false;
  }
}
