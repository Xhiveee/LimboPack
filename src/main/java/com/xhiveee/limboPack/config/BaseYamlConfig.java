package com.xhiveee.limboPack.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.yaml.snakeyaml.Yaml;

public class BaseYamlConfig {

  protected Map<String, Object> data = new HashMap<>();
  protected final File file;

  // Palette cache — rebuilt on reload() so applyPalette() doesn't re-scan the
  // config map on every message.
  private Map<String, String> paletteCache = Collections.emptyMap();
  private List<String> paletteKeysSorted = Collections.emptyList();

  public BaseYamlConfig(File file, InputStream defaultResource) throws IOException {
    this.file = file;
    copyDefault(defaultResource);
    reload();
  }

  private void copyDefault(InputStream resource) throws IOException {
    if (file.exists() || resource == null) {
      // Even if we don't copy, we must close the provided resource to avoid a leak.
      if (resource != null) {
        try {
          resource.close();
        } catch (IOException ignored) {
        }
      }
      return;
    }

    File parent = file.getParentFile();
    if (parent != null && !parent.exists()) {
      parent.mkdirs();
    }

    try (InputStream in = resource) {
      Files.copy(in, file.toPath());
    }
  }

  public void reload() throws IOException {
    try (InputStream in = Files.newInputStream(this.file.toPath())) {
      Object loaded = new Yaml().load(in);
      if (loaded instanceof Map) {
        this.data = (Map<String, Object>) loaded;
      } else {
        this.data = new HashMap<>();
      }
    }
    rebuildPaletteCache();
  }

  private void rebuildPaletteCache() {
    Map<String, Object> section = getSection("palette");
    if (section.isEmpty()) {
      this.paletteCache = Collections.emptyMap();
      this.paletteKeysSorted = Collections.emptyList();
      return;
    }

    Map<String, String> palette = new HashMap<>();
    for (Map.Entry<String, Object> entry : section.entrySet()) {
      palette.put(entry.getKey(), entry.getValue().toString());
    }
    this.paletteCache = palette;
    // Sort by descending key length so longer tags are replaced first
    // (e.g. {primary} before {p}) to avoid partial substitutions.
    this.paletteKeysSorted = palette.keySet().stream()
        .sorted(Comparator.comparingInt(String::length).reversed())
        .toList();
  }

  protected Object get(String path) {
    String[] parts = path.split("\\.");
    Object current = this.data;
    for (String part : parts) {
      if (!(current instanceof Map)) {
        return null;
      }
      current = ((Map<?, ?>) current).get(part);
    }
    return current;
  }

  public String getString(String path, String def) {
    Object value = get(path);
    return value != null ? value.toString() : def;
  }

  public int getInt(String path, int def) {
    Object value = get(path);
    return value instanceof Number ? ((Number) value).intValue() : def;
  }

  public long getLong(String path, long def) {
    Object value = get(path);
    return value instanceof Number ? ((Number) value).longValue() : def;
  }

  public boolean getBoolean(String path, boolean def) {
    Object value = get(path);
    return value instanceof Boolean ? (Boolean) value : def;
  }

  public Map<String, Object> getSection(String path) {
    Object value = get(path);
    if (value instanceof Map) {
      Map<String, Object> result = new HashMap<>();
      for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
        result.put(String.valueOf(entry.getKey()), entry.getValue());
      }
      return result;
    }
    return Collections.emptyMap();
  }

  public List<String> getStringList(String path) {
    Object value = get(path);
    if (value instanceof List) {
      List<?> list = (List<?>) value;
      return list.stream().map(String::valueOf).toList();
    }
    return Collections.emptyList();
  }

  protected Map<String, String> getPalette() {
    return this.paletteCache;
  }

  protected String applyPalette(String text) {
    if (this.paletteCache.isEmpty()) {
      return text;
    }

    String result = text;
    for (String key : this.paletteKeysSorted) {
      String color = this.paletteCache.get(key);
      String hex = color.startsWith("#") ? color : "#" + color;
      result = result.replace("{" + key + "}", "<" + hex + ">");
    }
    return result;
  }
}

