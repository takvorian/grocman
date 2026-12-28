package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import org.jspecify.annotations.Nullable;

/**
 * Filters of the unit list (W07.1); {@code null} means "any".
 *
 * @param search part of the name or the abbreviation, ignoring case and accents
 */
public record UnitFilter(@Nullable String search, @Nullable Boolean active, @Nullable UnitKind kind) {
}
