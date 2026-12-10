#!/bin/sh
set -eu
umask 077
fail() { printf '%s\n' "Production secret validation refused: $1" >&2; exit 78; }
[ "${SPRING_PROFILES_ACTIVE:-}" = prod ] || fail 'production profile required'
[ -z "${DB_PASSWORD:-}" ] && [ -z "${SPRING_DATASOURCE_PASSWORD:-}" ] && [ -z "${APP_ADMIN_PASSWORD:-}" ] || fail 'plaintext credential environment inputs are prohibited'
[ -n "${DB_URL:-}" ] && [ -n "${DB_USERNAME:-}" ] || fail 'database configuration required'
[ -n "${JWT_ISSUER:-}" ] && [ -n "${JWT_AUDIENCE:-}" ] || fail 'isolated JWT identifiers required'
case "${BROWSER_AUTH_ORIGIN:-}" in https://?*) ;; *) fail 'exact HTTPS origin required' ;; esac
for file in /run/stockflow-db/spring.datasource.password "${JWT_PRIVATE_KEY_PATH:-}" "${JWT_PUBLIC_KEY_PATH:-}"; do
    [ -n "$file" ] && [ -f "$file" ] && [ -r "$file" ] && [ -s "$file" ] || fail 'required mounted secret is absent or unreadable'
done
imports=configtree:/run/stockflow-db/
check_password() {
    value=$(cat "$1")
    [ "${#value}" -ge 32 ] && [ "${#value}" -le 72 ] || fail 'invalid credential length'
    case "$value" in *[!\!-\~]*|[Cc][Hh][Aa][Nn][Gg][Ee]*|[Pp][Aa][Ss][Ss][Ww][Oo][Rr][Dd]*|[Rr][Ee][Pp][Ll][Aa][Cc][Ee]*|[Ss][Ee][Cc][Rr][Ee][Tt]*|[Dd][Ee][Ff][Aa][Uu][Ll][Tt]*) fail 'invalid or insecure default credential' ;; esac
    unique=$(printf '%s' "$value" | fold -w 1 | sort -u | wc -l)
    [ "$unique" -ge 12 ] || fail 'low-complexity credential'
    unset value unique
}
check_password /run/stockflow-db/spring.datasource.password
if [ "${APP_ADMIN_BOOTSTRAP_ENABLED:-false}" = true ]; then
    [ -n "${APP_ADMIN_USERNAME:-}" ] || fail 'explicit initial administrator username required'
    [ -s /run/bootstrap/app.admin.password ] && [ -r /run/bootstrap/app.admin.password ] || fail 'dedicated bootstrap password file required'
    check_password /run/bootstrap/app.admin.password
    imports="$imports,configtree:/run/bootstrap/"
fi
# No private value enters arguments or the Java process environment.
exec java -XX:InitialRAMPercentage=15.0 -XX:MaxRAMPercentage=65.0 \
    -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC -Djava.io.tmpdir=/tmp \
    -jar /app/app.jar --server.shutdown=graceful \
    --spring.lifecycle.timeout-per-shutdown-phase=20s "--spring.config.import=$imports" "$@"
