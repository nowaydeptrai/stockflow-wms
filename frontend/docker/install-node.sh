#!/bin/sh
# Preserve the reviewed Node version even after Alpine's live index advances.
# Only original Alpine-signed packages are accepted; never allow untrusted APKs.
set -eu
case "$(apk --print-arch)" in
  x86_64) digest=028109309928b4a76a8d07c83a687c286ae6e365cb6a3f515a5b91d4fb53cdf0 ;;
  aarch64) digest=e5d0dc9749acedadb08ddd48fab57c1c842e0361dc49e7206269bdd2751e29fc ;;
  *) echo 'Unsupported pinned Node architecture' >&2; exit 1 ;;
esac
folder=$(mktemp -d)
trap 'rm -rf "$folder"' EXIT HUP INT TERM
url="https://dl-cdn.alpinelinux.org/alpine/v3.24/main/$(apk --print-arch)/nodejs-24.22.3-r0.apk"
attempt=1
until wget -q -T 30 -O "$folder/node.apk" "$url"; do
  [ "$attempt" -lt 3 ] || { echo 'Pinned Node download failed' >&2; exit 1; }
  attempt=$((attempt + 1))
  sleep 2
done
printf '%s  %s\n' "$digest" "$folder/node.apk" | sha256sum -c -
apk add --no-cache "$folder/node.apk"
[ "$(node --version)" = 'v24.22.3' ]
