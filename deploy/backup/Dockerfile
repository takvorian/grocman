# GrocMan backup image: the MariaDB client tools of mariadb:12.3 plus deploy/backup/backup.sh.
# It never starts a database server.
#   docker build -t grocman-backup:local deploy/backup
# Optional build arguments for CI: VERSION, REVISION (git commit), CREATED (RFC 3339 time).
#
# The base image declares /var/lib/mysql as a volume, which a derived image cannot remove. The Compose file mounts
# a tmpfs there so that no anonymous volume is left behind.

FROM mariadb:12.3

ARG VERSION=dev
ARG REVISION=
ARG CREATED=
LABEL org.opencontainers.image.title="GrocMan backup" \
      org.opencontainers.image.description="Daily database dump for GrocMan (GMS - Grocery Management System)" \
      org.opencontainers.image.source="https://github.com/takvorian/grocman" \
      org.opencontainers.image.url="https://github.com/takvorian/grocman" \
      org.opencontainers.image.licenses="GPL-3.0-or-later" \
      org.opencontainers.image.vendor="takvorian" \
      org.opencontainers.image.version="${VERSION}" \
      org.opencontainers.image.revision="${REVISION}" \
      org.opencontainers.image.created="${CREATED}"

COPY --chmod=755 backup.sh /usr/local/bin/backup

# Interval 60 s, three failures in a row make the container unhealthy (see "backup health").
HEALTHCHECK --interval=60s --timeout=10s --start-period=60s --retries=3 CMD ["backup", "health"]

# The script is PID 1 and handles SIGTERM itself (stops within a second, removes partial dumps).
ENTRYPOINT ["/usr/local/bin/backup"]
CMD ["schedule"]
