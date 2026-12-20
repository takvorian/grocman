# GrocMan runtime image (E3): one image with backend, web UI and the app's APK download.
#
# Everything is built outside Docker (locally and in CI the same way, see docs/en/operations.md), then, from the
# repository root:
#   (cd web && npm ci && npm run build)                       -> web/dist
#   (cd android && ./gradlew assembleDebug)                   -> optional: the APK (CI: the signed release APK)
#   (cd backend && ./gradlew bootJar)                         -> backend/build/libs
#   sh scripts/build-image.sh --apk debug grocman:local       (docker build -f backend/Dockerfile ... .)
# The build context is the repository root; backend/Dockerfile.dockerignore lets only the jar, web/dist and the APKs
# through. Without web/dist the image still builds (with a warning); the backend then answers 404 there.
# APK chooses the APK: debug or release (missing: the build fails), none, or optional-debug (the default, for the
# test stack: the debug APK if one was built, else none). A release APK is never taken unless chosen.
# Optional build arguments for labels: VERSION, REVISION (git commit), CREATED (RFC 3339 time), SOURCE (repository
# URL), DOCUMENTATION (URL of the operations guide).

ARG JRE_IMAGE=eclipse-temurin:25-jre-noble

# --- Stage 1: split the Spring Boot jar into layers (dependencies change less often than the application) and put
# web UI and APK where the runtime stage expects them.
FROM ${JRE_IMAGE} AS layers
WORKDIR /work
# Copies the whole (filtered) context, so that missing files are reported below instead of as a COPY error.
COPY . context/
# Gradle's "build" also writes a "-plain" jar without dependencies; it is ignored.
RUN set -eu; \
    jars=$(find context/backend -name '*.jar' ! -name '*-plain.jar'); \
    count=$(printf '%s' "$jars" | grep -c . || true); \
    if [ "$count" -eq 0 ]; then \
        echo "ERROR: no Spring Boot jar in backend/build/libs. Run ./gradlew bootJar first." >&2; exit 1; \
    elif [ "$count" -gt 1 ]; then \
        echo "ERROR: more than one Spring Boot jar in backend/build/libs, keep only one:" >&2; \
        echo "$jars" >&2; exit 1; \
    fi; \
    java -Djarmode=tools -jar "$jars" extract --layers --launcher --destination /work/extracted
# An unsigned release build (app-release-unsigned.apk) never passes. Files 0644, directories 0755, whatever the host's
# modes are: the application reads them as another user than root, who owns them.
ARG APK=optional-debug
RUN set -eu; \
    mkdir -p /work/web /work/download; \
    if [ -f context/web/dist/index.html ]; then \
        cp -R context/web/dist/. /work/web/; \
    else \
        echo "WARNING: no web/dist/index.html: the image has no web UI. Run npm run build in web/ first." >&2; \
    fi; \
    outputs=context/android/app/build/outputs/apk; \
    case "$APK" in \
        debug|optional-debug) apk=$outputs/debug/app-debug.apk ;; \
        release) apk=$outputs/release/app-release.apk ;; \
        none) apk= ;; \
        *) echo "ERROR: APK must be debug, release, none or optional-debug, not $APK" >&2; exit 1 ;; \
    esac; \
    if [ -n "$apk" ] && [ -f "$apk" ]; then \
        cp "$apk" /work/download/grocman.apk; echo "APK: $apk"; \
    elif [ "$APK" = debug ] || [ "$APK" = release ]; then \
        echo "ERROR: APK=$APK, but ${apk#context/} is missing." >&2; exit 1; \
    else \
        echo "WARNING: no APK in the image (APK=$APK): /download/grocman.apk will answer 404." >&2; \
    fi; \
    find /work/web /work/download -type d -exec chmod 0755 {} +; \
    find /work/web /work/download -type f -exec chmod 0644 {} +

# --- Stage 2: runtime.
FROM ${JRE_IMAGE}

ARG VERSION=dev
ARG REVISION=
ARG CREATED=
ARG SOURCE=
ARG DOCUMENTATION=
# The version label overrides the "24.04" inherited from the Ubuntu base image.
LABEL org.opencontainers.image.title="GrocMan" \
      org.opencontainers.image.description="Household stock management (GMS - Grocery Management System)" \
      org.opencontainers.image.source="${SOURCE}" \
      org.opencontainers.image.url="${SOURCE}" \
      org.opencontainers.image.documentation="${DOCUMENTATION}" \
      org.opencontainers.image.licenses="GPL-3.0-or-later" \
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
# Web UI and APK change with every build, like the application; owned by root, read-only for the application.
COPY --from=layers /work/web/ ./web/
COPY --from=layers /work/download/ ./download/
COPY --from=layers /work/extracted/application/ ./

# Container-aware memory: the heap takes 60 % of the container's memory limit (set one in Compose); the rest is
# left for metaspace, threads and buffers.
# The time zone is deliberately not set: it is an application setting (Q-NF-5); the JVM runs in UTC.
# The port inside the container is fixed; publish it on the host with any port you like.
# E3: where the backend finds the web UI and the APK (delivery.domain.DeliverySettings).
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError" \
    GROCMAN_PORT=8080 \
    GROCMAN_WEB_DIR=/app/web \
    GROCMAN_APK_FILE=/app/download/grocman.apk

USER grocman
EXPOSE 8080

# Q-NF-4: the image has neither curl nor wget, so bash's /dev/tcp asks /actuator/health directly.
HEALTHCHECK --interval=30s --timeout=5s --start-period=180s --start-interval=5s --retries=3 \
    CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/${GROCMAN_PORT} && printf 'GET /actuator/health HTTP/1.0\\r\\nHost: localhost\\r\\n\\r\\n' >&3 && grep -q '\"status\":\"UP\"' <&3"]

# exec: the JVM becomes PID 1 and receives SIGTERM for a graceful shutdown.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher \"$@\"", "grocman"]
