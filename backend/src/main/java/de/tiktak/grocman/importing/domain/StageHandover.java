package de.tiktak.grocman.importing.domain;

import org.jspecify.annotations.Nullable;

/** What one stage leaves for the next ones of the same run or preview. */
final class StageHandover {

    private final boolean preview;
    private @Nullable ImportedBasics basics;
    private @Nullable ImportedProducts products;

    private StageHandover(boolean preview) {
        this.preview = preview;
    }

    static StageHandover ofPreview() {
        return new StageHandover(true);
    }

    static StageHandover ofRun() {
        return new StageHandover(false);
    }

    /** Whether the stages before have only planned what they leave; in a run it is saved. */
    boolean isPreview() {
        return preview;
    }

    void leave(ImportedBasics planned) {
        basics = planned;
    }

    void leave(ImportedProducts planned) {
        products = planned;
    }

    /** @throws IllegalStateException when the first stage was not part of the run or preview */
    ImportedBasics basics() {
        if (basics == null) {
            throw new IllegalStateException("The basic master data come first");
        }
        return basics;
    }

    /** {@code null} when the products were not part of the run or preview. */
    @Nullable ImportedProducts products() {
        return products;
    }
}
