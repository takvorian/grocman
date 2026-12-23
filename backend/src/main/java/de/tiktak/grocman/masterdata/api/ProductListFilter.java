package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.ProductFilter;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

/** The filter parameters of the product list and its export (W03, W06, W27.1); absent means "any". */
public record ProductListFilter(
        @Schema(description = "Part of the name, ignoring case and accents, taken literally.")
        @Size(max = MasterDataApi.TEXT_FILTER_MAX_LENGTH) @Nullable String q,
        @Schema(description = "Only active (true) or only inactive (false) products.") @Nullable Boolean active,
        @Schema(description = "Only products of this kind.") @Nullable ProductKind kind,
        @Schema(description = "Only products of this product group.") @Nullable Long productGroupId,
        @Schema(description = "Only the children of this product.") @Nullable Long parentProductId,
        @Schema(description = "Only products without (true) or with (false) a parent.") @Nullable Boolean topLevel,
        @Schema(description = "Only products with this tag.") @Nullable Long keyId,
        @Schema(description = "Only products with this default location.") @Nullable Long locationId,
        @Schema(description = "Only products with this default store.") @Nullable Long storeId,
        @Schema(description = "Only products whose stock is (true) or is not (false) tracked.")
        @Nullable Boolean stockTracked,
        @Schema(description = "Only products with (true) or without (false) a barcode.") @Nullable Boolean hasBarcode,
        @Schema(description = "Only products created on or after this day in the time zone of the installation.")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate createdSince) {

    ProductFilter toFilter() {
        return new ProductFilter(q, active, kind, productGroupId, parentProductId, topLevel, keyId, locationId,
                storeId, stockTracked, hasBarcode, createdSince);
    }
}
