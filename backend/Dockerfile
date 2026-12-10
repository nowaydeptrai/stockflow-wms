# BuildKit is required for the locked dependency cache. Maven itself comes from
# the existing wrapper (3.10.1), not the Maven installation in this JDK image.
FROM eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS build
RUN apk upgrade --no-cache
WORKDIR /build
COPY mvnw pom.xml ./
COPY .mvn/wrapper/maven-wrapper.properties .mvn/wrapper/maven-wrapper.properties
RUN sed -i 's/\r$//' mvnw && chmod 0555 mvnw
RUN --mount=type=cache,id=stockflow-maven-java21,target=/root/.m2,sharing=locked \
    ./mvnw -B -ntp dependency:go-offline
COPY src/main ./src/main
# Fixed archive timestamps make the JAR repeatable for a fixed input snapshot.
# Override with the reviewed release commit timestamp for future releases.
ARG SOURCE_DATE_EPOCH=1796816447
RUN --mount=type=cache,id=stockflow-maven-java21,target=/root/.m2,sharing=locked \
    ./mvnw -B -ntp -Dmaven.test.skip=true \
      -Dproject.build.outputTimestamp=${SOURCE_DATE_EPOCH} package && \
    cp target/stockflow-0.0.1-SNAPSHOT.jar /build/app.jar

FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70 AS runtime
RUN apk upgrade --no-cache
RUN addgroup -S -g 10001 stockflow && \
    adduser -S -D -H -u 10001 -G stockflow stockflow && \
    mkdir -p /app && chmod 0755 /app
WORKDIR /app
COPY --from=build --chown=0:0 --chmod=0444 /build/app.jar /app/app.jar
COPY --chown=0:0 --chmod=0555 docker/entrypoint.sh docker/healthcheck.sh /app/
ENV SPRING_PROFILES_ACTIVE=prod
USER 10001:10001
EXPOSE 8080
STOPSIGNAL SIGTERM
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=3 \
    CMD ["/app/healthcheck.sh"]
ENTRYPOINT ["/app/entrypoint.sh"]
