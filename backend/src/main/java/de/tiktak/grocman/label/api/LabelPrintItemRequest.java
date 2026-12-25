package de.tiktak.grocman.label.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.label.domain.PrintItem;
import de.tiktak.grocman.masterdata.domain.Product;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * A product and how many labels of it, in {@link LabelPrintRequest}.
 *
 * @param labelText a label text not saved yet, for a preview only (W04.8)
 */
public record LabelPrintItemRequest(@NotNull Long productId,
        @NotNull @Min(1) @Max(PrintItem.MAX_COPIES) Integer copies,
        @Schema(maxLength = Product.LABEL_TEXT_MAX_LENGTH, description = "Only with preview=true: shown in place of "
                + "the product's label text, to try a text before it is saved; blank: the name is shown. Absent: the "
                + "stored text. Same rules as labelText of a product. Without preview: 400 LABEL_TEXT_UNSAVED.")
        @Nullable @StorableText String labelText) {
}
