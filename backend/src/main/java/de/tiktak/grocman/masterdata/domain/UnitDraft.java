package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import org.jspecify.annotations.Nullable;

/**
 * The state of a unit as entered (W07.1), for creating and replacing it.
 *
 * @param name unique ignoring case and accents
 * @param abbreviation unique ignoring case and accents; shown next to every amount
 * @param decimals decimal places shown, {@value Unit#MIN_DECIMALS} to {@value Unit#MAX_DECIMALS}
 * @param active an inactive unit is no longer offered for selection; amounts in it keep working
 */
public record UnitDraft(String name, String namePlural, String abbreviation, UnitKind kind, int decimals,
        @Nullable String description, boolean active) {
}
