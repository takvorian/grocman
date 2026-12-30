package de.tiktak.grocman.importing.domain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** What one stage leaves for the next ones of the same run or preview. */
final class StageHandover {

    private @Nullable ImportedBasics basics;
    private @Nullable ProductPlan products;
    private @Nullable ProductConversions conversions;
    private final Map<String, List<GrocyRow>> tables = new HashMap<>();

    /** A table that several stages need: it is read once, so that all of them judge the same state. */
    List<GrocyRow> rows(GrocyClient grocy, String table) {
        return tables.computeIfAbsent(table, grocy::rows);
    }

    void leave(ImportedBasics planned) {
        basics = planned;
    }

    void leave(ProductPlan planned) {
        products = planned;
    }

    void leave(ProductConversions planned) {
        conversions = planned;
    }

    /** The conversions of the products after the import; {@code null} as for {@link #products}. */
    @Nullable ProductConversions conversions() {
        return conversions;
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
