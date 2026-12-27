package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The columns of the journal as CSV file, in their order (FM-BK-18, W21.2). The head of a column is the text
 * {@code server.stockJournal.column.<key>}.
 */
enum JournalColumn {
    TRANSACTION("transaction", StockTransactionView::id),
    OCCURRED_AT("occurredAt", StockTransactionView::occurredAt),
    /** Unambiguous also in the hour that the local time repeats when summer time ends. */
    OCCURRED_AT_UTC("occurredAtUtc", view -> view.occurredAt().toString()),
    TYPE("type", StockTransactionView::type),
    KEY("key", view -> name(view.key(), KeyTag::name)),
    PRODUCT("product", (_, row) -> row.product().name()),
    STATE_FROM("stateFrom", (_, row) -> name(row.stateFrom(), StateView::name)),
    STATE_TO("stateTo", (_, row) -> name(row.stateTo(), StateView::name)),
    AMOUNT("amount", (_, row) -> row.amount()),
    AMOUNT_OLD("amountOld", (_, row) -> row.amountOld()),
    AMOUNT_NEW("amountNew", (_, row) -> row.amountNew()),
    UNIT("unit", (_, row) -> row.unit().abbreviation()),
    ENTERED_AMOUNT("enteredAmount", (_, row) -> row.enteredAmount()),
    ENTERED_UNIT("enteredUnit", (_, row) -> name(row.enteredUnit(), UnitSummary::abbreviation)),
    VALUE("value", (_, row) -> row.value()),
    LOCATION_FROM("locationFrom", (_, row) -> name(row.locationFrom(), RecordRef::name)),
    LOCATION_TO("locationTo", (_, row) -> row.locationTo().name()),
    DUE_DATE_OLD("dueDateOld", (_, row) -> row.dueDateOld()),
    DUE_DATE_NEW("dueDateNew", (_, row) -> row.dueDateNew()),
    REFERENCE_TYPE("referenceType", StockTransactionView::referenceType),
    REFERENCE("reference", StockTransactionView::referenceId),
    NOTE("note", StockTransactionView::note),
    USER("user", StockTransactionView::userName),
    SOURCE("source", StockTransactionView::source),
    REVERSES("reverses", StockTransactionView::reversesTransactionId),
    REVERSED_BY("reversedBy", StockTransactionView::reversedByTransactionId);

    private final String key;
    private final BiFunction<StockTransactionView, StockTransactionView.Row, @Nullable Object> value;

    JournalColumn(String key, BiFunction<StockTransactionView, StockTransactionView.Row, @Nullable Object> value) {
        this.key = key;
        this.value = value;
    }

    JournalColumn(String key, Function<StockTransactionView, @Nullable Object> value) {
        this(key, (view, _) -> value.apply(view));
    }

    private static <T> @Nullable String name(@Nullable T shown, Function<T, String> name) {
        return shown == null ? null : name.apply(shown);
    }

    String key() {
        return key;
    }

    /** @param view a line of the journal: a transaction with one row */
    @Nullable Object of(StockTransactionView view) {
        return value.apply(view, view.rows().getFirst());
    }
}
