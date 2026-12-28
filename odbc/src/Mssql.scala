package io.github.quafadas.odbc

object Mssql:
  val driver = "ODBC Driver 18 for SQL Server"

  /** A connection string for Microsoft's driver, signing in with a password. Values are escaped.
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
    render(host, port, database, trustServerCertificate, Seq("UID" -> user, "PWD" -> password) ++ extra)

  /** A connection string which signs in with the managed identity of the Azure host this runs on. There is no password.
    *
    * @param userAssignedId
    *   Leave empty for the system assigned identity. For a user assigned one, which id Microsoft's driver wants depends
    *   on the host: the ''client'' id on App Service and Container Instances, the ''object'' id elsewhere, e.g. on a
    *   VM. See [[https://learn.microsoft.com/sql/connect/odbc/using-azure-active-directory]].
    * @param extra
    *   further keywords, as in [[connectionString]]
    */
  def managedIdentityConnectionString(
      host: String,
      userAssignedId: Option[String] = None,
      port: Int = 1433,
      database: String = "master",
      trustServerCertificate: Boolean = false,
      extra: Seq[(String, String)] = Nil
  ): String =
    val identity = userAssignedId.map("UID" -> _).toSeq :+ ("Authentication" -> "ActiveDirectoryMsi")
    render(host, port, database, trustServerCertificate, identity ++ extra)
  end managedIdentityConnectionString

  private def render(
      host: String,
      port: Int,
      database: String,
      trustServerCertificate: Boolean,
      more: Seq[(String, String)]
  ): String =
    val settings = Seq(
      "DRIVER" -> driver,
      "SERVER" -> s"tcp:$host,$port",
      "DATABASE" -> database,
      "TrustServerCertificate" -> (if trustServerCertificate then "yes" else "no")
    ) ++ more
    settings.map((key, value) => s"$key=${escape(value)}").mkString("", ";", ";")
  end render

  private def escape(value: String): String = s"{${value.replace("}", "}}")}}"
end Mssql
