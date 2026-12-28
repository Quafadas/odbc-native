package io.github.quafadas.odbc

/** One diagnostic record.
  *
  * @param state
  *   the five character SQLSTATE, e.g. `23000` for a constraint violation
  * @param nativeError
  *   the database's own error number, e.g. 2627 for a duplicate key in SQL Server
  */
final case class Diagnostic(state: String, nativeError: Int, message: String)

final class OdbcException(val diagnostics: Seq[Diagnostic])
    extends RuntimeException(
      if diagnostics.isEmpty then "ODBC call failed, without diagnostics"
      else diagnostics.map(d => s"[${d.state}] (${d.nativeError}) ${d.message}").mkString("\n")
    )
