package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.PrintItem;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** A product and how many labels of it, in {@link LabelPrintRequest} and {@link PrintListAddRequest}. */
public record LabelItemRequest(@NotNull Long productId, @NotNull @Min(1) @Max(PrintItem.MAX_COPIES) Integer copies) {
}
