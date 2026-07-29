package com.xhiveee.limboPack.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import com.xhiveee.limboPack.config.MainConfig;

public class SqlDatabase implements Database {

  private static final String TABLE = "LimboPack_users";

  private DataSource dataSource;

  @Override
  public void init(Path dataFolder, MainConfig config) throws DatabaseException {
    String type = config.getDatabaseType();
    HikariConfig hikari = new HikariConfig();

    switch (type) {
      case "MYSQL": {
        String url = "jdbc:mysql://" + config.getDatabaseHost() + ":" + config.getDatabasePort()
            + "/" + config.getDatabaseName() + config.getDatabaseParameters();
        hikari.setDriverClassName("com.mysql.cj.jdbc.Driver");
        hikari.setJdbcUrl(url);
        hikari.setUsername(config.getDatabaseUser());
        hikari.setPassword(config.getDatabasePassword());
        break;
      }
      case "POSTGRESQL": {
        String url = "jdbc:postgresql://" + config.getDatabaseHost() + ":" + config.getDatabasePort()
            + "/" + config.getDatabaseName() + config.getDatabaseParameters();
        hikari.setDriverClassName("org.postgresql.Driver");
        hikari.setJdbcUrl(url);
        hikari.setUsername(config.getDatabaseUser());
        hikari.setPassword(config.getDatabasePassword());
        break;
      }
      default: {
        Path dbFile = dataFolder.resolve(config.getSqliteFile()).toAbsolutePath();
        hikari.setDriverClassName("org.sqlite.JDBC");
        hikari.setJdbcUrl("jdbc:sqlite:" + dbFile);
        hikari.setMaximumPoolSize(1);
        break;
      }
    }

    hikari.setPoolName("LimboPack-Pool");
    // Validate connection immediately — Hikari will throw on creation if the
    // credentials/host are wrong, so we can surface a meaningful error.
    hikari.setInitializationFailTimeout(1);

    try {
      this.dataSource = new HikariDataSource(hikari);
      // Explicit test query to catch auth/connection issues uniformly across drivers.
      try (Connection connection = this.dataSource.getConnection();
          Statement statement = connection.createStatement()) {
        statement.execute("SELECT 1");
      }
    } catch (SQLException e) {
      if (this.dataSource instanceof HikariDataSource) {
        ((HikariDataSource) this.dataSource).close();
        this.dataSource = null;
      }
      throw classify(type, config, e);
    }

    try {
      createTable();
      migrateTable();
    } catch (SQLException e) {
      throw new DatabaseException("Failed to create/migrate database schema", e);
    }
  }

  /**
   * Maps a raw SQLException to a {@link DatabaseException} with a human-readable
   * message describing the most common failure modes (wrong password, access
   * denied, host unreachable, unknown database). Falls back to the driver's
   * message otherwise.
   */
  private static DatabaseException classify(String type, MainConfig config, SQLException e) {
    String sqlState = e.getSQLState() == null ? "" : e.getSQLState();
    int errorCode = e.getErrorCode();
    String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);

    // Access denied / wrong password
    // MySQL: SQLState 28000 / 42000, code 1045; PostgreSQL: SQLState 28P01 / 28000
    if ("28000".equals(sqlState) || "28P01".equals(sqlState) || errorCode == 1045
        || msg.contains("access denied") || msg.contains("password")
        || msg.contains("authentication failed")) {
      return new DatabaseException(
          "Доступ к БД закрыт: неверный логин или пароль ("
              + config.getDatabaseUser() + "@" + config.getDatabaseHost() + ")", e);
    }

    // Unknown database (MySQL: 1049, PostgreSQL: 3D000)
    if (errorCode == 1049 || "3D000".equals(sqlState)
        || msg.contains("unknown database") || msg.contains("database") && msg.contains("does not exist")) {
      return new DatabaseException(
          "База данных не существует: " + config.getDatabaseName()
              + " (создайте её перед запуском плагина)", e);
    }

    // Connection refused / host unreachable (MySQL: 08S01, PostgreSQL: 08001 / 08006)
    if ("08001".equals(sqlState) || "08006".equals(sqlState) || "08S01".equals(sqlState)
        || errorCode == 0 && msg.contains("connection")
        || msg.contains("connection refused") || msg.contains("communications link failure")
        || msg.contains("no route to host") || msg.contains("timeout")) {
      return new DatabaseException(
          "Не удалось подключиться к " + type + " по адресу "
              + config.getDatabaseHost() + ":" + config.getDatabasePort()
              + " — хост недоступен или БД не запущена", e);
    }

    // Generic fallback — keep the driver message so admins can diagnose.
    return new DatabaseException(
        "Ошибка подключения к " + type + ": " + e.getMessage(), e);
  }

  private void createTable() throws SQLException {
    String sql = "CREATE TABLE IF NOT EXISTS " + TABLE + " ("
        + "lowercase_nickname VARCHAR(32) PRIMARY KEY, "
        + "nickname VARCHAR(32) NOT NULL, "
        + "uuid VARCHAR(36) NOT NULL, "
        + "password_hash VARCHAR(255) NOT NULL, "
        + "reg_ip VARCHAR(64), "
        + "login_ip VARCHAR(64), "
        + "session_ip VARCHAR(64), "
        + "session_issued_at BIGINT, "
        + "reg_date BIGINT, "
        + "login_date BIGINT)";

    try (Connection connection = this.dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private void migrateTable() throws SQLException {
    // Only login_ip is part of the historical migration; newer installs already
    // include it in CREATE TABLE. Keep the column type consistent with the schema
    // (VARCHAR(64)), not the previously migrated VARCHAR(255).
    String[] columns = {"login_ip"};
    for (String column : columns) {
      if (columnExists(column)) {
        continue;
      }
      try (Connection connection = this.dataSource.getConnection();
          Statement statement = connection.createStatement()) {
        statement.execute("ALTER TABLE " + TABLE + " ADD COLUMN " + column + " VARCHAR(64)");
      }
    }
  }

  private boolean columnExists(String columnName) throws SQLException {
    try (Connection connection = this.dataSource.getConnection()) {
      java.sql.DatabaseMetaData metaData = connection.getMetaData();
      String productName = metaData.getDatabaseProductName();
      // SQLite's JDBC driver is case-sensitive on table name in getColumns and
      // ignores the catalog/schema filters, so fall back to PRAGMA table_info
      // which is the reliable way to inspect columns there.
      if ("SQLite".equalsIgnoreCase(productName)) {
        try (Statement st = connection.createStatement();
            ResultSet rs = st.executeQuery("PRAGMA table_info(" + TABLE + ")")) {
          while (rs.next()) {
            if (columnName.equalsIgnoreCase(rs.getString("name"))) {
              return true;
            }
          }
          return false;
        }
      }
      try (ResultSet rs = metaData.getColumns(null, null, TABLE, columnName)) {
        return rs.next();
      }
    }
  }

  @Override
  public void close() {
    if (this.dataSource instanceof HikariDataSource) {
      ((HikariDataSource) this.dataSource).close();
    }
  }

  private AuthUser mapRow(ResultSet rs) throws SQLException {
    return new AuthUser(
        rs.getString("nickname"),
        rs.getString("lowercase_nickname"),
        rs.getString("uuid"),
        rs.getString("password_hash"),
        rs.getString("reg_ip"),
        rs.getString("login_ip"),
        rs.getString("session_ip"),
        rs.getLong("session_issued_at"),
        rs.getLong("reg_date"),
        rs.getLong("login_date")
    );
  }

  @Override
  public AuthUser findByUsername(String username) {
    String sql = "SELECT * FROM " + TABLE + " WHERE lowercase_nickname = ?";
    String lowercase = username.toLowerCase(Locale.ROOT);

    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, lowercase);
      ResultSet rs = statement.executeQuery();
      if (rs.next()) {
        return mapRow(rs);
      }
    } catch (SQLException e) {
      throw new DatabaseException("Failed to fetch user by username: " + username, e);
    }

    return null;
  }

  @Override
  public AuthUser findByUuid(String uuid) {
    String sql = "SELECT * FROM " + TABLE + " WHERE uuid = ?";

    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, uuid);
      ResultSet rs = statement.executeQuery();
      if (rs.next()) {
        return mapRow(rs);
      }
    } catch (SQLException e) {
      throw new DatabaseException("Failed to fetch user by uuid: " + uuid, e);
    }

    return null;
  }

  @Override
  public void createUser(String username, String uuid, String ip, String passwordHash, long regDate) {
    String sql = "INSERT INTO " + TABLE + " (lowercase_nickname, nickname, uuid, password_hash, reg_ip, "
        + "login_ip, session_ip, session_issued_at, reg_date, login_date) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    String lowercase = username.toLowerCase(Locale.ROOT);
    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, lowercase);
      statement.setString(2, username);
      statement.setString(3, uuid);
      statement.setString(4, passwordHash);
      statement.setString(5, ip);
      // login_ip / session_ip / session_issued_at are intentionally left empty:
      // a valid session is only issued after a successful login, not at registration time.
      statement.setString(6, "");
      statement.setString(7, "");
      statement.setLong(8, 0L);
      statement.setLong(9, regDate);
      statement.setLong(10, 0L);
      statement.executeUpdate();
    } catch (SQLException e) {
      if (isUniqueConstraintViolation(e)) {
        throw new UserAlreadyExistsException(username, e);
      }
      throw new DatabaseException("Failed to create user: " + username, e);
    }
  }

  private static boolean isUniqueConstraintViolation(SQLException e) {
    String sqlState = e.getSQLState() == null ? "" : e.getSQLState();
    int errorCode = e.getErrorCode();
    String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);

    if (sqlState.startsWith("23") || errorCode == 1062 || errorCode == 19
        || msg.contains("unique") || msg.contains("duplicate") || msg.contains("primary key")) {
      return true;
    }
    return false;
  }


  @Override
  public void deleteUser(String lowercaseUsername) {
    String sql = "DELETE FROM " + TABLE + " WHERE lowercase_nickname = ?";
    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, lowercaseUsername);
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new DatabaseException("Failed to delete user: " + lowercaseUsername, e);
    }
  }

  @Override
  public boolean userExists(String lowercaseUsername) {
    String sql = "SELECT 1 FROM " + TABLE + " WHERE lowercase_nickname = ?";
    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, lowercaseUsername);
      ResultSet rs = statement.executeQuery();
      return rs.next();
    } catch (SQLException e) {
      throw new DatabaseException("Failed to check user existence: " + lowercaseUsername, e);
    }
  }

  @Override
  public int countByIp(String ip) {
    String sql = "SELECT COUNT(*) FROM " + TABLE + " WHERE reg_ip = ?";
    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, ip);
      ResultSet rs = statement.executeQuery();
      if (rs.next()) {
        return rs.getInt(1);
      }
    } catch (SQLException e) {
      throw new DatabaseException("Failed to count registrations by IP: " + ip, e);
    }
    return 0;
  }

  @Override
  public void clearOldIpRegistrations(String ip, long olderThan) {
    String sql = "UPDATE " + TABLE + " SET reg_ip = '' WHERE reg_ip = ? AND reg_date < ?";
    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, ip);
      statement.setLong(2, olderThan);
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new DatabaseException("Failed to clear old IP registrations: " + ip, e);
    }
  }

  @Override
  public void updatePassword(String lowercaseUsername, String passwordHash) {
    String sql = "UPDATE " + TABLE + " SET password_hash = ? WHERE lowercase_nickname = ?";
    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, passwordHash);
      statement.setString(2, lowercaseUsername);
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new DatabaseException("Failed to update password for: " + lowercaseUsername, e);
    }
  }

  @Override
  public void updateSession(String lowercaseUsername, String ip, long issuedAt) {
    String sql = "UPDATE " + TABLE + " SET session_ip = ?, session_issued_at = ? WHERE lowercase_nickname = ?";
    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, ip);
      statement.setLong(2, issuedAt);
      statement.setString(3, lowercaseUsername);
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new DatabaseException("Failed to update session for: " + lowercaseUsername, e);
    }
  }

  @Override
  public void updateLogin(String lowercaseUsername, String ip, long loginDate) {
    String sql = "UPDATE " + TABLE + " SET login_ip = ?, login_date = ? WHERE lowercase_nickname = ?";
    try (Connection connection = this.dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, ip);
      statement.setLong(2, loginDate);
      statement.setString(3, lowercaseUsername);
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new DatabaseException("Failed to update login data for: " + lowercaseUsername, e);
    }
  }

  @Override
  public List<AuthUser> findAll() {
    String sql = "SELECT * FROM " + TABLE;
    List<AuthUser> result = new ArrayList<>();
    try (Connection connection = this.dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet rs = statement.executeQuery(sql)) {
      while (rs.next()) {
        result.add(mapRow(rs));
      }
    } catch (SQLException e) {
      throw new DatabaseException("Failed to fetch all users", e);
    }
    return result;
  }

  @Override
  public int countAll() {
    String sql = "SELECT COUNT(*) FROM " + TABLE;
    try (Connection connection = this.dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet rs = statement.executeQuery(sql)) {
      if (rs.next()) {
        return rs.getInt(1);
      }
    } catch (SQLException e) {
      throw new DatabaseException("Failed to count users", e);
    }
    return 0;
  }
}
