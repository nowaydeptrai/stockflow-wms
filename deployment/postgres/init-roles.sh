#!/bin/sh
set -eu
# Runs only for a fresh project volume, under the PostgreSQL image's init user.
# Never point this deployment at an existing development volume.
runtime_password=$(cat /run/secrets/db-runtime-password)
migration_password=$(cat /run/secrets/db-migration-password)
test -n "$runtime_password" && test -n "$migration_password"
export runtime_password migration_password
psql -X -q -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv runtime_password runtime_password
\getenv migration_password migration_password
-- Do not include interpolated credentials in statement/error logs.
SET log_statement = 'none';
SET log_min_error_statement = 'panic';
CREATE ROLE stockflow_owner NOLOGIN;
CREATE ROLE stockflow_migrator LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'migration_password';
CREATE ROLE stockflow_runtime LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'runtime_password';
GRANT stockflow_owner TO stockflow_migrator;
ALTER DATABASE stockflow OWNER TO stockflow_owner;
REVOKE ALL ON DATABASE stockflow FROM PUBLIC;
GRANT CONNECT ON DATABASE stockflow TO stockflow_migrator, stockflow_runtime;
ALTER SCHEMA public OWNER TO stockflow_owner;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO stockflow_runtime;
ALTER DEFAULT PRIVILEGES FOR ROLE stockflow_owner IN SCHEMA public GRANT SELECT,INSERT,UPDATE,DELETE ON TABLES TO stockflow_runtime;
ALTER DEFAULT PRIVILEGES FOR ROLE stockflow_owner IN SCHEMA public GRANT USAGE,SELECT ON SEQUENCES TO stockflow_runtime;
SQL
unset runtime_password migration_password
