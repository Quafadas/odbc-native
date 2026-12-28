package io.github.quafadas.odbc

object Mssql:
  val driver = "ODBC Driver 18 for SQL Server"

  /** A connection string for Microsoft's driver, with values escaped.
    *
    * @param trustServerCertificate
    *   Driver 18 encrypts by default, and rejects certificates it can't verify. A server out of the box, or in a
    *   container, has a self signed one, which needs `true` here. Leave it off in production.
    * @param extra
    *   further keywords, e.g. `"ApplicationIntent" -> "ReadOnly"`
    */
  def connectionString(
      host: String,
      user: String,
      password: String,
      port: Int = 1433,
      database: String = "master",
      trustServerCertificate: Boolean = false,
      extra: Seq[(String, String)] = Nil
  ): String =
    val settings = Seq(
      "DRIVER" -> driver,
      "SERVER" -> s"tcp:$host,$port",
      "DATABASE" -> database,
      "UID" -> user,
      "PWD" -> password,
      "TrustServerCertificate" -> (if trustServerCertificate then "yes" else "no")
    ) ++ extra
    settings.map((key, value) => s"$key=${escape(value)}").mkString("", ";", ";")
  end connectionString

  private def escape(value: String): String = s"{${value.replace("}", "}}")}}"
end Mssql
