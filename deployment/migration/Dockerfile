ARG BACKEND_IMAGE=stockflow-backend:phase131
FROM eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS compiler
RUN apk upgrade --no-cache
WORKDIR /build
COPY Migrate.java .
RUN javac --release 21 Migrate.java

# Reuse the accepted application artifact and dependencies, never rebuild them.
FROM ${BACKEND_IMAGE}
USER 0:0
RUN mkdir -p /app/ops && chmod 0755 /app/ops
COPY --from=compiler --chown=0:0 --chmod=0444 /build/Migrate.class /app/ops/Migrate.class
USER 10001:10001
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60.0", "-XX:+ExitOnOutOfMemoryError", "-cp", "/app/ops", "Migrate"]
