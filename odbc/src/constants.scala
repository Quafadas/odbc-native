package io.github.quafadas.odbc

/** The constants of `sql.h` / `sqlext.h` that this library uses. */
object constants:
  // Return codes
  inline val SQL_SUCCESS = 0
  inline val SQL_SUCCESS_WITH_INFO = 1
  inline val SQL_NO_DATA = 100

  // Handles
  inline val SQL_HANDLE_ENV = 1
  inline val SQL_HANDLE_DBC = 2
  inline val SQL_HANDLE_STMT = 3

  // Environment, connection and transactions
  inline val SQL_ATTR_ODBC_VERSION = 200
  inline val SQL_OV_ODBC3 = 3
  inline val SQL_ATTR_AUTOCOMMIT = 102
  inline val SQL_ATTR_LOGIN_TIMEOUT = 103
  inline val SQL_DRIVER_NOPROMPT = 0
  inline val SQL_COMMIT = 0
  inline val SQL_ROLLBACK = 1

  // Lengths and indicators
  inline val SQL_NTS = -3
  inline val SQL_NULL_DATA = -1
  inline val SQL_NO_TOTAL = -4
  inline val SQL_PARAM_INPUT = 1

  // SQL types
  inline val SQL_CHAR = 1
  inline val SQL_NUMERIC = 2
  inline val SQL_DECIMAL = 3
  inline val SQL_INTEGER = 4
  inline val SQL_SMALLINT = 5
  inline val SQL_FLOAT = 6
  inline val SQL_REAL = 7
  inline val SQL_DOUBLE = 8
  inline val SQL_VARCHAR = 12
  inline val SQL_BINARY = -2
  inline val SQL_VARBINARY = -3
  inline val SQL_LONGVARBINARY = -4
  inline val SQL_BIGINT = -5
  inline val SQL_TINYINT = -6
  inline val SQL_BIT = -7
  inline val SQL_WVARCHAR = -9

  // C types
  inline val SQL_C_CHAR = SQL_CHAR
  inline val SQL_C_WCHAR = -8
  inline val SQL_C_BINARY = SQL_BINARY
  inline val SQL_C_BIT = SQL_BIT
  inline val SQL_C_DOUBLE = SQL_DOUBLE
  inline val SQL_C_SLONG = -16
  inline val SQL_C_SBIGINT = -25
end constants
