package de.tiktak.grocman.importing.domain;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** References of a record of the source to the basic master data. One that cannot be kept costs only itself. */
record References(StageReport report) {

    /**
     * What the record referred to is in GrocMan.
     *
     * @param label what the reference is about
     * @param number of the record in the source, 0 for none
     * @param present what GrocMan has at that place: it may stay when it is inactive
     * @return {@code null} for none; a record that is not there or inactive is said
     */
    @Nullable Long find(SourceRef ref, ImportArgument label, NamedRecordPlan<?> records, long number,
            @Nullable Long present) {
        if (number == 0) {
            return null;
        }
        RecordTarget<?> found = records.target(number);
        if (found == null) {
            report.say(ref, ImportMessageCode.REFERENCE_MISSING, label, ImportArgument.number(number));
            return null;
        }
        if (!found.isActive() && !Objects.equals(present, found.id())) {
            report.say(ref, ImportMessageCode.REFERENCE_INACTIVE, label, ImportArgument.text(found.name()));
            return null;
        }
        return found.id();
    }
}
