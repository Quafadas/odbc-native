#!/usr/bin/env bash
# Installs what is needed to build and test on Debian / Ubuntu.
#
#   install-odbc.sh            clang + unixODBC: enough to link, and to run the unit tests
#   install-odbc.sh --mssql    ... plus Microsoft ODBC Driver 18: needed for the integration tests
#
# --mssql accepts Microsoft's licence for the driver on your behalf: https://aka.ms/odbc18eula
set -euo pipefail

SUDO=""
[ "$(id -u)" -eq 0 ] || SUDO="sudo"
export DEBIAN_FRONTEND=noninteractive

$SUDO apt-get update
$SUDO apt-get install -y --no-install-recommends ca-certificates curl clang libstdc++-12-dev unixodbc-dev

if [ "${1:-}" = "--mssql" ]; then
  # shellcheck source=/dev/null
  . /etc/os-release
  deb="$(mktemp --suffix=.deb)"
  curl -fsSL "https://packages.microsoft.com/config/${ID}/${VERSION_ID}/packages-microsoft-prod.deb" -o "$deb"
  $SUDO dpkg -i "$deb"
  rm -f "$deb"
  $SUDO apt-get update
  $SUDO env ACCEPT_EULA=Y apt-get install -y msodbcsql18
  odbcinst -q -d -n "ODBC Driver 18 for SQL Server"
fi
