package com.xhiveee.limboPack.db;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import com.xhiveee.limboPack.config.MainConfig;

public interface Database {

  /**
   * Initializes the database connection pool and creates/migrates the schema.
   *
   * @throws DatabaseException if the connection cannot be established or the
   *                           schema cannot be created.
   */
  void init(Path dataFolder, MainConfig config) throws DatabaseException;

  void close();

  AuthUser findByUsername(String username);

  AuthUser findByUuid(String uuid);

  void createUser(String username, String uuid, String ip, String passwordHash, long regDate);

  void deleteUser(String lowercaseUsername);

  boolean userExists(String lowercaseUsername);

  int countByIp(String ip);

  void clearOldIpRegistrations(String ip, long olderThan);

  void updatePassword(String lowercaseUsername, String passwordHash);

  void updateSession(String lowercaseUsername, String ip, long issuedAt);

  void updateLogin(String lowercaseUsername, String ip, long loginDate);

  List<AuthUser> findAll();

  int countAll();
}
