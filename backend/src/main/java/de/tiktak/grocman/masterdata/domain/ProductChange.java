package de.tiktak.grocman.masterdata.domain;

import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * One product of a bulk change (FM-P-7).
 *
 * @param version the version the user read
 * @param newParentId the parent the change chooses, {@code null} when it chooses none: it is locked with the product
 * @param namedAmounts the amounts in the stock unit that the change names
 * @param change what the change makes of the product as it is stored
 */
public record ProductChange(long id, long version, @Nullable Long newParentId, NamedAmounts namedAmounts,
        UnaryOperator<ProductDraft> change) {
}
