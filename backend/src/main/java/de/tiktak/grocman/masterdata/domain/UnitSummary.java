package de.tiktak.grocman.masterdata.domain;

/**
 * What a client needs to show an amount in a unit (API-C-8, FM-U-8): name, plural, abbreviation and the decimal
 * places shown. Every reference to a unit carries it, so that no client has to load the unit for it.
 */
public record UnitSummary(long id, String name, String namePlural, String abbreviation, int decimals) {

    static UnitSummary of(Unit unit) {
        return new UnitSummary(unit.getId(), unit.getName(), unit.getNamePlural(), unit.getAbbreviation(),
                unit.getDecimals());
    }
}
