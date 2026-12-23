package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.PrintItem;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/labels} (FM-QR-4).
 *
 * @param startPosition place of the first label on the first sheet, from 1, row by row
 * @param items printed in this order
 */
public record LabelPrintRequest(@NotNull Long formatId,
        @Schema(description = "Place of the first label on the first sheet, from 1, row by row; absent means 1.")
        @Nullable @Min(1) Integer startPosition,
        @NotEmpty @Size(max = PrintItem.MAX_ITEMS) List<@NotNull @Valid LabelItemRequest> items) {
}
