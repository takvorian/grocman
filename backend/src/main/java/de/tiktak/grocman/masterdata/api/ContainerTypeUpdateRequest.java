package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/container-types/{id}} (W08.4): replaces every field but the position.
 *
 * @param tareWeight empty weight in grams, not negative
 * @param capacityAmount optional capacity, greater than 0; given exactly when {@code capacityUnitId} is
 * @param active {@code false} retires a container type that is in use
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record ContainerTypeUpdateRequest(
        @Schema(maxLength = ContainerType.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name,
        @NotNull @PositiveOrZero @Amount BigDecimal tareWeight,
        @Nullable @Positive @Amount BigDecimal capacityAmount, @Nullable Long capacityUnitId,
        @Nullable @Size(max = ContainerType.NOTE_MAX_LENGTH) @StorableText String note, @NotNull Boolean active,
        @Schema(description = "What happens when tareWeight changes. true: the entries in stock with the present tare "
                + "of this container type get the new one (getContainerTypeTareUse counts them); it needs the "
                + "permission STOCK_BOOK as well (else 403 and no change). Absent or false: only new assignments get "
                + "it. Entries with another tare keep it in any case. "
                + "409 CONCURRENT_MODIFICATION and no change when an entry with the present tare turned up meanwhile: "
                + "send it again. An entry booked or changed at the very same moment may keep the "
                + "present tare.")
        @Nullable Boolean stockEntriesFollow,
        @Nullable Long version) {
}
