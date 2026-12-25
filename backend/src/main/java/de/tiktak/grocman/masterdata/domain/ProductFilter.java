package de.tiktak.grocman.masterdata.domain;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Filter of the product list (W03 to W06); {@code null} means "any".
 *
 * @param text part of the name, ignoring case and accents
 * @param active selection lists ask for {@code true} (FM-P-8)
 * @param parentProductId only the children of this product (FM-P-2)
 * @param topLevel {@code true}: only products without parent (the possible parents), {@code false}: only children
 * @param keyId only products with this tag (FM-K-4)
 * @param locationId only products whose default location it is
 * @param storeId only products whose default store it is
 * @param hasBarcode {@code false}: only products without any barcode (W27.1), {@code true}: only those with one
 * @param createdSince only products created on or after this day in the time zone of the installation (W27.1)
 */
public record ProductFilter(@Nullable String text, @Nullable Boolean active, @Nullable ProductKind kind,
        @Nullable Long productGroupId, @Nullable Long parentProductId, @Nullable Boolean topLevel,
        @Nullable Long keyId, @Nullable Long locationId, @Nullable Long storeId, @Nullable Boolean stockTracked,
        @Nullable Boolean hasBarcode, @Nullable LocalDate createdSince) {
}
