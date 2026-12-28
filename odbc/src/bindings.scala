package io.github.quafadas.odbc

import scala.scalanative.unsafe.*

/** Raw bindings to the ODBC 3.x C API, named as in `sql.h` / `sqlext.h`.
  *
  * These bind to the driver ''manager'' (unixODBC), which loads the database's driver at runtime. That is how
  * Microsoft's driver is meant to be used, and it means nothing in here is specific to SQL Server.
  *
  * Text goes through the `W` (UTF-16) functions. The narrow ones depend on the process' locale.
  *
  * Anything that may wait on the network is `@blocking`, so that it can't hold up garbage collection in other threads.
  */
@link("odbc")
@extern
object bindings:
  type SQLHANDLE = Ptr[Byte]
  type SQLRETURN = CShort
  type SQLSMALLINT = CShort
  type SQLUSMALLINT = CUnsignedShort
  type SQLINTEGER = CInt
  type SQLLEN = CSSize
  type SQLULEN = CSize

  /** 2 bytes in unixODBC, as in Microsoft's driver. (iODBC uses 4, and is not supported.) */
  type SQLWCHAR = CUnsignedShort

  def SQLAllocHandle(handleType: SQLSMALLINT, input: SQLHANDLE, output: Ptr[SQLHANDLE]): SQLRETURN = extern
  def SQLFreeHandle(handleType: SQLSMALLINT, handle: SQLHANDLE): SQLRETURN = extern

  def SQLSetEnvAttr(env: SQLHANDLE, attribute: SQLINTEGER, value: Ptr[Byte], length: SQLINTEGER): SQLRETURN = extern

  @blocking
  def SQLSetConnectAttr(dbc: SQLHANDLE, attribute: SQLINTEGER, value: Ptr[Byte], length: SQLINTEGER): SQLRETURN =
    extern

  @blocking
  def SQLDriverConnectW(
      dbc: SQLHANDLE,
      window: Ptr[Byte],
      in: Ptr[SQLWCHAR],
      inLength: SQLSMALLINT,
      out: Ptr[SQLWCHAR],
      outMax: SQLSMALLINT,
      outLength: Ptr[SQLSMALLINT],
      completion: SQLUSMALLINT
  ): SQLRETURN = extern

  @blocking
  def SQLDisconnect(dbc: SQLHANDLE): SQLRETURN = extern

  @blocking
  def SQLEndTran(handleType: SQLSMALLINT, handle: SQLHANDLE, completion: SQLSMALLINT): SQLRETURN = extern

  @blocking
  def SQLExecDirectW(stmt: SQLHANDLE, sql: Ptr[SQLWCHAR], length: SQLINTEGER): SQLRETURN = extern

  @blocking
  def SQLPrepareW(stmt: SQLHANDLE, sql: Ptr[SQLWCHAR], length: SQLINTEGER): SQLRETURN = extern

  @blocking
  def SQLExecute(stmt: SQLHANDLE): SQLRETURN = extern

  /** `value` and `indicator` are read by `SQLExecute`, not by this call. They must still be allocated by then. */
  def SQLBindParameter(
      stmt: SQLHANDLE,
      number: SQLUSMALLINT,
      inputOutput: SQLSMALLINT,
      cType: SQLSMALLINT,
      sqlType: SQLSMALLINT,
      columnSize: SQLULEN,
      decimalDigits: SQLSMALLINT,
      value: Ptr[Byte],
      bufferLength: SQLLEN,
      indicator: Ptr[SQLLEN]
  ): SQLRETURN = extern

  @blocking
  def SQLDescribeParam(
      stmt: SQLHANDLE,
      number: SQLUSMALLINT,
      sqlType: Ptr[SQLSMALLINT],
      size: Ptr[SQLULEN],
      decimalDigits: Ptr[SQLSMALLINT],
      nullable: Ptr[SQLSMALLINT]
  ): SQLRETURN = extern

  def SQLNumResultCols(stmt: SQLHANDLE, count: Ptr[SQLSMALLINT]): SQLRETURN = extern
  def SQLRowCount(stmt: SQLHANDLE, count: Ptr[SQLLEN]): SQLRETURN = extern

  def SQLDescribeColW(
      stmt: SQLHANDLE,
      number: SQLUSMALLINT,
      name: Ptr[SQLWCHAR],
      nameMax: SQLSMALLINT,
      nameLength: Ptr[SQLSMALLINT],
      sqlType: Ptr[SQLSMALLINT],
      size: Ptr[SQLULEN],
      decimalDigits: Ptr[SQLSMALLINT],
      nullable: Ptr[SQLSMALLINT]
  ): SQLRETURN = extern

  @blocking
  def SQLFetch(stmt: SQLHANDLE): SQLRETURN = extern

  @blocking
  def SQLGetData(
      stmt: SQLHANDLE,
      number: SQLUSMALLINT,
      cType: SQLSMALLINT,
      value: Ptr[Byte],
      bufferLength: SQLLEN,
      indicator: Ptr[SQLLEN]
  ): SQLRETURN = extern

  @blocking
  def SQLMoreResults(stmt: SQLHANDLE): SQLRETURN = extern

  def SQLGetDiagRecW(
      handleType: SQLSMALLINT,
      handle: SQLHANDLE,
      record: SQLSMALLINT,
      state: Ptr[SQLWCHAR],
      nativeError: Ptr[SQLINTEGER],
      message: Ptr[SQLWCHAR],
      messageMax: SQLSMALLINT,
      messageLength: Ptr[SQLSMALLINT]
  ): SQLRETURN = extern
end bindings
