package io.github.quafadas.odbc

import java.util.NoSuchElementException

class UnitSuite extends munit.FunSuite:

  test("connection string values are escaped") {
    val s = Mssql.connectionString("db.example.com", "sa", "a;b}c", port = 1500, trustServerCertificate = true)
    assertEquals(
      s,
      "DRIVER={ODBC Driver 18 for SQL Server};SERVER={tcp:db.example.com,1500};DATABASE={master};" +
        "TrustServerCertificate={yes};UID={sa};PWD={a;b}}c};"
    )
  }

  test("a managed identity has no password, and a UID only if user assigned") {
    val common = "DRIVER={ODBC Driver 18 for SQL Server};SERVER={tcp:db.example.com,1433};DATABASE={app};" +
      "TrustServerCertificate={no};"
    assertEquals(
      Mssql.managedIdentityConnectionString("db.example.com", database = "app"),
      common + "Authentication={ActiveDirectoryMsi};"
    )
    assertEquals(
      Mssql.managedIdentityConnectionString("db.example.com", Some("my-id"), database = "app"),
      common + "UID={my-id};Authentication={ActiveDirectoryMsi};"
    )
  }

  // Goes through unixODBC for real: handles, wide strings and diagnostics
  test("an unknown data source is reported by the driver manager") {
    val e = intercept[OdbcException](Connection.open("DSN=no-such-dsn;"))
    assertEquals(e.diagnostics.map(_.state), Seq("IM002"))
    assert(e.getMessage.contains("Data source name not found"), e.getMessage)
  }

  private val row = Row(Vector("Id", "Name", "Missing"), Vector(Some(1), Some("Ada"), None))

  test("columns are read by index, or by case insensitive name") {
    assertEquals(row.get[Int](0), 1)
    assertEquals(row.get[String]("NAME"), "Ada")
    intercept[NoSuchElementException](row.get[Int]("nope"))
  }

  test("NULL is None, or an exception") {
    assertEquals(row.opt[String]("Missing"), None)
    val e = intercept[NoSuchElementException](row.get[String]("Missing"))
    assertEquals(e.getMessage, "Column 2 (Missing) is NULL")
  }

  test("numbers widen, but nothing else is converted") {
    assertEquals(row.get[Long](0), 1L)
    assertEquals(row.get[BigDecimal](0), BigDecimal(1))
    intercept[IllegalArgumentException](row.get[Int]("Name"))
  }
end UnitSuite
