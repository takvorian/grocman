package de.tiktak.grocman.label.api;

/** Reference to a unit with what a client needs to show an amount in it (API-C-8, FM-U-8). */
public record ScanUnitResponse(Long id, String name, String namePlural, String abbreviation, Integer decimals) {
}
