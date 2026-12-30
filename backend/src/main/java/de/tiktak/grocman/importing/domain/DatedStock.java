package de.tiktak.grocman.importing.domain;

import java.util.Set;

/**
 * The products whose stock has a due date (D35): they do expire, whatever their days say.
 *
 * @param inGrocy their numbers in Grocy
 * @param inGrocMan their ids
 */
record DatedStock(Set<Long> inGrocy, Set<Long> inGrocMan) {

    boolean isDatedInGrocy(ProductTarget target) {
        return inGrocy.contains(target.record().row().id());
    }

    /**
     * Whether a product can be one that never expires. One that is already follows Grocy alone: stock with a due date
     * that GrocMan has beside it is the user's.
     */
    boolean allowsNever(ProductTarget target, boolean already) {
        return !isDatedInGrocy(target)
                && (already || target.stored() == null || !inGrocMan.contains(target.stored().id()));
    }
}
