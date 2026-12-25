package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.common.api.Ref;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** What a barcode service knows about a product (FM-BC-2); every value can be changed before saving. */
public record ProductSuggestionResponse(String name, @Nullable String brand,
        @Schema(description = "The content as the service states it, e.g. 6 x 0,33 l.") @Nullable String contentText,
        @Schema(description = "The content read from contentText; absent when it has no known unit.")
        @Nullable SuggestedAmountResponse content,
        @Nullable String category,
        @Schema(description = "The product group most similar to the category.") @Nullable Ref productGroup,
        @Nullable SuggestedNutritionResponse nutrition,
        @Schema(description = "Address of the picture at the service. Never store or link it: after saving the "
                + "product, PUT /products/{id}/lookup-picture copies it.")
        @Nullable String pictureAddress,
        SuggestionSourceResponse source) {
}
