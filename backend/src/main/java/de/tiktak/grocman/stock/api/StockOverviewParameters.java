package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.stock.domain.StockOverviewFilter;
import de.tiktak.grocman.stock.domain.StockStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** The filter parameters of the stock overview (FM-S-5, W03.1); absent means "any", an unknown id matches nothing. */
public record StockOverviewParameters(
        @Schema(description = "Part of the product's name, ignoring case and accents, taken literally; or one of its "
                + "barcodes, complete.")
        @Size(max = StockOverviewParameters.TEXT_MAX_LENGTH) @Nullable String q,
        @Schema(description = "Only this product. A product without stock is found only with a status it has.")
        @Nullable Long productId,
        @Schema(description = "Only this entry; one that is used up is not found (GET /stock-entries/{id} has it).")
        @Nullable Long stockEntryId,
        @Schema(description = "Only entries at this location.") @Nullable Long locationId,
        @Schema(description = "Only entries at locations of this type.") @Nullable LocationType locationType,
        @Schema(description = "Only products of this product group.") @Nullable Long productGroupId,
        @Schema(description = "Only entries in one of these states; repeatable.")
        @Size(max = StockOverviewParameters.IDS_MAX_SIZE) @Nullable List<@NotNull Long> stateId,
        @Schema(description = "true: only entries without a state (fresh), which is what recipes and consumption take "
                + "unless a state is asked for; together with stateId entries without a state or in one of those "
                + "states. false or absent: no restriction.") @Nullable Boolean withoutState,
        @Schema(description = "Only entries bought at this store.") @Nullable Long storeId,
        @Schema(description = "Only products with at least one of these tags; repeatable.")
        @Size(max = StockOverviewParameters.IDS_MAX_SIZE) @Nullable List<@NotNull Long> keyId,
        @Schema(description = "Only what has at least one of these; repeatable. A status of a product (BELOW_MIN, "
                + "OUT_OF_STOCK) keeps all its entries. Products without stock are shown only when they have a status "
                + "named here (a dish never has "
                + "one), and never together with a filter on entries (entry, location, type, state, store).")
        @Size(max = StockOverviewParameters.STATUS_MAX_SIZE) @Nullable List<@NotNull StockStatus> status) {

    static final int TEXT_MAX_LENGTH = 100;
    static final int IDS_MAX_SIZE = 100;
    static final int STATUS_MAX_SIZE = 20;

    StockOverviewFilter toFilter() {
        return new StockOverviewFilter(q, productId, stockEntryId, locationId, locationType, productGroupId,
                setOf(stateId), Boolean.TRUE.equals(withoutState), storeId, setOf(keyId), setOf(status));
    }

    private static <T> Set<T> setOf(@Nullable List<T> values) {
        return values == null ? Set.of() : Set.copyOf(values);
    }
}
