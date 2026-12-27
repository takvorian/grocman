package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/**
 * The result of a {@link ConversionSum}.
 *
 * @param amount added up exactly, rounded once, half up, to 4 decimal places
 * @param complete {@code false}: a part does not convert and is not counted (FM-U-4)
 */
public record ConvertedSum(BigDecimal amount, boolean complete) {
}
