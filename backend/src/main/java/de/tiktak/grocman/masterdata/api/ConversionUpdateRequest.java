package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Factor;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.UnitConversion;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/unit-conversions/{id}}: replaces units, factor and note; the scope stays.
 *
 * @param factor greater than 0, at most 12 digits before and 6 after the decimal point
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record ConversionUpdateRequest(@NotNull Long fromUnitId, @NotNull Long toUnitId,
        @NotNull @Positive @Factor BigDecimal factor,
        @Nullable @Size(max = UnitConversion.NOTE_MAX_LENGTH) @StorableText String note, @Nullable Long version) {
}
