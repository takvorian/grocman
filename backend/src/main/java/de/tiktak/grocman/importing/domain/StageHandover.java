package de.tiktak.grocman.importing.domain;

import org.jspecify.annotations.Nullable;

/** What one stage leaves for the next ones of the same run or preview. */
final class StageHandover {

    private @Nullable ImportedBasics basics;
    private @Nullable ProductPlan products;

    void leave(ImportedBasics planned) {
        basics = planned;
    }

    void leave(ProductPlan planned) {
        products = planned;
    }

    /** What becomes of the products; {@code null} when their stage was not part of the run or preview. */
    @Nullable ProductPlan products() {
        return products;
    }

    /** @throws IllegalStateException when the first stage was not part of the run or preview */
    ImportedBasics basics() {
        if (basics == null) {
            throw new IllegalStateException("The basic master data come first");
        }
        return basics;
    }
}
