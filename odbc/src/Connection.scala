package io.github.quafadas.odbc

import java.io.ByteArrayOutputStream

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*
import scala.util.control.NonFatal

import bindings.*
import constants.*

/** A connection to a database. Not thread safe: use one per thread. */
final class Connection private (env: SQLHANDLE, dbc: SQLHANDLE) extends AutoCloseable:
  private var closed = false
  private var inTransaction = false

  /** Runs one or more statements, and returns the number of rows they affected. */
  def execute(sql: String, params: Param*): Long = withStatement(sql, params) { stmt =>
    var affected = 0L
    val count = stackalloc[SQLLEN]()
    while
      check(SQLRowCount(stmt, count), SQL_HANDLE_STMT, stmt)
      affected += (!count).toLong.max(0L) // -1 for statements which don't count
      nextResult(stmt)
    do ()
    end while
    affected
  }

  /** Collects the rows of the first result set in `sql`. */
  def query[A](sql: String, params: Param*)(f: Row => A): Vector[A] =
    val rows = Vector.newBuilder[A]
    foreach(sql, params*)(row => rows += f(row))
    rows.result()
  end query

  /** Like [[query]], holding one row in memory at a time. */
  def foreach(sql: String, params: Param*)(f: Row => Unit): Unit = withStatement(sql, params) { stmt =>
    // Statements before the select, e.g. an insert, have a result without columns
    var columnCount = resultColumns(stmt)
    while columnCount == 0 && nextResult(stmt) do columnCount = resultColumns(stmt)
    end while

    if columnCount > 0 then
      val columns = (1 to columnCount).map(describeColumn(stmt, _))
      val names = columns.map(_.name)
      val reader = ColumnReader(stmt)
      while check(SQLFetch(stmt), SQL_HANDLE_STMT, stmt) != SQL_NO_DATA do
        // Drivers may require columns to be read in order, and only once. So read them all, up front.
        f(Row(names, columns.map(reader.read)))
      end while
      // An error in a later statement of the batch is only reported when we get to its result
      while nextResult(stmt) do ()
      end while
    end if
  }

  /** Commits if `body` returns, rolls back if it throws. */
  def transaction[A](body: => A): A =
    if inTransaction then throw IllegalStateException("Transactions can't be nested")
    end if
    setAttribute(SQL_ATTR_AUTOCOMMIT, 0)
    inTransaction = true
    try
      val result = body
      endTransaction(SQL_COMMIT)
      result
    catch
      case e: Throwable =>
        try endTransaction(SQL_ROLLBACK)
        catch case NonFatal(suppressed) => e.addSuppressed(suppressed)
        end try
        throw e
    finally
      inTransaction = false
      // Fails if the connection is gone, in which case there is already a better exception on its way
      SQLSetConnectAttr(dbc, SQL_ATTR_AUTOCOMMIT, intPointer(1), 0): Unit
    end try
  end transaction

  def close(): Unit = if !closed then
    closed = true
    SQLDisconnect(dbc)
    SQLFreeHandle(SQL_HANDLE_DBC.toShort, dbc)
    SQLFreeHandle(SQL_HANDLE_ENV.toShort, env): Unit

  private def endTransaction(completion: Int): Unit =
    check(SQLEndTran(SQL_HANDLE_DBC.toShort, dbc, completion.toShort), SQL_HANDLE_DBC, dbc): Unit

  private def setAttribute(attribute: Int, value: Int): Unit =
    check(SQLSetConnectAttr(dbc, attribute, intPointer(value), 0), SQL_HANDLE_DBC, dbc): Unit

  /** The zone outlives the execution, as `SQLBindParameter` requires. */
  private def withStatement[A](sql: String, params: Seq[Param])(f: Zone ?=> SQLHANDLE => A): A =
    if closed then throw IllegalStateException("Connection is closed")
    end if
    Zone:
      val stmt = allocHandle(SQL_HANDLE_STMT, dbc, SQL_HANDLE_DBC)
      try
        if params.isEmpty then check(SQLExecDirectW(stmt, toWide(sql), SQL_NTS), SQL_HANDLE_STMT, stmt)
        else
          check(SQLPrepareW(stmt, toWide(sql), SQL_NTS), SQL_HANDLE_STMT, stmt)
          params.zipWithIndex.foreach((param, i) => bind(stmt, i + 1, param))
          check(SQLExecute(stmt), SQL_HANDLE_STMT, stmt)
        end if
        f(stmt)
      finally SQLFreeHandle(SQL_HANDLE_STMT.toShort, stmt): Unit
      end try
  end withStatement

  private def nextResult(stmt: SQLHANDLE): Boolean =
    check(SQLMoreResults(stmt), SQL_HANDLE_STMT, stmt) != SQL_NO_DATA

  private def resultColumns(stmt: SQLHANDLE): Int =
    val count = stackalloc[SQLSMALLINT]()
    check(SQLNumResultCols(stmt, count), SQL_HANDLE_STMT, stmt)
    (!count).toInt
  end resultColumns
end Connection

object Connection:
  /** Connects using an ODBC connection string. For SQL Server, see [[Mssql.connectionString]]. */
  def open(connectionString: String, loginTimeoutSeconds: Int = 15): Connection =
    val env = allocHandle(SQL_HANDLE_ENV, null, SQL_HANDLE_ENV)
    try
      check(SQLSetEnvAttr(env, SQL_ATTR_ODBC_VERSION, intPointer(SQL_OV_ODBC3), 0), SQL_HANDLE_ENV, env)
      val dbc = allocHandle(SQL_HANDLE_DBC, env, SQL_HANDLE_ENV)
      try
        val timeout = intPointer(loginTimeoutSeconds)
        check(SQLSetConnectAttr(dbc, SQL_ATTR_LOGIN_TIMEOUT, timeout, 0), SQL_HANDLE_DBC, dbc)
        Zone:
          val in = toWide(connectionString)
          val prompt = SQL_DRIVER_NOPROMPT.toUShort
          check(
            SQLDriverConnectW(dbc, null, in, SQL_NTS.toShort, null, 0.toShort, null, prompt),
            SQL_HANDLE_DBC,
            dbc
          )
        Connection(env, dbc)
      catch
        case e: Throwable =>
          SQLFreeHandle(SQL_HANDLE_DBC.toShort, dbc)
          throw e
      end try
    catch
      case e: Throwable =>
        SQLFreeHandle(SQL_HANDLE_ENV.toShort, env)
        throw e
    end try
  end open
end Connection

private final case class Column(number: Int, name: String, sqlType: Int)

private def describeColumn(stmt: SQLHANDLE, number: Int): Column =
  val nameMax = 512
  val name = stackalloc[SQLWCHAR](nameMax)
  val nameLength, sqlType, digits, nullable = stackalloc[SQLSMALLINT]()
  val size = stackalloc[SQLULEN]()
  check(
    SQLDescribeColW(stmt, number.toUShort, name, nameMax.toShort, nameLength, sqlType, size, digits, nullable),
    SQL_HANDLE_STMT,
    stmt
  )
  Column(number, fromWide(name, (!nameLength).toInt.min(nameMax - 1)), (!sqlType).toInt)
end describeColumn

/** Reads columns of the current row. */
private final class ColumnReader(stmt: SQLHANDLE)(using Zone):
  private val capacity = 8192
  private val buffer = alloc[Byte](capacity)
  private val indicator = alloc[SQLLEN]()

  def read(column: Column): Option[SqlValue] = column.sqlType match
    case SQL_BIT                                  => fixed(column, SQL_C_BIT)(!buffer != 0)
    case SQL_TINYINT | SQL_SMALLINT | SQL_INTEGER => fixed(column, SQL_C_SLONG)(!buffer.asInstanceOf[Ptr[CInt]])
    case SQL_BIGINT                               => fixed(column, SQL_C_SBIGINT)(!buffer.asInstanceOf[Ptr[CLongLong]])
    case SQL_REAL | SQL_FLOAT | SQL_DOUBLE        => fixed(column, SQL_C_DOUBLE)(!buffer.asInstanceOf[Ptr[CDouble]])
    case SQL_DECIMAL | SQL_NUMERIC                => text(column).map(BigDecimal.exact(_))
    case SQL_BINARY | SQL_VARBINARY | SQL_LONGVARBINARY => bytes(column)
    case _                                              => text(column)

  private def getData(column: Column, cType: Int): Int =
    val ret = SQLGetData(stmt, column.number.toUShort, cType.toShort, buffer, capacity.toCSSize, indicator)
    check(ret, SQL_HANDLE_STMT, stmt)
  end getData

  private def fixed(column: Column, cType: Int)(value: => SqlValue): Option[SqlValue] =
    getData(column, cType)
    Option.when((!indicator).toLong != SQL_NULL_DATA)(value)
  end fixed

  private def text(column: Column): Option[String] =
    val result = java.lang.StringBuilder()
    val chars = buffer.asInstanceOf[Ptr[SQLWCHAR]]
    // Every chunk ends with a two byte terminator
    val isNull = chunks(column, SQL_C_WCHAR, capacity - 2)(n => result.append(fromWide(chars, n / 2)): Unit)
    Option.when(!isNull)(result.toString)
  end text

  private def bytes(column: Column): Option[Array[Byte]] =
    val result = ByteArrayOutputStream()
    val isNull = chunks(column, SQL_C_BINARY, capacity) { n =>
      var i = 0
      while i < n do
        result.write(buffer(i).toInt)
        i += 1
      end while
    }
    Option.when(!isNull)(result.toByteArray)
  end bytes

  /** Reads a value of any length, a buffer at a time. Returns whether it is `NULL`. */
  private def chunks(column: Column, cType: Int, usable: Int)(append: Int => Unit): Boolean =
    var isNull = false
    var ret = getData(column, cType)
    while ret != SQL_NO_DATA do
      // How much was left before this call: more than fits if the value was truncated
      val length = (!indicator).toLong
      if length == SQL_NULL_DATA then isNull = true
      else if length == SQL_NO_TOTAL || length > usable then append(usable)
      else append(length.toInt)
      end if
      ret = if ret == SQL_SUCCESS || isNull then SQL_NO_DATA else getData(column, cType)
    end while
    isNull
  end chunks
end ColumnReader

private def bind(stmt: SQLHANDLE, number: Int, param: Param)(using Zone): Unit =
  val indicator = alloc[SQLLEN]()

  def bindAs(cType: Int, sqlType: Int, size: Int, digits: Int, value: Ptr[Byte], length: Int): Unit =
    !indicator = length.toCSSize
    check(
      SQLBindParameter(
        stmt,
        number.toUShort,
        SQL_PARAM_INPUT.toShort,
        cType.toShort,
        sqlType.toShort,
        size.toCSize,
        digits.toShort,
        value,
        length.max(0).toCSSize,
        indicator
      ),
      SQL_HANDLE_STMT,
      stmt
    ): Unit
  end bindAs

  param match
    case Some(value: SqlValue @unchecked) => bind(stmt, number, value)
    case None                             =>
      // The type matters even for NULL: SQL Server won't convert a varchar NULL to varbinary, for example. The database
      // can't always infer it, hence the default.
      val sqlType, digits, nullable = stackalloc[SQLSMALLINT]()
      val size = stackalloc[SQLULEN]()
      val described = SQLDescribeParam(stmt, number.toUShort, sqlType, size, digits, nullable)
      if described == SQL_SUCCESS || described == SQL_SUCCESS_WITH_INFO then
        bindAs(SQL_C_CHAR, (!sqlType).toInt, (!size).toInt, (!digits).toInt, null, SQL_NULL_DATA)
      else bindAs(SQL_C_CHAR, SQL_VARCHAR, 1, 0, null, SQL_NULL_DATA)
      end if
    case b: Boolean =>
      val p = alloc[Byte]()
      !p = if b then 1.toByte else 0.toByte
      bindAs(SQL_C_BIT, SQL_BIT, 1, 0, p, 1)
    case i: Int =>
      val p = alloc[CInt]()
      !p = i
      bindAs(SQL_C_SLONG, SQL_INTEGER, 10, 0, p.asInstanceOf[Ptr[Byte]], 4)
    case l: Long =>
      val p = alloc[CLongLong]()
      !p = l
      bindAs(SQL_C_SBIGINT, SQL_BIGINT, 19, 0, p.asInstanceOf[Ptr[Byte]], 8)
    case d: Double =>
      val p = alloc[CDouble]()
      !p = d
      bindAs(SQL_C_DOUBLE, SQL_DOUBLE, 53, 0, p.asInstanceOf[Ptr[Byte]], 8)
    case d: BigDecimal =>
      val decimal = d.bigDecimal.setScale(d.scale.max(0))
      val text = decimal.toPlainString
      val precision = decimal.precision.max(decimal.scale)
      bindAs(SQL_C_WCHAR, SQL_DECIMAL, precision, decimal.scale, toWide(text).asInstanceOf[Ptr[Byte]], text.length * 2)
    case s: String =>
      // Size 0 is nvarchar(max), required beyond 4000 characters
      val size = if s.length > 4000 then 0 else s.length.max(1)
      bindAs(SQL_C_WCHAR, SQL_WVARCHAR, size, 0, toWide(s).asInstanceOf[Ptr[Byte]], s.length * 2)
    case a: Array[Byte] =>
      // Likewise: varbinary(max), beyond 8000 bytes
      val size = if a.length > 8000 then 0 else a.length.max(1)
      val p = alloc[Byte](a.length.max(1))
      a.indices.foreach(i => p(i) = a(i))
      bindAs(SQL_C_BINARY, SQL_VARBINARY, size, 0, p, a.length)
  end match
end bind
