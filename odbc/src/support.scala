package io.github.quafadas.odbc

import scala.scalanative.runtime.Intrinsics.castIntToRawPtr
import scala.scalanative.runtime.fromRawPtr
import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

import bindings.*
import constants.*

/** Throws if a call on `handle` failed. Otherwise returns its code: `SQL_NO_DATA` is for the caller to interpret. */
private def check(ret: SQLRETURN, handleType: Int, handle: SQLHANDLE): Int = ret.toInt match
  case ok @ (SQL_SUCCESS | SQL_SUCCESS_WITH_INFO | SQL_NO_DATA) => ok
  case _                                                        => throw OdbcException(diagnostics(handleType, handle))

private def diagnostics(handleType: Int, handle: SQLHANDLE): Seq[Diagnostic] =
  val messageMax = 2048
  val state = stackalloc[SQLWCHAR](6)
  val nativeError = stackalloc[SQLINTEGER]()
  val message = stackalloc[SQLWCHAR](messageMax)
  val length = stackalloc[SQLSMALLINT]()

  def record(number: Int): Option[Diagnostic] =
    val max = messageMax.toShort
    val ret = SQLGetDiagRecW(handleType.toShort, handle, number.toShort, state, nativeError, message, max, length)
    Option.when(ret == SQL_SUCCESS || ret == SQL_SUCCESS_WITH_INFO) {
      Diagnostic(fromWide(state, 5), !nativeError, fromWide(message, (!length).toInt.min(messageMax - 1)))
    }
  end record

  Iterator.from(1).map(record).takeWhile(_.isDefined).flatten.toVector
end diagnostics

private def allocHandle(handleType: Int, parent: SQLHANDLE, parentType: Int): SQLHANDLE =
  val handle = stackalloc[SQLHANDLE]()
  check(SQLAllocHandle(handleType.toShort, parent, handle), parentType, parent)
  !handle
end allocHandle

/** Attributes are passed as pointers, even when they are integers. */
private def intPointer(value: Int): Ptr[Byte] = fromRawPtr[Byte](castIntToRawPtr(value))

private def toWide(s: String)(using Zone): Ptr[SQLWCHAR] =
  val wide = alloc[SQLWCHAR](s.length + 1) // zeroed, hence terminated
  var i = 0
  while i < s.length do
    wide(i) = s.charAt(i).toInt.toUShort
    i += 1
  end while
  wide
end toWide

private def fromWide(wide: Ptr[SQLWCHAR], length: Int): String =
  val chars = new Array[Char](length)
  var i = 0
  while i < length do
    chars(i) = wide(i).toInt.toChar
    i += 1
  end while
  String(chars)
end fromWide
