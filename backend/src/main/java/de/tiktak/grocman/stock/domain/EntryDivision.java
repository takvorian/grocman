package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The one place where a part of a stock entry becomes an entry of its own (FM-BK-10, FM-BK-11, FM-BK-13). The whole
 * amount taken at once changes the entry itself; a part reduces it and creates an entry, which inherits product,
 * barcode, store and note, but not the number of an import: that names the entry imported. What else a part keeps is
 * in its content, which the booking type makes from that of the entry.
 *
 * <p>The content of a part has an amount of its own, so a state change (FM-ST-4) hands over its yield, state and price
 * without anything to add here. A result that can round to 0 is checked by its booking type, which answers with an
 * error at the field: a part without an amount is a defect here.
 *
 * @param entry locked, in stock, with at least the sum of the parts ({@link EntryAmounts})
 * @param parts at least one
 * @param kept content of what stays in the entry; its amount is ignored, {@link #rest} counts
 */
record EntryDivision(StockEntry entry, List<Part> parts, EntryContent kept) {

    /**
     * @param taken how much the entry loses, above 0
     * @param entered as the user entered it; {@code null}: "everything"
     * @param content of the part after the booking, with its amount, above 0: taking everything out of an entry
     *     is no division
     */
    record Part(BigDecimal taken, @Nullable EnteredAmount entered, EntryContent content) {

        Part {
            if (content.amount().signum() <= 0) {
                throw new IllegalArgumentException("A part of a stock entry needs an amount above 0, not "
                        + content.amount());
            }
        }
    }

    /** One part; the rest stays as it is. */
    static EntryDivision of(StockEntry entry, Part part) {
        return new EntryDivision(entry, List.of(part), entry.getContent());
    }

    /** What stays in the entry. */
    BigDecimal rest() {
        return parts.stream().map(Part::taken).reduce(entry.getContent().amount(), BigDecimal::subtract);
    }

    /** The entry itself becomes the only part. */
    boolean isWhole() {
        return parts.size() == 1 && rest().signum() == 0;
    }

    /** The entry first, then the new ones in the order of the parts. */
    List<EntryChange> toChanges() {
        if (isWhole()) {
            Part whole = parts.getFirst();
            return List.of(new EntryChange.Change(entry, whole.content(), whole.entered()));
        }
        List<EntryChange> changes = new ArrayList<>();
        changes.add(new EntryChange.Change(entry, kept.withAmount(rest()), null));
        parts.forEach(part -> changes.add(new EntryChange.Create(new NewStockEntry(entry.getProduct(), part.content(),
                entry.getStore(), entry.getProductBarcodeId(), entry.getNote(), null), entry.getContent(),
                part.entered())));
        return changes;
    }
}
