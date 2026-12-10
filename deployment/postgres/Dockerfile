FROM postgres:16-alpine@sha256:a0aa83bb6b608d6d3471e79745b6be0fd25f09d1ae6a2ad87bb4b0074816ffbf
# Stay on the upstream-supported Alpine branch; signed package verification stays on.
RUN apk upgrade --no-cache && apk add --no-cache su-exec && \
    test -x /sbin/su-exec && \
    grep -q 'exec gosu postgres' /usr/local/bin/docker-entrypoint.sh && \
    sed -i 's/exec gosu postgres/exec \/sbin\/su-exec postgres/' /usr/local/bin/docker-entrypoint.sh && \
    rm -f /usr/local/bin/gosu /usr/local/bin/su-exec && \
    /sbin/su-exec postgres id -u | grep -qx "$(id -u postgres)"
