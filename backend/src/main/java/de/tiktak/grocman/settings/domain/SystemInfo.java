package de.tiktak.grocman.settings.domain;

import java.time.Instant;
import java.time.ZoneId;

/** Technical facts about the running server (API-SYS). */
public record SystemInfo(String version, DatabaseInfo database, Instant serverTime, ZoneId defaultTimeZone) {
}
