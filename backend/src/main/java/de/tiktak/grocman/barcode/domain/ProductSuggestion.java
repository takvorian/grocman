package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.NutritionValues;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * The suggestion for a new product (FM-BC-2), matched with the own units and product groups.
 *
 * @param contentText the content as the service states it, also when it could not be read
 * @param content {@code null} when the text has no amount in one of the own units
 * @param category the most specific one of the service
 * @param productGroup the own group most similar to a category
 * @param pictureAddress at the service; it is copied, never linked (FM-P-9)
 */
public record ProductSuggestion(String name, @Nullable String brand, @Nullable String contentText,
        @Nullable Amount content, @Nullable String category, @Nullable RecordRef productGroup,
        @Nullable Nutrition nutrition, @Nullable String pictureAddress, Source source) {

    /** An amount in an active unit of the installation. */
    public record Amount(BigDecimal amount, UnitSummary unit) {
    }

    /** Values for a reference amount (FM-NU-2), and what the service says they are for. */
    public record Nutrition(Amount reference, @Nullable StatedReference stated, NutritionValues values) {
    }

    /** D34 (b): what has to be named with the data and the picture. */
    public record Source(String service, @Nullable String productAddress, @Nullable Licence dataLicence,
            @Nullable Licence pictureLicence) {
    }
}
