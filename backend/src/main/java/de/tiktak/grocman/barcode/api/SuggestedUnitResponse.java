package de.tiktak.grocman.barcode.api;

/** The unit of a suggested amount, with what is needed to show the amount (API-C-8, FM-U-8). */
public record SuggestedUnitResponse(Long id, String name, String namePlural, String abbreviation, Integer decimals) {
}
