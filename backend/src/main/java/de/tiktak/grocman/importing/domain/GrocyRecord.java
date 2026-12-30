package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.Unit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * A named record of Grocy with values GrocMan can store.
 *
 * @param key the name as GrocMan compares it
 * @param description {@code null}: none
 */
record GrocyRecord(SourceRef ref, String name, String key, @Nullable String description, boolean active,
        GrocyRow row) {

    static final int DESCRIPTION_MAX_LENGTH = Unit.DESCRIPTION_MAX_LENGTH;
    static final int PRODUCT_DESCRIPTION_MAX_LENGTH = Product.DESCRIPTION_MAX_LENGTH;
    static final String ACTIVE = "active";
    static final String FREEZER = "is_freezer";
    private static final String NAME = "name";
    private static final String DESCRIPTION = "description";
    private static final List<String> NUMBERS = List.of(ACTIVE, FREEZER);

    /**
     * The records of a table.
     *
     * @param rows all of them, also those that are left out
     */
    record Table(List<GrocyRecord> records, List<GrocyRow> rows) {

        /** The numbers of all rows. */
        Set<String> numbers() {
            return rows.stream().map(row -> Long.toString(row.id())).collect(Collectors.toSet());
        }
    }

    /**
     * How the rows of a table are read.
     *
     * @param maxLength longest description GrocMan stores
     * @param toText makes plain text of the description Grocy has
     * @param sayUnreadable says what cannot be read of a record that is taken over
     */
    private record Form(int maxLength, UnaryOperator<String> toText, Consumer<GrocyRecord> sayUnreadable) {
    }

    /**
     * Reads the records of a table; one that cannot be taken over is left out with a message, and what refers to it is
     * treated as if it had been deleted.
     */
    static Table read(ImportEntity entity, List<GrocyRow> rows, StageReport report) {
        return read(entity, rows, new Form(DESCRIPTION_MAX_LENGTH, UnaryOperator.identity(),
                record -> record.sayUnreadable(NUMBERS, List.of(), report)), report);
    }

    /**
     * The products: Grocy keeps their descriptions as HTML. What cannot be read is said by {@link ProductFields}, for
     * those that follow Grocy.
     */
    static Table readProducts(List<GrocyRow> rows, StageReport report) {
        return read(ImportEntity.PRODUCT, rows, new Form(PRODUCT_DESCRIPTION_MAX_LENGTH, HtmlText::plain,
                record -> { }), report);
    }

    private static Table read(ImportEntity entity, List<GrocyRow> rows, Form form, StageReport report) {
        List<GrocyRecord> records = new ArrayList<>();
        report.read(entity, rows.size());
        for (GrocyRow row : rows) {
            String name = UniqueNames.displayName(orEmpty(row.text(NAME)));
            SourceRef ref = SourceRef.of(entity, row.id(), name);
            String description = form.toText().apply(orEmpty(row.text(DESCRIPTION)));
            if (row.holdsKey() || row.holdsKey(description)) {
                report.say(ref, ImportMessageCode.KEY_IN_TEXT);
            } else if (name.length() > NamedRecord.NAME_MAX_LENGTH) {
                report.say(ref, ImportMessageCode.NAME_TOO_LONG, ImportArgument.number(NamedRecord.NAME_MAX_LENGTH));
            } else if (!isUsableName(name)) {
                report.say(ref, ImportMessageCode.NAME_NOT_USABLE);
            } else {
                GrocyRecord record = new GrocyRecord(ref, name, UniqueNames.comparisonKey(name),
                        storable(description, ref, form.maxLength(), report), row.flag(ACTIVE, true), row);
                records.add(record);
                form.sayUnreadable().accept(record);
                continue;
            }
            report.count(entity, Outcome.SKIPPED);
        }
        return new Table(records, rows);
    }

    /**
     * @param numbers the columns that are read as numbers
     * @param references those that name another row
     */
    void sayUnreadable(List<String> numbers, List<String> references, StageReport report) {
        Stream.of(Stream.of(DESCRIPTION).filter(row::isUnreadableText), numbers.stream().filter(row::isUnreadable),
                references.stream().filter(row::isUnreadableReference)).flatMap(Function.identity())
                .forEach(column -> report.say(ref, ImportMessageCode.VALUE_NOT_READABLE, ImportArgument.text(column),
                        ImportArgument.text(asSent(column))));
    }

    /** What the row has there, for a message. */
    String asSent(String column) {
        return Objects.requireNonNullElse(row.text(column), "?");
    }

    /** @param present the description GrocMan has: that counts when Grocy says nothing readable; empty is readable */
    @Nullable String descriptionOr(@Nullable String present) {
        return row.isUnreadableText(DESCRIPTION) ? present : description;
    }

    /** @param present whether the record GrocMan has is active: that counts when Grocy says nothing readable */
    boolean activeOr(boolean present) {
        return row.isUnreadable(ACTIVE) ? present : active;
    }

    private static String orEmpty(@Nullable String text) {
        return text == null ? "" : text;
    }

    private static boolean isUsableName(String name) {
        try {
            UniqueNames.requireValidName(NAME, name, NamedRecord.NAME_MAX_LENGTH);
            return true;
        } catch (ValidationException refused) {
            return false;
        }
    }

    private static @Nullable String storable(String sent, SourceRef ref, int maxLength, StageReport report) {
        String storable = LogText.storable(sent);
        if (storable.length() < sent.length()) {
            report.say(ref, ImportMessageCode.DESCRIPTION_CHARACTERS_REMOVED);
        }
        String text = UniqueNames.displayName(storable);
        if (text.length() > maxLength) {
            report.say(ref, ImportMessageCode.DESCRIPTION_SHORTENED, ImportArgument.number(maxLength));
            text = UniqueNames.displayName(LogText.cut(text, maxLength));
        }
        return text.isEmpty() ? null : text;
    }
}
