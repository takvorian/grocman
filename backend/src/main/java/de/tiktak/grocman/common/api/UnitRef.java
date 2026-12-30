package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.domain.UnitKind;

/**
 * Reference to a unit (API-C-8): number and name like every reference, plus what a client needs to show an amount in
 * it without loading the unit (FM-U-8): plural, abbreviation ("500 g"), decimal places shown, and what the
 * unit measures.
 */
public record UnitRef(Long id, String name, String namePlural, String abbreviation, Integer decimals,
        UnitKind kind) {
}
