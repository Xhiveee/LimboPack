package com.xhiveee.limboPack.security;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class UnsafePasswords {

  private final Set<String> passwords = ConcurrentHashMap.newKeySet();

  public void load(Path file, InputStream defaultResource) throws IOException {
    this.passwords.clear();

    if (!Files.exists(file)) {
      if (defaultResource == null) {
        return;
      }

      Path parent = file.getParent();
      if (parent != null) {
        Files.createDirectories(parent);
      }
      try (InputStream in = defaultResource) {
        Files.copy(in, file);
      }
    }

    try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      String line;
      while ((line = reader.readLine()) != null) {
        line = line.trim();
        if (!line.isEmpty()) {
          this.passwords.add(line.toLowerCase(Locale.ROOT));
        }
      }
    }
  }

  public boolean isUnsafe(String password) {
    return this.passwords.contains(password.toLowerCase(Locale.ROOT));
  }

  public Set<String> getPasswords() {
    return Collections.unmodifiableSet(this.passwords);
  }
}

