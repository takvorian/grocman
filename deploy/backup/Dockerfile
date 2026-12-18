# GrocMan backup image: the MariaDB image (for its client tools) plus deploy/backup/backup.sh.
# It never starts a database server. On a server it shares its layers with grocman-db.
#   docker build -t grocman-backup:local deploy/backup
# Optional build arguments for CI: VERSION, REVISION (git commit), CREATED (RFC 3339 time).
#
# The base image declares /var/lib/mysql as a volume, which a derived image cannot remove: the Compose file mounts
# a tmpfs there; a plain "docker run" needs --tmpfs /var/lib/mysql to avoid an anonymous volume.
# /backup is deliberately not declared as a volume: an anonymous volume would hide a forgotten mount and lose the
# dumps with the container. The script refuses to dump when no volume is mounted at /backup.

FROM mariadb:12.3

ARG VERSION=dev
ARG REVISION=
ARG CREATED=
# Overrides every label of the base image that describes MariaDB instead of this image; base.name names the real
# base (the MariaDB image itself names Ubuntu there).
LABEL org.opencontainers.image.title="GrocMan backup" \
      org.opencontainers.image.description="Daily database dump for GrocMan (GMS - Grocery Management System)" \
      org.opencontainers.image.authors="takvorian" \
      org.opencontainers.image.documentation="https://github.com/takvorian/grocman/blob/main/docs/en/operations.md" \
      org.opencontainers.image.source="https://github.com/takvorian/grocman" \
      org.opencontainers.image.url="https://github.com/takvorian/grocman" \
      org.opencontainers.image.licenses="GPL-3.0-or-later" \
      org.opencontainers.image.vendor="takvorian" \
      org.opencontainers.image.version="${VERSION}" \
      org.opencontainers.image.revision="${REVISION}" \
      org.opencontainers.image.created="${CREATED}" \
      org.opencontainers.image.base.name="docker.io/library/mariadb:12.3"

# Same defaults as deploy/docker-compose.yml; MYSQL_PWD has none and must be passed.
ENV BACKUP_TIME=03:00 \
    BACKUP_KEEP_DAYS=14 \
    TZ=Europe/Berlin

RUN mkdir -m 700 /backup
COPY --chmod=755 backup.sh /usr/local/bin/backup

# Interval 60 s, three failures in a row make the container unhealthy (see "backup health").
HEALTHCHECK --interval=60s --timeout=10s --start-period=60s --retries=3 CMD ["backup", "health"]

# The script is PID 1 and handles SIGTERM itself (stops within a second, removes partial dumps).
ENTRYPOINT ["/usr/local/bin/backup"]
CMD ["schedule"]
