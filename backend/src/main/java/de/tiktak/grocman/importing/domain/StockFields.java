package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.stock.domain.KnownStock;
import de.tiktak.grocman.stock.domain.StockEntry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code stock}: what Grocy says about a stock entry in the terms of GrocMan. Nothing is proposed for what it
 * does not say.
 */
final class StockFields {

    private static final String NOTE = "note";

    private final StageReport report;
    private final StockReferences references;
    private final Set<Long> withoutPrice = new HashSet<>();
    private final Set<Long> withoutStore = new HashSet<>();

    StockFields(StageReport report, StockReferences references) {
        this.report = report;
        this.references = references;
    }

    /** D35: a product that never expires has no due date. */
    @Nullable LocalDate dueDate(StockPlan.Item item) {
        LocalDate date = date(item, StockDate.DUE_DATE);
        if (date != null && item.product().neverExpires() && item.row().isUsable(StockDate.DUE_DATE)) {
            report.say(item.ref(), ImportMessageCode.STOCK_DUE_DATE_DROPPED, ImportArgument.date(date));
            return null;
        }
        return date;
    }

    /** What cannot be read changes nothing: an entry that is there keeps its day, a new one has none. */
    @Nullable LocalDate date(StockPlan.Item item, StockDate property) {
        if (item.row().isUsable(property)) {
            return item.row().date(property);
        }
        sayNotUsable(item, property.label(), property.column());
        KnownStock entry = item.entry();
        return entry == null ? null : switch (property) {
            case DUE_DATE -> entry.dueDate();
            case PURCHASED_ON -> entry.purchasedOn();
            case OPENED_ON -> entry.openedOn();
        };
    }

    /** {@code false} for a new entry of which it cannot be read. */
    boolean opened(StockPlan.Item item) {
        Boolean opened = item.row().opened();
        if (opened != null) {
            return opened;
        }
        if (item.entry() == null) {
            say(item, GrocyStockRow.OPEN, ImportMessageCode.STOCK_OPENED_ABSENT,
                    ImportMessageCode.STOCK_OPENED_NOT_READABLE);
            return false;
        }
        sayNotUsable(item, label("OPENED"), GrocyStockRow.OPEN);
        return item.entry().opened();
    }

    /** The day alone says nothing: Grocy keeps it when an opening is undone. */
    @Nullable LocalDate openedOn(StockPlan.Item item, boolean opened) {
        if (item.row().opened() == null) {
            return item.entry() == null ? null : item.entry().openedOn();
        }
        return opened ? date(item, StockDate.OPENED_ON) : null;
    }

    /** Whether Grocy has a price or says that there is none. */
    boolean isPriceUsable(GrocyStockRow row) {
        BigDecimal price = row.row().number(GrocyStockRow.PRICE);
        return price == null ? row.isNone(GrocyStockRow.PRICE) : price.signum() >= 0;
    }

    /** Of one unit of Grocy; 0 says that nobody knows it. */
    @Nullable BigDecimal price(StockPlan.Item item) {
        BigDecimal price = item.row().row().number(GrocyStockRow.PRICE);
        if (!isPriceUsable(item.row())) {
            sayPriceNotUsable(item);
            return null;
        }
        if (price != null && price.signum() == 0) {
            withoutPrice.add(item.row().id());
            return null;
        }
        return price;
    }

    void sayPriceNotUsable(StockPlan.Item item) {
        sayNotUsable(item, label("PRICE"), GrocyStockRow.PRICE);
    }

    @Nullable Long store(StockPlan.Item item) {
        if (!item.row().isReferenceReadable(GrocyStockRow.STORE)) {
            sayNotUsable(item, label("STORE"), GrocyStockRow.STORE);
            return item.entry() == null ? null : item.entry().storeId();
        }
        long number = item.row().row().reference(GrocyStockRow.STORE).orElse(0);
        Long store = references.storeIds().get(number);
        if (number != 0 && store == null) {
            withoutStore.add(item.row().id());
        }
        return store;
    }

    /** For an entry of which Grocy does not say where it is. */
    void sayLocationKept(StockPlan.Item item) {
        if (!item.row().isReferenceReadable(GrocyStockRow.LOCATION)) {
            sayNotUsable(item, label("LOCATION"), GrocyStockRow.LOCATION);
        }
    }

    private static ImportArgument label(String value) {
        return ImportArgument.key("server.import.stockValue." + value);
    }

    private void sayNotUsable(StockPlan.Item item, ImportArgument label, String column) {
        if (item.entry() == null) {
            say(item, column, ImportMessageCode.STOCK_VALUE_ABSENT, ImportMessageCode.STOCK_VALUE_NOT_USABLE, label);
        } else {
            say(item, column, ImportMessageCode.STOCK_VALUE_KEPT_ABSENT, ImportMessageCode.STOCK_VALUE_KEPT, label);
        }
    }

    /** What is there is quoted, after the other arguments; what is not is said to be missing. */
    private void say(StockPlan.Item item, String column, ImportMessageCode absent, ImportMessageCode present,
            ImportArgument... arguments) {
        if (item.row().isAbsent(column)) {
            report.say(item.ref(), absent, arguments);
            return;
        }
        BigDecimal number = item.row().row().number(column);
        ImportArgument sent = number == null ? ImportArgument.text(item.row().sent(column))
                : ImportArgument.number(number);
        report.say(item.ref(), present,
                Stream.concat(Stream.of(arguments), Stream.of(sent)).toArray(ImportArgument[]::new));
    }

    /** Only what is below 0 needs it, and the product has nothing below 0; else the row would have been left out. */
    void sayStockIdNotReadable(StockPlan.Item item) {
        if (item.row().isStockIdUnreadable()) {
            report.sayNotReadable(item.ref(), item.row().row(), GrocyStockRow.STOCK_ID);
        }
    }

    /** Taken over by a new entry only: later the note is the user's. */
    @Nullable String note(StockPlan.Item item) {
        GrocyStockRow row = item.row();
        SourceRef ref = item.ref();
        boolean say = item.entry() == null;
        if (row.row().isUnreadableText(NOTE)) {
            sayNotUsable(item, label("NOTE"), NOTE);
            return item.entry() == null ? null : item.entry().note();
        }
        String sent = row.row().text(NOTE);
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

    /** The row is not imported after all. */
    void leftOut(StockPlan.Item item) {
        withoutPrice.remove(item.row().id());
        withoutStore.remove(item.row().id());
    }

    int withoutPrice() {
        return withoutPrice.size();
    }

    int withoutStore() {
        return withoutStore.size();
    }
}
