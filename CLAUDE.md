# odbc-native

ODBC bindings for Scala Native, tested against SQL Server. Scala 3, built with `./mill`.

- `./mill odbc.test`: unit tests. Need clang and unixODBC.
- `./mill odbc.integration`: integration tests. Need docker and Microsoft ODBC Driver 18 too.
- `./mill mill.scalalib.scalafmt.ScalafmtModule/`: format. CI checks it.

In WSL2, pass `--no-daemon` to `./mill` if the daemon fails to start (see README).

`scripts/install-odbc.sh --mssql` installs the native dependencies.

## Things to know

- Testcontainers is JVM only, so `odbc.integration.sqlServer` in `build.mill` runs the container and passes its address
  to the native tests in `MSSQL_*` environment variables.
- We link to the driver manager (unixODBC), never to Microsoft's driver directly.
- Use the `W` functions for text, and mark bindings that may touch the network `@blocking`.
- `SQLBindParameter` keeps pointers until `SQLExecute`: allocate them in a `Zone` that lives as long as the statement.
- Errors in a batch surface at `SQLMoreResults`, so always drain the results.
