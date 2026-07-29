package com.xhiveee.limboPack.command;

import com.velocitypowered.api.command.CommandSource;

public enum CommandPermissionState {
  FALSE,
  TRUE,
  PERMISSION;

  public boolean hasPermission(CommandSource source, String permission) {
    // Console always has access to all commands, regardless of state.
    if (!(source instanceof com.velocitypowered.api.proxy.Player)) {
      return true;
    }
    switch (this) {
      case FALSE:
        return false;
      case TRUE:
        return true;
      case PERMISSION:
      default:
        return source.hasPermission(permission);
    }
  }

  public static CommandPermissionState parse(String value) {
    if (value == null) {
      return PERMISSION;
    }
    try {
      return CommandPermissionState.valueOf(value.toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException e) {
      return PERMISSION;
    }
  }
}
