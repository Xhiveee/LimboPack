package com.xhiveee.limboPack.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.xhiveee.limboPack.config.MainConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqlDatabaseTest {

  @TempDir
  Path tmp;
  private SqlDatabase db;
  private MainConfig config;

  @BeforeEach
  void setUp() throws IOException, SQLException {
    // Minimal config pointing to a temp SQLite database file. We use a real
    // file instead of :memory: because HikariCP + sqlite-jdbc on Windows
    // misinterprets the colon in ":memory:" as a drive letter.
    Path cfgFile = tmp.resolve("config.yml");
    Files.writeString(cfgFile, "database:\n  type: SQLITE\n  sqlite:\n    file: \"test.db\"\n");
    config = new MainConfig(cfgFile.toFile(), null);
    db = new SqlDatabase();
    db.init(tmp, config);
  }

  @AfterEach
  void tearDown() {
    if (db != null) {
      db.close();
    }
  }

  @Test
  void createdUserIsFindByUsername() throws SQLException {
    db.createUser("Player", "uuid-1", "1.2.3.4", "hash", 1000L);
    AuthUser user = db.findByUsername("player");
    assertNotNull(user);
    assertEquals("Player", user.getNickname());
    assertEquals("uuid-1", user.getUuid());
    assertEquals("hash", user.getPasswordHash());
    assertEquals("1.2.3.4", user.getRegIp());
  }

  @Test
  void createUserDoesNotIssueSession() throws SQLException {
    // Regression test: registration must NOT populate session fields,
    // otherwise a freshly registered user can re-login without a password
    // within the session window.
    db.createUser("Player", "uuid-1", "1.2.3.4", "hash", 1000L);
    AuthUser user = db.findByUsername("player");
    assertNotNull(user);
    assertEquals("", user.getSessionIp());
    assertEquals(0L, user.getSessionIssuedAt());
    assertEquals(0L, user.getLoginDate());
  }

  @Test
  void userExistsReturnsTrueAfterCreate() throws SQLException {
    assertFalse(db.userExists("player"));
    db.createUser("Player", "uuid-1", "1.2.3.4", "hash", 1000L);
    assertTrue(db.userExists("player"));
  }

  @Test
  void deleteUserRemovesRow() throws SQLException {
    db.createUser("Player", "uuid-1", "1.2.3.4", "hash", 1000L);
    db.deleteUser("player");
    assertNull(db.findByUsername("player"));
    assertFalse(db.userExists("player"));
  }

  @Test
  void updatePasswordChangesHash() throws SQLException {
    db.createUser("Player", "uuid-1", "1.2.3.4", "hash", 1000L);
    db.updatePassword("player", "new-hash");
    assertEquals("new-hash", db.findByUsername("player").getPasswordHash());
  }

  @Test
  void updateSessionSetsSessionFields() throws SQLException {
    db.createUser("Player", "uuid-1", "1.2.3.4", "hash", 1000L);
    db.updateSession("player", "5.6.7.8", 5_000L);
    AuthUser user = db.findByUsername("player");
    assertEquals("5.6.7.8", user.getSessionIp());
    assertEquals(5_000L, user.getSessionIssuedAt());
  }

  @Test
  void updateLoginSetsLoginFields() throws SQLException {
    db.createUser("Player", "uuid-1", "1.2.3.4", "hash", 1000L);
    db.updateLogin("player", "9.9.9.9", 9_000L);
    AuthUser user = db.findByUsername("player");
    assertEquals("9.9.9.9", user.getLoginIp());
    assertEquals(9_000L, user.getLoginDate());
  }

  @Test
  void countByIpReturnsNumberOfRegistrations() throws SQLException {
    db.createUser("Player1", "uuid-1", "1.2.3.4", "hash", 1000L);
    db.createUser("Player2", "uuid-2", "1.2.3.4", "hash", 1000L);
    db.createUser("Player3", "uuid-3", "5.5.5.5", "hash", 1000L);
    assertEquals(2, db.countByIp("1.2.3.4"));
    assertEquals(1, db.countByIp("5.5.5.5"));
  }

  @Test
  void clearOldIpRegistrationsBlanksOldEntries() throws SQLException {
    db.createUser("Player1", "uuid-1", "1.2.3.4", "hash", 1_000L);
    db.createUser("Player2", "uuid-2", "1.2.3.4", "hash", 5_000L);
    // Entries older than 3_000 should be cleared.
    db.clearOldIpRegistrations("1.2.3.4", 3_000L);
    assertEquals(1, db.countByIp("1.2.3.4"));
  }

  @Test
  void findByUuidReturnsCorrectUser() throws SQLException {
    db.createUser("Player", "uuid-42", "1.2.3.4", "hash", 1000L);
    AuthUser user = db.findByUuid("uuid-42");
    assertNotNull(user);
    assertEquals("Player", user.getNickname());
  }

  @Test
  void findByUsernameReturnsNullForUnknown() {
    assertNull(db.findByUsername("nobody"));
  }

  @Test
  void findAllReturnsAllUsers() throws SQLException {
    db.createUser("Player1", "uuid-1", "1.2.3.4", "hash", 1000L);
    db.createUser("Player2", "uuid-2", "5.5.5.5", "hash", 1000L);
    assertEquals(2, db.findAll().size());
  }

  @Test
  void countAllReturnsZeroForEmptyTable() {
    assertEquals(0, db.countAll());
  }

  @Test
  void countAllReturnsCorrectCount() throws SQLException {
    db.createUser("Player1", "uuid-1", "1.2.3.4", "hash", 1000L);
    db.createUser("Player2", "uuid-2", "5.5.5.5", "hash", 1000L);
    db.createUser("Player3", "uuid-3", "9.9.9.9", "hash", 1000L);
    assertEquals(3, db.countAll());
    // countAll must match findAll().size() but without loading all rows
    assertEquals(db.findAll().size(), db.countAll());
  }

  @Test
  void countAllDecreasesAfterDelete() throws SQLException {
    db.createUser("Player1", "uuid-1", "1.2.3.4", "hash", 1000L);
    db.createUser("Player2", "uuid-2", "5.5.5.5", "hash", 1000L);
    assertEquals(2, db.countAll());
    db.deleteUser("player1");
    assertEquals(1, db.countAll());
  }
}
