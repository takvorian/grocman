package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.importing.domain.StockReferences.StockedProduct;
import de.tiktak.grocman.stock.domain.StockEntry;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code stock}: what Grocy says about a stock entry in the terms of GrocMan. Nothing is proposed for what it
 * does not say.
 */
final class StockFields {

    private final StageReport report;
    private final StockReferences references;
    private int withoutPrice;
    private int withoutStore;

    StockFields(StageReport report, StockReferences references) {
        this.report = report;
        this.references = references;
    }

    /** D35: a product that never expires has no due date. */
    @Nullable LocalDate dueDate(GrocyStockRow row, StockedProduct product, SourceRef ref) {
        LocalDate date = date(row, StockDate.DUE_DATE, ref);
        if (date != null && product.neverExpires()) {
            report.say(ref, ImportMessageCode.STOCK_DUE_DATE_DROPPED, ImportArgument.text(date.toString()));
            return null;
        }
        return date;
    }

    @Nullable LocalDate date(GrocyStockRow row, StockDate property, SourceRef ref) {
        if (!row.isUsable(property)) {
            report.say(ref, ImportMessageCode.STOCK_DATE_NOT_USABLE, property.label(),
                    ImportArgument.text(row.sent(property)));
        }
        return row.date(property);
    }

    /** Of one unit of Grocy; 0 says that nobody knows it. */
    @Nullable BigDecimal price(GrocyStockRow row, SourceRef ref) {
        BigDecimal price = row.row().number("price");
        if (price == null) {
            return null;
        }
        if (price.signum() == 0) {
            withoutPrice++;
            return null;
        }
        if (price.signum() < 0) {
            sayPriceNotUsable(row, ref);
            return null;
        }
        return price;
    }

    void sayPriceNotUsable(GrocyStockRow row, SourceRef ref) {
        BigDecimal price = row.row().number("price");
        report.say(ref, ImportMessageCode.STOCK_PRICE_NOT_USABLE,
                ImportArgument.number(price == null ? BigDecimal.ZERO : price));
    }

    @Nullable Long store(GrocyStockRow row) {
        long number = row.row().reference("shopping_location_id").orElse(0);
        Long store = references.storeIds().get(number);
        if (number != 0 && store == null) {
            withoutStore++;
        }
        return store;
    }

    /** @param say whether it is taken over: later the note is the user's */
    @Nullable String note(GrocyStockRow row, SourceRef ref, boolean say) {
        String sent = row.row().text("note");
        if (sent == null) {
            return null;
        }
        if (row.row().holdsKey()) {
            say(say, ref, ImportMessageCode.STOCK_NOTE_HOLDS_KEY);
            return null;
        }
        String storable = LogText.storable(sent);
        say(say && storable.length() < sent.length(), ref, ImportMessageCode.STOCK_NOTE_CHARACTERS_REMOVED);
        String note = UniqueNames.displayName(storable);
        if (note.length() > StockEntry.NOTE_MAX_LENGTH) {
            say(say, ref, ImportMessageCode.STOCK_NOTE_SHORTENED, ImportArgument.number(StockEntry.NOTE_MAX_LENGTH));
            note = UniqueNames.displayName(LogText.cut(note, StockEntry.NOTE_MAX_LENGTH));
        }
        return note.isEmpty() ? null : note;
    }

    private void say(boolean say, SourceRef ref, ImportMessageCode code, ImportArgument... arguments) {
        if (say) {
            report.say(ref, code, arguments);
        }
    }

    int withoutPrice() {
        return withoutPrice;
    }

    int withoutStore() {
        return withoutStore;
    }
}
