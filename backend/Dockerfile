# GrocMan runtime image (E3): one image with backend, web UI and (later) the APK download.
#
# The jar is built outside Docker and must be in backend/build/libs (locally and in CI):
#   cd backend && ./gradlew bootJar && docker build -t grocman:local .
# The build context is backend/; .dockerignore lets only build/libs/*.jar through.
# Optional build arguments for CI: VERSION, REVISION (git commit), CREATED (RFC 3339 time).

ARG JRE_IMAGE=eclipse-temurin:25-jre-noble

# --- Stage 1: split the Spring Boot jar into layers (dependencies change less often than the application).
FROM ${JRE_IMAGE} AS layers
WORKDIR /work
# Copies the whole (filtered) context, so that a missing jar is reported below instead of as a COPY error.
COPY . context/
# Gradle's "build" also writes a "-plain" jar without dependencies; it is ignored.
RUN set -eu; \
    jars=$(find context -name '*.jar' ! -name '*-plain.jar'); \
    count=$(printf '%s' "$jars" | grep -c . || true); \
    if [ "$count" -eq 0 ]; then \
        echo "ERROR: no Spring Boot jar in backend/build/libs. Run ./gradlew bootJar first." >&2; exit 1; \
    elif [ "$count" -gt 1 ]; then \
        echo "ERROR: more than one Spring Boot jar in backend/build/libs, keep only one:" >&2; \
        echo "$jars" >&2; exit 1; \
    fi; \
    java -Djarmode=tools -jar "$jars" extract --layers --launcher --destination /work/extracted

# --- Stage 2: runtime.
FROM ${JRE_IMAGE}

ARG VERSION=dev
ARG REVISION=
ARG CREATED=
# The version label overrides the "24.04" inherited from the Ubuntu base image.
LABEL org.opencontainers.image.title="GrocMan" \
      org.opencontainers.image.description="Household stock management (GMS - Grocery Management System)" \
      org.opencontainers.image.source="https://github.com/takvorian/grocman" \
      org.opencontainers.image.url="https://github.com/takvorian/grocman" \
      org.opencontainers.image.licenses="GPL-3.0-or-later" \
      org.opencontainers.image.vendor="takvorian" \
      org.opencontainers.image.version="${VERSION}" \
      org.opencontainers.image.revision="${REVISION}" \
      org.opencontainers.image.created="${CREATED}"

ARG APP_UID=10001
RUN groupadd --system --gid ${APP_UID} grocman \
    && useradd --system --uid ${APP_UID} --gid grocman --home-dir /app --shell /usr/sbin/nologin grocman

WORKDIR /app
COPY --from=layers /work/extracted/dependencies/ ./
COPY --from=layers /work/extracted/spring-boot-loader/ ./
COPY --from=layers /work/extracted/snapshot-dependencies/ ./
COPY --from=layers /work/extracted/application/ ./

# Container-aware memory: the heap takes 60 % of the container's memory limit (set one in Compose); the rest is
# left for metaspace, threads and buffers.
# The time zone is deliberately not set: it is an application setting (Q-NF-5); the JVM runs in UTC.
# The port inside the container is fixed; publish it on the host with any port you like.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError" \
    GROCMAN_PORT=8080

USER grocman
EXPOSE 8080

# Q-NF-4: the image has neither curl nor wget, so bash's /dev/tcp asks /actuator/health directly.
HEALTHCHECK --interval=30s --timeout=5s --start-period=180s --start-interval=5s --retries=3 \
    CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/${GROCMAN_PORT} && printf 'GET /actuator/health HTTP/1.0\\r\\nHost: localhost\\r\\n\\r\\n' >&3 && grep -q '\"status\":\"UP\"' <&3"]

# exec: the JVM becomes PID 1 and receives SIGTERM for a graceful shutdown.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher \"$@\"", "grocman"]
