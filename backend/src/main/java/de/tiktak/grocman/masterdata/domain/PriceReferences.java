package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/** The records a {@link PriceDraft} names. */
record PriceReferences(@Nullable Store store, Unit packUnit, @Nullable ProductBarcode barcode) {
}
