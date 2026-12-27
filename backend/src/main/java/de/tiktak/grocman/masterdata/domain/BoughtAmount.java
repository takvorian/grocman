package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * An amount of a product as it is bought.
 *
 * @param store where, as far as known
 * @param barcode the package it is bought in, as far as known
 */
public record BoughtAmount(Product product, @Nullable Store store, BigDecimal amount, Unit unit,
        @Nullable ProductBarcode barcode) {
}
