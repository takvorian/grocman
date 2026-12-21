package de.tiktak.grocman.setting.domain;

import java.time.Instant;
import java.time.ZoneId;

/** Technical facts about the running server (API-SYS). */
public record SystemInfo(String version, DatabaseInfo database, Instant serverTime, ZoneId defaultTimeZone) {
}
