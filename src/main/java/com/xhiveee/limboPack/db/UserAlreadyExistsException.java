package com.xhiveee.limboPack.db;

public class UserAlreadyExistsException extends DatabaseException {

  public UserAlreadyExistsException(String username) {
    super("User already exists: " + username);
  }

  public UserAlreadyExistsException(String username, Throwable cause) {
    super("User already exists: " + username, cause);
  }
}
