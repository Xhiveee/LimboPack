package com.xhiveee.limboPack.db;

/**
 * Unchecked exception thrown by {@link Database} implementations when a
 * SQL operation fails. Wraps the underlying {@link java.sql.SQLException} so
 * callers don't need to declare {@code throws SQLException} on every method
 * that touches the database.
 *
 * <p>Previously the {@code Database} interface mixed checked {@code SQLException}
 * (on write methods) and unchecked {@code RuntimeException} (on read methods),
 * which made error handling inconsistent across the codebase. All methods now
 * throw {@code DatabaseException} uniformly.</p>
 */
public class DatabaseException extends RuntimeException {

  public DatabaseException(String message, java.sql.SQLException cause) {
    super(message, cause);
  }

  public DatabaseException(String message, Throwable cause) {
    super(message, cause);
  }

  public DatabaseException(String message) {
    super(message);
  }

  /**
   * @return the underlying SQLState, or empty string if not available.
   */
  public String getSqlState() {
    Throwable cause = getCause();
    if (cause instanceof java.sql.SQLException sqlException) {
      String state = sqlException.getSQLState();
      return state != null ? state : "";
    }
    return "";
  }

  /**
   * @return the underlying vendor error code, or 0 if not available.
   */
  public int getErrorCode() {
    Throwable cause = getCause();
    if (cause instanceof java.sql.SQLException sqlException) {
      return sqlException.getErrorCode();
    }
    return 0;
  }
}
