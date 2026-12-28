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
 * Body of {@code POST /api/v1/products} (FM-P-1, W05.2): only the name is always needed, and the stock unit when the
 * settings name none. What is absent gets its default: {@code FOOD}, active, stock tracked and checked in recipes,
 * freezable, {@code BEST_BEFORE} (it may expire), {@code NONE}; everything else stays empty.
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
 * @param barcodes barcodes created with the product (W05.3), at most {@value #MAX_BARCODES}; more can be added later
 * @param initialStock stock that is there already or was just bought (FM-P-6), at most {@value #MAX_INITIAL_STOCK}
 * @param initialStockBooking absent: a correction with the reason "initial stock", now
 * @param useDefaults absent or {@code true}: an absent stock unit and default location come from the settings
 *     {@code stock.defaultUnitId} and {@code stock.defaultLocationId}; {@code false}: absent means none (for a form
 *     that has shown the defaults already)
 */
public record ProductCreateRequest(
        @Schema(maxLength = Product.NAME_MAX_LENGTH, description = NameLength.RULE) @NotNull String name,
        @Nullable @Size(max = Product.DESCRIPTION_MAX_LENGTH) @StorableText String description,
        @Nullable ProductKind kind,
        @Schema(maxLength = Product.LABEL_TEXT_MAX_LENGTH) @Nullable @StorableText String labelText,
        @Nullable Boolean active,
        @Nullable Long productGroupId, @Nullable Long parentProductId, @Nullable Long stockUnitId,
        @Nullable Long purchaseUnitId, @Nullable Long consumeUnitId, @Nullable Long defaultContainerTypeId,
        @Nullable Long defaultLocationId, @Nullable Long consumeLocationId, @Nullable Long defaultStoreId,
        @Nullable Boolean stockTracked,
        @Nullable Boolean checkStockInRecipes,
        @Nullable Boolean freezable,
        @Nullable Boolean openedCountsAsMissing,
        @Nullable Boolean moveOnOpen,
        @Nullable @Positive @Amount BigDecimal quickConsumeAmount,
        @Nullable @PositiveOrZero @Amount BigDecimal minStockAmount,
        @Nullable @PositiveOrZero @Amount BigDecimal tareWeight,
        @Nullable DueType dueType,
        @Nullable Boolean neverExpires,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer defaultDueDays,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer dueDaysAfterOpen,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer dueDaysAfterFreezing,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer dueDaysAfterThawing,
        @Nullable ChillMode chillMode,
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer chillDays,
        @Nullable @Valid NutritionRequest nutrition,
        @ArraySchema(uniqueItems = true) @Nullable @Size(max = Product.MAX_KEYS) List<@NotNull Long> keyIds,
        @Nullable @Size(max = ProductCreateRequest.MAX_BARCODES) List<@NotNull @Valid BarcodeCreateRequest> barcodes,
        @Schema(description = "Stock entries booked with the product in one transaction, all or nothing (FM-P-6); "
                + "needs the permission STOCK_BOOK as well (else 403 and no product). Only here: neither patchProducts "
                + "nor the CSV import books stock.")
        @Nullable @Size(max = ProductCreateRequest.MAX_INITIAL_STOCK)
        List<@NotNull @Valid InitialStockLineRequest> initialStock,
        @Schema(description = "Absent: a correction with the reason 'initial stock', now. NOT_APPLICABLE without "
                + "initialStock.")
        @Nullable @Valid InitialStockBookingRequest initialStockBooking,
        @Nullable Boolean useDefaults) {

    /** Most barcodes of one creation. */
    static final int MAX_BARCODES = 100;
    /** Most stock entries of one creation. */
    static final int MAX_INITIAL_STOCK = 200;
}
