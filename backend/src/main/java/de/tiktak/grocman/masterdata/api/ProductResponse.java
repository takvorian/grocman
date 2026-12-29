package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A product (FM-P, W04.2); the same in lists and alone, except for the warnings of {@code nutrition} and for
 * {@code initialStockBooking}.
 *
 * @param labelText short text for the label (FM-QR-3); absent: the name
 * @param pictureFileId picture of at most 1,024 px edge length (JPEG or PNG), read with
 *     {@code GET /api/v1/files/{id}} (FM-P-9)
 * @param purchaseUnit absent: the stock unit; {@code consumeUnit} likewise
 * @param stockTracked {@code false}: no stock and no bookings (FM-P-3)
 * @param quickConsumeAmount in the stock unit, like {@code minStockAmount}
 * @param tareWeight in grams
 * @param neverExpires the product has no due date (D35); {@code dueType} then has no effect
 * @param nutrition absent without nutrition table
 * @param keys the tags (FM-K-4)
 * @param createdAt when it was created; read-only (D74)
 * @param initialStockBooking only in the answer of the request that created it: the booking of its initial stock
 *     (FM-P-6); absent when none was booked
 */
public record ProductResponse(Long id, Long version, String name, @Nullable String description, ProductKind kind,
        @Nullable String labelText, @Nullable Long pictureFileId, Boolean active, @Nullable Ref productGroup,
        @Nullable Ref parentProduct, UnitRef stockUnit, @Nullable UnitRef purchaseUnit, @Nullable UnitRef consumeUnit,
        @Nullable Ref defaultContainerType, @Nullable Ref defaultLocation, @Nullable Ref consumeLocation,
        @Nullable Ref defaultStore, Boolean stockTracked, Boolean checkStockInRecipes, Boolean freezable,
        Boolean openedCountsAsMissing, Boolean moveOnOpen, @Nullable BigDecimal quickConsumeAmount,
        @Nullable BigDecimal minStockAmount, @Nullable BigDecimal tareWeight, DueType dueType, Boolean neverExpires,
        @Nullable Integer defaultDueDays, @Nullable Integer dueDaysAfterOpen, @Nullable Integer dueDaysAfterFreezing,
        @Nullable Integer dueDaysAfterThawing, ChillMode chillMode, @Nullable Integer chillDays,
        @Nullable NutritionResponse nutrition, List<ProductKeyResponse> keys, ProductUsageResponse usage,
        @Schema(description = "When the product was created. Set by the server, never changed.") Instant createdAt,
        @Schema(description = "Only in the answer of createProduct, and only when it booked initial stock.")
        @Nullable BookedInitialStockResponse initialStockBooking) {
}
