package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/products/{id}} (W04.2): replaces every field; the picture has its own endpoint and stays.
 *
 * @param labelText short text for the label (FM-QR-3), one line of at most 100 characters; absent: the name
 * @param parentProductId a product that is no child itself (FM-P-2)
 * @param purchaseUnitId absent: bought in the stock unit; {@code consumeUnitId} likewise
 * @param quickConsumeAmount in the stock unit; {@code minStockAmount} too, only above 0 with {@code stockTracked}
 * @param tareWeight in grams, proposed when no container type is chosen (FM-CT-2)
 * @param neverExpires the product has no due date (D35): then {@code defaultDueDays}, {@code dueDaysAfterOpen},
 *     {@code dueDaysAfterFreezing} and {@code dueDaysAfterThawing} must be absent and {@code chillMode} must not be
 *     {@code DAYS_BEFORE_DUE} (400 {@code NEVER_EXPIRES} on the field)
 * @param defaultDueDays days, like all of the shelf life; absent: no proposal
 * @param chillDays required unless {@code chillMode} is {@code NONE}
 * @param nutrition absent: no nutrition table
 * @param keyIds the tags (FM-K-4): keys of key types with usage {@code PRODUCT}, each once, at most
 *     {@value Product#MAX_KEYS}
 * @param active {@code false} retires a product in use (FM-P-8)
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record ProductUpdateRequest(
        @Schema(maxLength = Product.NAME_MAX_LENGTH, description = NameLength.RULE) @NotNull String name,
        @Nullable @Size(max = Product.DESCRIPTION_MAX_LENGTH) @StorableText String description,
        @NotNull ProductKind kind,
        @Schema(maxLength = Product.LABEL_TEXT_MAX_LENGTH) @Nullable @StorableText String labelText,
        @NotNull Boolean active,
        @Nullable Long productGroupId, @Nullable Long parentProductId, @NotNull Long stockUnitId,
        @Nullable Long purchaseUnitId, @Nullable Long consumeUnitId, @Nullable Long defaultContainerTypeId,
        @Nullable Long defaultLocationId, @Nullable Long consumeLocationId, @Nullable Long defaultStoreId,
        @NotNull Boolean stockTracked,
        @NotNull Boolean checkStockInRecipes,
        @NotNull Boolean freezable,
        @NotNull Boolean openedCountsAsMissing,
        @NotNull Boolean moveOnOpen,
        @Nullable @Positive @Amount BigDecimal quickConsumeAmount,
        @Nullable @PositiveOrZero @Amount BigDecimal minStockAmount,
        @Nullable @PositiveOrZero @Amount BigDecimal tareWeight,
        @NotNull DueType dueType,
        @NotNull Boolean neverExpires,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer defaultDueDays,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer dueDaysAfterOpen,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer dueDaysAfterFreezing,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer dueDaysAfterThawing,
        @NotNull ChillMode chillMode,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer chillDays,
        @Nullable @Valid NutritionRequest nutrition,
        @ArraySchema(uniqueItems = true) @NotNull @Size(max = Product.MAX_KEYS) List<@NotNull Long> keyIds,
        @Nullable Long version) {
}
