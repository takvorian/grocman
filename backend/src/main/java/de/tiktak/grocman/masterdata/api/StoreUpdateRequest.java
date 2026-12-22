package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.validation.Colors;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.masterdata.domain.OrderedRecord;
import de.tiktak.grocman.masterdata.domain.Store;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/stores/{id}} (W10.1); the logo has its own endpoint and stays.
 *
 * @param color {@code #RRGGBB}, stored in upper case
 * @param receiptText text identifying the store on receipts (FM-L-4), one line, as when creating; blank is none
 * @param active {@code false} retires a store in use
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record StoreUpdateRequest(
        @Schema(maxLength = NamedRecord.NAME_MAX_LENGTH, description = NameLength.RULE) @NotNull String name,
        @Nullable @Size(max = OrderedRecord.DESCRIPTION_MAX_LENGTH) @StorableText String description,
        @NotNull @Pattern(regexp = Colors.PATTERN) String color,
        @Schema(maxLength = Store.RECEIPT_TEXT_MAX_LENGTH) @Nullable @StorableText String receiptText,
        @NotNull Boolean active, @Nullable Long version) {
}
