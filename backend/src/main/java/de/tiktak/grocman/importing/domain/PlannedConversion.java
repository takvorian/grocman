package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.ConversionDraft;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import org.jspecify.annotations.Nullable;

/** A conversion of a product that is saved together with the products ({@link ProductPlan#save}). */
final class PlannedConversion {

    private final ProductTarget product;
    private final @Nullable ConversionView replaced;
    private final ConversionDraft draft;
    private @Nullable Long id;

    /** @param replaced {@code null}: a new one */
    PlannedConversion(ProductTarget product, @Nullable ConversionView replaced, ConversionDraft draft) {
        this.product = product;
        this.replaced = replaced;
        this.draft = draft;
    }

    ProductTarget product() {
        return product;
    }

    @Nullable ConversionView replaced() {
        return replaced;
    }

    ConversionDraft draft() {
        return draft;
    }

    /** @param newId {@code null}: its product was refused, and nothing about it was changed */
    void saved(@Nullable Long newId) {
        id = newId;
    }

    @Nullable Long id() {
        return id;
    }
}
