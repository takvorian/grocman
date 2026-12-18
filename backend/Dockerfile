# GrocMan runtime image (E3): one image with backend, web UI and (later) the APK download.
#
# The jar is built outside Docker, then copied in:
#   cd backend && ./gradlew bootJar && docker build -t grocman:local .
# CI can pass the directory that holds the jar: docker build --build-arg JAR_DIR=<dir> .
# The build context is backend/; .dockerignore lets only the jar through.

ARG JRE_IMAGE=eclipse-temurin:25-jre-noble

# --- Stage 1: split the Spring Boot jar into layers (dependencies change less often than the application).
FROM ${JRE_IMAGE} AS layers
ARG JAR_DIR=build/libs
WORKDIR /work
COPY ${JAR_DIR}/*.jar ./
# Gradle's "build" also writes a "-plain" jar without dependencies; exactly one executable jar must remain.
RUN set -eu; \
    rm -f ./*-plain.jar; \
    count=$(ls ./*.jar | wc -l); \
    if [ "$count" -ne 1 ]; then echo "Expected exactly one Spring Boot jar, found $count" >&2; exit 1; fi; \
    java -Djarmode=tools -jar ./*.jar extract --layers --launcher --destination /work/extracted

# --- Stage 2: runtime.
FROM ${JRE_IMAGE}

LABEL org.opencontainers.image.title="GrocMan" \
      org.opencontainers.image.description="Household stock management (GMS - Grocery Management System)" \
      org.opencontainers.image.source="https://github.com/takvorian/grocman" \
      org.opencontainers.image.url="https://github.com/takvorian/grocman" \
      org.opencontainers.image.licenses="GPL-3.0" \
      org.opencontainers.image.vendor="takvorian"

# Overrides the "24.04" inherited from the Ubuntu base; CI passes the release version.
ARG VERSION=dev
LABEL org.opencontainers.image.version="${VERSION}"

ARG APP_UID=10001
RUN groupadd --system --gid ${APP_UID} grocman \
    && useradd --system --uid ${APP_UID} --gid grocman --home-dir /app --shell /usr/sbin/nologin grocman

WORKDIR /app
COPY --from=layers /work/extracted/dependencies/ ./
COPY --from=layers /work/extracted/spring-boot-loader/ ./
COPY --from=layers /work/extracted/snapshot-dependencies/ ./
COPY --from=layers /work/extracted/application/ ./

# Container-aware memory: the heap takes 75 % of the container's memory limit (set one in Compose).
# The time zone is deliberately not set: it is an application setting (Q-NF-5); the JVM runs in UTC.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError" \
    GROCMAN_PORT=8080

USER grocman
EXPOSE 8080

# Q-NF-4: the image has neither curl nor wget, so bash's /dev/tcp asks /actuator/health directly.
HEALTHCHECK --interval=30s --timeout=5s --start-period=180s --start-interval=5s --retries=3 \
    CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/${GROCMAN_PORT} && printf 'GET /actuator/health HTTP/1.0\\r\\nHost: localhost\\r\\n\\r\\n' >&3 && grep -q '\"status\":\"UP\"' <&3"]

# exec: the JVM becomes PID 1 and receives SIGTERM for a graceful shutdown.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher \"$@\"", "grocman"]
