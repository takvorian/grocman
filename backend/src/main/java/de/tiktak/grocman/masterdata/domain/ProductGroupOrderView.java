package de.tiktak.grocman.masterdata.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The order of the product groups that applies (FM-L-3, W10.3): every product group, active or not.
 *
 * @param store the store asked for; {@code null} for the default order
 * @param own whether the store has an own order; {@code false} for the default order
 */
public record ProductGroupOrderView(@Nullable RecordRef store, boolean own, List<ProductGroupPosition> groups) {
}
