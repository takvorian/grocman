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
 * Body of {@code POST /api/v1/stores} (W10.1): the store is added without logo at the end of the order.
 *
 * @param name unique ignoring case and accents, at most 100 characters
 * @param description optional; blank is stored as none
 * @param color {@code #RRGGBB}, stored in upper case; the background when there is no logo (FM-L-2)
 * @param receiptText text in the header of a receipt that identifies the store (FM-L-4): one line (no line breaks or
 *     tabs, 400 {@code TEXT_NOT_SINGLE_LINE}), inner spaces stored collapsed, at most 100 characters as
 *     stored (checked by the service); blank is none, and then the name counts
 */
public record StoreCreateRequest(
        @Schema(maxLength = NamedRecord.NAME_MAX_LENGTH, description = NameLength.RULE) @NotNull String name,
        @Nullable @Size(max = OrderedRecord.DESCRIPTION_MAX_LENGTH) @StorableText String description,
        @NotNull @Pattern(regexp = Colors.PATTERN) String color,
        @Schema(maxLength = Store.RECEIPT_TEXT_MAX_LENGTH) @Nullable @StorableText String receiptText,
        @NotNull Boolean active) {
}
