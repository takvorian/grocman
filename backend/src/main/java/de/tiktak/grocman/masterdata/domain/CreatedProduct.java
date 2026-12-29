package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * A new product.
 *
 * @param initialStock {@code null}: none was booked
 */
public record CreatedProduct(ProductView product, @Nullable BookedInitialStock initialStock) {
}
