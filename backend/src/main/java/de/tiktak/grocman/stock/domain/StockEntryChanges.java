package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.api.Patch;
import java.math.BigDecimal;

/**
 * Changes of a stock entry that are no booking (FM-S-2); absent = unchanged.
 *
 * @param containerTypeId choosing one sets its tare; clearing it leaves the tare
 * @param tareWeight wins over the tare of the container type
 */
public record StockEntryChanges(Patch<String> note, Patch<Long> containerTypeId, Patch<BigDecimal> tareWeight) {

    boolean isEmpty() {
        return !note.isPresent() && !containerTypeId.isPresent() && !tareWeight.isPresent();
    }
}
