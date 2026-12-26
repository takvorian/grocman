package de.tiktak.grocman.masterdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * The switches of a product (FM-P).
 *
 * @param stockTracked FM-P-3: {@code false} for salt, oil, …: no stock, no bookings, allowed in recipes
 * @param checkStockInRecipes whether recipes check its stock
 * @param freezable {@code false}: moving it to a freezer warns (FM-BK-12)
 * @param openedCountsAsMissing opened stock does not count towards the minimum stock (FM-S-3)
 * @param moveOnOpen opening moves the opened part to the consume location (FM-BK-10)
 */
@Embeddable
public record ProductBehaviour(
        @Column(nullable = false) boolean stockTracked,
        @Column(nullable = false) boolean checkStockInRecipes,
        @Column(nullable = false) boolean freezable,
        @Column(nullable = false) boolean openedCountsAsMissing,
        @Column(nullable = false) boolean moveOnOpen) {

    /** What a new product gets when nothing else is said (FM-P-1). */
    public static final ProductBehaviour DEFAULT = new ProductBehaviour(true, true, true, false, false);
}
