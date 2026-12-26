package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * One product of a bulk change (FM-P-7, W06.4) with its changed fields: absent = unchanged, {@code null} = cleared. The
 * fields are those of {@link ProductUpdateRequest}.
 *
 * @param version the version read
 * @param nutrition its changed values; {@code null} removes the nutrition table
 * @param keyIds all tags of the product (FM-K-4)
 */
public record ProductPatchRequest(@NotNull Long id, @NotNull Long version,
        @Schema(maxLength = Product.NAME_MAX_LENGTH, description = NameLength.RULE) Patch<@NotNull String> name,
        Patch<@Size(max = Product.DESCRIPTION_MAX_LENGTH) @StorableText String> description,
        Patch<@NotNull ProductKind> kind,
        @Schema(maxLength = Product.LABEL_TEXT_MAX_LENGTH) Patch<@StorableText String> labelText,
        Patch<@NotNull Boolean> active,
        Patch<Long> productGroupId, Patch<Long> parentProductId, Patch<@NotNull Long> stockUnitId,
        Patch<Long> purchaseUnitId, Patch<Long> consumeUnitId, Patch<Long> defaultContainerTypeId,
        Patch<Long> defaultLocationId, Patch<Long> consumeLocationId, Patch<Long> defaultStoreId,
        Patch<@NotNull Boolean> stockTracked,
        Patch<@NotNull Boolean> checkStockInRecipes,
        Patch<@NotNull Boolean> freezable,
        Patch<@NotNull Boolean> openedCountsAsMissing,
        Patch<@NotNull Boolean> moveOnOpen,
        Patch<@Positive @Amount BigDecimal> quickConsumeAmount,
        Patch<@PositiveOrZero @Amount BigDecimal> minStockAmount,
        Patch<@PositiveOrZero @Amount BigDecimal> tareWeight,
        Patch<@NotNull DueType> dueType,
        Patch<@NotNull Boolean> neverExpires,
        Patch<@PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer> defaultDueDays,
        Patch<@PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer> dueDaysAfterOpen,
        Patch<@PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer> dueDaysAfterFreezing,
        Patch<@PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer> dueDaysAfterThawing,
        Patch<@NotNull ChillMode> chillMode,
        Patch<@PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer> chillDays,
        Patch<@Valid NutritionPatchRequest> nutrition,
        Patch<@NotNull @Size(max = Product.MAX_KEYS) List<@NotNull Long>> keyIds) {
}
