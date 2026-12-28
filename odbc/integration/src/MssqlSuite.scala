package io.github.quafadas.odbc

import scala.util.Using

/** Runs against the SQL Server container started by `odbc.integration.sqlServer` in build.mill. */
class MssqlSuite extends munit.FunSuite:

  private def connect(password: String = sys.env("MSSQL_PASSWORD")): Connection = Connection.open(
    Mssql.connectionString(
      host = sys.env("MSSQL_HOST"),
      port = sys.env("MSSQL_PORT").toInt,
      user = sys.env("MSSQL_USER"),
      password = password,
      trustServerCertificate = true
    )
  )

  // Temporary tables are private to a connection, so tests with their own connection are isolated
  private val db = FunFixture[Connection](_ => connect(), _.close())

  /** Sends a value there and back. */
  private def roundTrip[A: Decoder](db: Connection, sqlType: String, value: Param): A =
    db.query(s"select cast(? as $sqlType)", value)(_.get[A](0)).head

  test("a wrong password is reported") {
    val e = intercept[OdbcException](connect(password = "wrong"))
    assertEquals(e.diagnostics.head.state, "28000")
    assertEquals(e.diagnostics.head.nativeError, 18456)
  }

  db.test("connects to the server under test") { db =>
    val version = db.query("select @@version")(_.get[String](0)).head
    assert(version.startsWith("Microsoft SQL Server"), version)
  }

  db.test("numbers round trip") { db =>
    assertEquals(roundTrip[Boolean](db, "bit", true), true)
    assertEquals(roundTrip[Int](db, "tinyint", 255), 255)
    assertEquals(roundTrip[Int](db, "int", Int.MinValue), Int.MinValue)
    assertEquals(roundTrip[Long](db, "bigint", Long.MaxValue), Long.MaxValue)
    assertEquals(roundTrip[Double](db, "float", 0.1), 0.1)
    for s <- Seq("0.001", "-0.50", "1E+3", "12345678901234567890123456789.123456789") do
      assertEquals(roundTrip[BigDecimal](db, "decimal(38, 9)", BigDecimal.exact(s)), BigDecimal.exact(s))
    end for
  }

  db.test("text round trips, whatever the script or length") { db =>
    for s <- Seq("", "Grüezi, 世界 🎉", "x" * 4000, "é🎉" * 20000) do
      assertEquals(roundTrip[String](db, "nvarchar(max)", s), s)
    end for
  }

  // Around the size of the read buffer, where an off by one would show
  db.test("values around the buffer size are read whole") { db =>
    for n <- (4090 to 4100) ++ (8185 to 8195) do
      val s = "ab".repeat(n).take(n)
      assertEquals(roundTrip[String](db, "nvarchar(max)", s), s)
      val bytes = Array.tabulate(n)(_.toByte)
      assertEquals(roundTrip[Array[Byte]](db, "varbinary(max)", bytes).toSeq, bytes.toSeq)
    end for
  }

  db.test("NULL can be written to every type") { db =>
    db.execute("drop table if exists nulls")
    db.execute("create table nulls (i int, s nvarchar(10), b varbinary(10), d decimal(10, 2))")
    db.execute("insert into nulls values (?, ?, ?, ?)", None, None, None, None)
    assertEquals(db.query("select * from nulls")(_.values.flatten), Vector(Vector.empty))
  }

  // SQL Server can't describe parameters of statements on temporary tables, so NULL is sent as a varchar
  db.test("NULL in a temporary table needs a cast, if binary") { db =>
    db.execute("create table #t (i int, s nvarchar(10), b varbinary(10), d decimal(10, 2))")
    db.execute("insert into #t values (?, ?, cast(? as varbinary(10)), ?)", None, None, None, None)
    assertEquals(db.query("select * from #t")(_.values.flatten), Vector(Vector.empty))
    val e = intercept[OdbcException](db.execute("insert into #t (b) values (?)", None))
    assertEquals(e.diagnostics.head.nativeError, 257)
  }

  db.test("dates and uniqueidentifiers are text") { db =>
    val id = "6F9619FF-8B86-D011-B42D-00C04FC964FF"
    assertEquals(roundTrip[String](db, "date", "2024-02-29"), "2024-02-29")
    assertEquals(roundTrip[String](db, "uniqueidentifier", id), id)
  }

  db.test("execute counts affected rows, across statements") { db =>
    db.execute("create table #t (id int)")
    assertEquals(db.execute("insert into #t values (1), (2); insert into #t values (3)"), 3L)
    assertEquals(db.execute("delete from #t where id > ?", 1), 2L)
    assertEquals(db.execute("delete from #t where id = 99"), 0L)
  }

  db.test("query skips to the first result set") { db =>
    val ids = db.query("create table #t (id int); insert into #t values (1), (2); select id from #t")(_.get[Int]("id"))
    assertEquals(ids, Vector(1, 2))
  }

  db.test("an error late in a batch is not swallowed") { db =>
    val batch = "select 1; throw 50001, 'too late', 1"
    assertEquals(intercept[OdbcException](db.query(batch)(_.get[Int](0))).diagnostics.head.nativeError, 50001)
    assertEquals(intercept[OdbcException](db.execute(batch)).diagnostics.head.nativeError, 50001)
  }

  db.test("constraint violations are identifiable, and leave the connection usable") { db =>
    db.execute("create table #t (id int primary key)")
    db.execute("insert into #t values (1)")
    val e = intercept[OdbcException](db.execute("insert into #t values (?)", 1))
    assertEquals(e.diagnostics.head.state, "23000")
    assertEquals(e.diagnostics.head.nativeError, 2627)
    assertEquals(db.query("select count(*) from #t")(_.get[Int](0)), Vector(1))
  }

  db.test("transactions commit, or roll back") { db =>
    def count = db.query("select count(*) from #t")(_.get[Int](0)).head
    db.execute("create table #t (id int)")

    db.transaction(db.execute("insert into #t values (1)"))
    assertEquals(count, 1)

    intercept[IllegalStateException] {
      db.transaction {
        db.execute("insert into #t values (2)")
        throw IllegalStateException("changed my mind")
      }
    }
    assertEquals(count, 1)

    // Back in autocommit: no transaction is left open
    assertEquals(db.query("select @@trancount")(_.get[Int](0)), Vector(0))
  }

  test("a closed connection says so") {
    val connection = Using.resource(connect())(identity)
    connection.close() // may be repeated
    intercept[IllegalStateException](connection.execute("select 1"))
  }
end MssqlSuite
