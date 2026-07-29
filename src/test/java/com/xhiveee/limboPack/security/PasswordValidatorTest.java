package com.xhiveee.limboPack.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PasswordValidatorTest {

  @Test
  void acceptsPasswordWithinRange() {
    assertEquals(PasswordValidator.Result.OK,
        PasswordValidator.check("secret", 4, 71, false, null));
  }

  @Test
  void rejectsTooShort() {
    assertEquals(PasswordValidator.Result.TOO_SHORT,
        PasswordValidator.check("ab", 4, 71, false, null));
  }

  @Test
  void rejectsTooLong() {
    assertEquals(PasswordValidator.Result.TOO_LONG,
        PasswordValidator.check("a".repeat(72), 4, 71, false, null));
  }

  @Test
  void acceptsExactlyMinLength() {
    assertEquals(PasswordValidator.Result.OK,
        PasswordValidator.check("abcd", 4, 71, false, null));
  }

  @Test
  void acceptsExactlyMaxLength() {
    assertEquals(PasswordValidator.Result.OK,
        PasswordValidator.check("a".repeat(71), 4, 71, false, null));
  }

  @Test
  void rejectsUnsafePasswordWhenCheckEnabled(@TempDir Path tmp) throws IOException {
    Path file = tmp.resolve("unsafe.txt");
    Files.writeString(file, "password\n123456\n");
    UnsafePasswords unsafe = new UnsafePasswords();
    unsafe.load(file, null);

    assertEquals(PasswordValidator.Result.UNSAFE,
        PasswordValidator.check("password", 4, 71, true, unsafe));
  }

  @Test
  void allowsUnsafePasswordWhenCheckDisabled(@TempDir Path tmp) throws IOException {
    Path file = tmp.resolve("unsafe.txt");
    Files.writeString(file, "password\n");
    UnsafePasswords unsafe = new UnsafePasswords();
    unsafe.load(file, null);

    assertEquals(PasswordValidator.Result.OK,
        PasswordValidator.check("password", 4, 71, false, unsafe));
  }

  @Test
  void isCaseInsensitiveForUnsafeCheck(@TempDir Path tmp) throws IOException {
    Path file = tmp.resolve("unsafe.txt");
    Files.writeString(file, "password\n");
    UnsafePasswords unsafe = new UnsafePasswords();
    unsafe.load(file, null);

    assertEquals(PasswordValidator.Result.UNSAFE,
        PasswordValidator.check("PASSWORD", 4, 71, true, unsafe));
  }
}
