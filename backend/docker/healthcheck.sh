#!/bin/sh
set -eu
# BusyBox wget is already provided by the pinned Alpine runtime; no curl install.
# Use the actual application port, never an external ingress or a public endpoint.
case "${SPRING_PROFILES_ACTIVE:-prod}" in
    prod) endpoint=http://127.0.0.1:9090/actuator/health/readiness ;;
    dev) endpoint=http://127.0.0.1:8080/actuator/health ;;
    *) exit 1 ;;
esac
body=$(wget -q -T 3 -O - "$endpoint") || exit 1
printf '%s' "$body" | grep -q '"status":"UP"'
