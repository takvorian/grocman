package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.masterdata.domain.Unit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
    private static final String NAME = "name";

    /**
     * The records of a table.
     *
     * @param numbers of all rows, also of those that are left out
     */
    record Table(List<GrocyRecord> records, Set<String> numbers) {
    }

    /**
     * Reads the records of a table; one that cannot be taken over is left out with a message, and what refers to it is
     * treated as if it had been deleted.
     */
    static Table read(ImportEntity entity, List<GrocyRow> rows, StageReport report) {
        List<GrocyRecord> records = new ArrayList<>();
        Set<String> numbers = new HashSet<>();
        report.read(entity, rows.size());
        for (GrocyRow row : rows) {
            String name = UniqueNames.displayName(orEmpty(row.text(NAME)));
            SourceRef ref = SourceRef.of(entity, row.id(), name);
            numbers.add(ref.externalId());
            if (row.holdsKey()) {
                report.say(ref, ImportMessageCode.KEY_IN_TEXT);
            } else if (name.length() > NamedRecord.NAME_MAX_LENGTH) {
                report.say(ref, ImportMessageCode.NAME_TOO_LONG, ImportArgument.number(NamedRecord.NAME_MAX_LENGTH));
            } else if (!isUsableName(name)) {
                report.say(ref, ImportMessageCode.NAME_NOT_USABLE);
            } else {
                records.add(new GrocyRecord(ref, name, UniqueNames.comparisonKey(name),
                        description(ref, row, report), row.flag("active", true), row));
                continue;
            }
            report.count(entity, Outcome.SKIPPED);
        }
        return new Table(records, numbers);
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

    private static @Nullable String description(SourceRef ref, GrocyRow row, StageReport report) {
        String sent = orEmpty(row.text("description"));
        String storable = LogText.storable(sent);
        if (storable.length() < sent.length()) {
            report.say(ref, ImportMessageCode.DESCRIPTION_CHARACTERS_REMOVED);
        }
        String text = UniqueNames.displayName(storable);
        if (text.length() > DESCRIPTION_MAX_LENGTH) {
            report.say(ref, ImportMessageCode.DESCRIPTION_SHORTENED, ImportArgument.number(DESCRIPTION_MAX_LENGTH));
            text = UniqueNames.displayName(LogText.cut(text, DESCRIPTION_MAX_LENGTH));
        }
        return text.isEmpty() ? null : text;
    }
}
