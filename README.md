# odbc-native

ODBC for [Scala Native](https://scala-native.org), tested against Microsoft SQL Server.

> Early days: the API will change.

```scala
// mvn"io.github.quafadas::odbc-native::<version>"
import io.github.quafadas.odbc.*
import scala.util.Using

val url = Mssql.connectionString("localhost", user = "sa", password = "...", trustServerCertificate = true)

Using.resource(Connection.open(url)) { db =>
  db.execute("create table #people (id int primary key, name nvarchar(50))")

  db.transaction {
    db.execute("insert into #people values (?, ?)", 1, "Ada")
    db.execute("insert into #people values (?, ?)", 2, None) // NULL
  }

  val people = db.query("select id, name from #people where id < ?", 10) { row =>
    (row.get[Int]("id"), row.opt[String]("name"))
  }
}
```

On Azure, sign in with a managed identity instead of a password:

```scala
Mssql.managedIdentityConnectionString("myserver.database.windows.net", database = "app")
```

For a user assigned identity, add `userAssignedId = Some(...)`: its client id on App Service and Container Instances, its
object id elsewhere.

`io.github.quafadas.odbc.bindings` has the raw C API, for anything not covered.

## Requirements

Your program links against [unixODBC](https://www.unixodbc.org), which loads the database's driver at runtime. So:

| | to build | to run |
|---|---|---|
| clang, unixODBC headers and library | ✓ | |
| unixODBC library | | ✓ |
| [Microsoft ODBC Driver 18](https://learn.microsoft.com/sql/connect/odbc/linux-mac/installing-the-microsoft-odbc-driver-for-sql-server) | | ✓ |

On Debian or Ubuntu, `./scripts/install-odbc.sh --mssql` installs all of it, and accepts Microsoft's licence for the
driver. This library doesn't include or redistribute the driver.

Only Linux x86-64 is tested.

## Development

```sh
./mill odbc.test          # unit tests: need clang and unixODBC
./mill odbc.integration   # integration tests: need docker and Microsoft's driver as well
./mill mill.scalalib.scalafmt.ScalafmtModule/
```

Or open the devcontainer, which has everything.

[Testcontainers](https://testcontainers.com) runs on the JVM, where Scala Native tests don't. So the container belongs to
the build: a Mill worker starts SQL Server, and passes its address to the test binary through the environment. It is
reused until the Mill daemon stops (`./mill shutdown`), so only the first run waits for it.

In WSL2, Mill 1.4.2 may fail with "Mill daemon terminated unexpectedly" or "server launch failed": it identifies its
daemon by a start time, which moves when WSL2 adjusts the clock. `./mill --no-daemon ...` avoids that, at the price of a
new container for each run.

`MSSQL_IMAGE` selects the server, e.g. `MSSQL_IMAGE=mcr.microsoft.com/mssql/server:2025-latest`. CI tests 2022 and 2025.

## Not there yet

- Writing `None` to a binary column of a `#temporary` table needs `cast(? as varbinary(n))`: SQL Server can't tell us the
  parameter's type there
- Dates, times and `uniqueidentifier` are read as `String`
- Reusing prepared statements, bulk inserts, connection pooling
- macOS, Windows and ARM

## Releasing

Push a tag `v1.2.3`. CI publishes to Maven Central once the tests pass, given the repository secrets `PGP_SECRET`
(base64), `PGP_PASSPHRASE`, `SONATYPE_USERNAME` and `SONATYPE_PASSWORD`.
