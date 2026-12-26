package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The order of the product groups that applies (FM-L-3, W10.3): all groups, active or not, in order.
 *
 * @param store the store asked for; absent for the default order
 * @param own {@code true} when the store has an own order, {@code false} when the default order applies
 */
public record ProductGroupOrderResponse(@Nullable Ref store, Boolean own,
        List<ProductGroupPositionResponse> productGroups) {
}
