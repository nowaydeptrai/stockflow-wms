#!/bin/sh
set -eu
umask 077

fail() {
    printf '%s\n' "Startup refused: $1" >&2
    exit 78
}

# Optional file input is explicit; Spring does not natively interpret this name.
# Read only at runtime. Never pass a password through build args or CLI options.
if [ -n "${DB_PASSWORD_FILE:-}" ]; then
    [ -z "${DB_PASSWORD:-}" ] || fail 'use only one database password source'
    [ -f "$DB_PASSWORD_FILE" ] && [ -r "$DB_PASSWORD_FILE" ] || fail 'database password file is unreadable'
    DB_PASSWORD=$(cat "$DB_PASSWORD_FILE")
    export DB_PASSWORD
fi

case "${SPRING_PROFILES_ACTIVE:-}" in
    prod)
        [ -n "${DB_URL:-}" ] || fail 'DB_URL is required'
        [ -n "${DB_USERNAME:-}" ] || fail 'DB_USERNAME is required'
        [ -n "${DB_PASSWORD:-}" ] || fail 'database password is required'
        case "$DB_URL" in jdbc:postgresql://*) ;; *) fail 'DB_URL must use PostgreSQL' ;; esac
        [ -n "${JWT_ISSUER:-}" ] || fail 'JWT_ISSUER is required'
        [ -n "${JWT_AUDIENCE:-}" ] || fail 'JWT_AUDIENCE is required'
        case "${BROWSER_AUTH_ORIGIN:-}" in https://?*) ;; *) fail 'an exact HTTPS browser origin is required' ;; esac
        ;;
    dev)
        # Compatibility with the existing, explicitly selected development Compose
        # profile. Its datasource and issuer defaults remain owned by that profile.
        ;;
    *) fail 'select exactly prod or the explicit development profile' ;;
esac

for key in "${JWT_PRIVATE_KEY_PATH:-}" "${JWT_PUBLIC_KEY_PATH:-}"; do
    [ -n "$key" ] && [ -f "$key" ] && [ -r "$key" ] && [ -s "$key" ] || fail 'RSA key files must be mounted and readable'
done

# exec makes Java PID 1, so SIGTERM reaches Spring directly. Heap percentages
# reserve space for metaspace, threads, code cache and other native allocations.
exec java -XX:InitialRAMPercentage=15.0 -XX:MaxRAMPercentage=65.0 \
    -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC -Djava.io.tmpdir=/tmp \
    -jar /app/app.jar --server.shutdown=graceful \
    --spring.lifecycle.timeout-per-shutdown-phase=20s "$@"
