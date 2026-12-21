package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * Filters of the conversion list (W07.2, W07.3); {@code null} means "any".
 *
 * @param unitId only conversions with this unit on either side
 */
public record ConversionFilter(@Nullable Long unitId, @Nullable ConversionScope scope) {
}
