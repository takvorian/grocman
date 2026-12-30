package de.tiktak.grocman.masterdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * The last price of a barcode as somebody typed it in (FM-P-4), and when: what the last price goes back to when the
 * purchases after it no longer count. It is remembered apart from the last price itself, because an amount of money
 * does not tell where it comes from.
 *
 * @param price {@code null}: the price was cleared by hand
 * @param day the day of the installation on which it was typed
 * @param afterPriceId the price entry of the barcode recorded last by then, 0 without one: of the purchases of the
 *     same day only the later ones replace it. The entry may be gone; its number still tells before from after.
 */
@Embeddable
record TypedPrice(
        @Column(name = "typed_price", precision = 12, scale = 4) @Nullable BigDecimal price,
        @Column(name = "typed_price_on") LocalDate day,
        @Column(name = "typed_after_price_id") Long afterPriceId) {

    /** A purchase recorded later replaces it, unless it was made on an earlier day. */
    boolean yieldsTo(ProductPrice purchase) {
        return purchase.getId() > afterPriceId && !purchase.getPriceDate().isBefore(day);
    }
}
