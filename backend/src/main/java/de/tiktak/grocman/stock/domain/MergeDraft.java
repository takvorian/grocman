package de.tiktak.grocman.stock.domain;

import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Entries poured together as requested (FM-BK-14).
 *
 * @param targetEntryId the entry that takes up the others; {@code null}: the one with the largest amount
 * @param locationId {@code null}: where the target is
 * @param dueDateRule {@code null}: the earliest
 * @param dates of the user's own; a due date instead of a rule
 * @param opened whether the result counts as opened; {@code null}: as soon as one of the entries is
 * @param freezingConfirmed the product goes into a freezer although it is not meant for one (FM-BK-12)
 * @param useDefaults the due dates follow the freezer rules before one is chosen; {@code false}: they count as they are
 */
public record MergeDraft(BookingHead head, @Nullable Long targetEntryId, List<Entry> entries,
        @Nullable Long locationId, @Nullable MergeDueDateRule dueDateRule, EnteredDates dates,
        @Nullable Boolean opened, boolean freezingConfirmed, boolean useDefaults) {

    public MergeDraft(BookingHead head, @Nullable Long targetEntryId, List<Entry> entries, @Nullable Long locationId,
            @Nullable MergeDueDateRule dueDateRule, @Nullable LocalDate dueDate, boolean freezingConfirmed,
            boolean useDefaults) {
        this(head, targetEntryId, entries, locationId, dueDateRule, EnteredDates.ofDueDate(dueDate), null,
                freezingConfirmed, useDefaults);
    }

    /** @param version of the entry as the user has seen it */
    public record Entry(long stockEntryId, long version) {
    }
}
