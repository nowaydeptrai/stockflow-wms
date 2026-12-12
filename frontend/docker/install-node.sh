#!/bin/sh
# Preserve the reviewed Node version even after Alpine's live index advances.
# Only original Alpine-signed packages are accepted; never allow untrusted APKs.
set -eu
case "$(apk --print-arch)" in
  x86_64) digest=00cc8198fdae4ca549f3e88cc70f9154426d0d21c13c9538521915df2751a224 ;;
  aarch64) digest=dc989867a4d24600338e787f528768e63e8ea0fce2fe22c7635c261b7f20f417 ;;
  *) echo 'Unsupported pinned Node architecture' >&2; exit 1 ;;
esac
folder=$(mktemp -d)
trap 'rm -rf "$folder"' EXIT HUP INT TERM
url="https://dl-cdn.alpinelinux.org/alpine/v3.24/main/$(apk --print-arch)/nodejs-24.24.0-r0.apk"
attempt=1
until wget -q -T 30 -O "$folder/node.apk" "$url"; do
  [ "$attempt" -lt 3 ] || { echo 'Pinned Node download failed' >&2; exit 1; }
  attempt=$((attempt + 1))
  sleep 2
done
printf '%s  %s\n' "$digest" "$folder/node.apk" | sha256sum -c -
apk add --no-cache "$folder/node.apk"
[ "$(node --version)" = 'v24.24.0' ]
