package de.tiktak.grocman.setting.domain;

/** Product name and version of the connected database as reported by the JDBC driver. */
public record DatabaseInfo(String productName, String productVersion) {
}
