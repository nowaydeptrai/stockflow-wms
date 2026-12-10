#!/bin/sh
set -eu
umask 077
password=$(cat /proof/password)
# Generated passwords exclude colon and backslash. The credential is never an
# argument or exported environment value; libpq reads an ephemeral mode-0600 file.
case "$password" in *:*|*\\*) exit 78 ;; esac
printf 'postgres:5432:stockflow:%s:%s\n' "$1" "$password" > /tmp/client.pgpass
unset password
export PGPASSFILE=/tmp/client.pgpass
exec psql -X -q -v ON_ERROR_STOP=1 -h postgres -U "$1" -d stockflow
