package de.tiktak.grocman.settings.api;

import java.time.Instant;

/**
 * Response of {@code GET /api/v1/system/info} (API-SYS).
 *
 * @param version application version from the build
 * @param databaseProduct database product name, e.g. {@code MariaDB}
 * @param databaseVersion database version as reported by the driver
 * @param serverTime current server time (UTC)
 * @param defaultTimeZone default time zone of the household (Q-NF-5), e.g. {@code Europe/Berlin}
 */
public record SystemInfoResponse(String version, String databaseProduct, String databaseVersion, Instant serverTime,
        String defaultTimeZone) {
}
