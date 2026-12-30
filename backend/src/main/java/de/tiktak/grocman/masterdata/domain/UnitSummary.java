package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;

/**
 * What a client needs to show an amount in a unit (API-C-8, FM-U-8): name, plural, abbreviation and the decimal
 * places shown. Every reference to a unit carries it, so that no client has to load the unit for it.
 *
 * @param active whether the unit is offered for new input; an inactive unit still converts (FM-U-3)
 */
public record UnitSummary(long id, String name, String namePlural, String abbreviation, int decimals,
        UnitKind kind, boolean active) {

    public static UnitSummary of(Unit unit) {
        return new UnitSummary(unit.getId(), unit.getName(), unit.getNamePlural(), unit.getAbbreviation(),
                unit.getDecimals(), unit.getKind(), unit.isActive());
    }
}
