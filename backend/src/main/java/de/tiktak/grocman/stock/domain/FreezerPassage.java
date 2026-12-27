package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.Product;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** Whether stock gets into a freezer or out of one (FM-BK-12); what stays frozen is FROZEN. */
enum FreezerPassage {

    /** Outside freezers before and after. */
    NONE,
    FREEZING,
    /** In a freezer before and after, the same one or another: nothing happens. */
    FROZEN,
    THAWING;

    /** @param from {@code null}: it comes from outside, as with a purchase */
    static FreezerPassage between(@Nullable Location from, @Nullable Location to) {
        if (isFreezer(from)) {
            return isFreezer(to) ? FROZEN : THAWING;
        }
        return isFreezer(to) ? FREEZING : NONE;
    }

    private static boolean isFreezer(@Nullable Location location) {
        return location != null && location.getType() == LocationType.FREEZER;
    }

    /** The day it was frozen on, after a booking on {@code day}. */
    @Nullable LocalDate frozenOn(@Nullable LocalDate before, LocalDate day) {
        return switch (this) {
            case NONE, FROZEN -> before;
            case FREEZING -> day;
            case THAWING -> null;
        };
    }

    /** Whether the user has to be warned: the product is not meant for a freezer. */
    boolean isUnsuitableFor(Product product) {
        return this == FREEZING && !product.getBehaviour().freezable();
    }
}
