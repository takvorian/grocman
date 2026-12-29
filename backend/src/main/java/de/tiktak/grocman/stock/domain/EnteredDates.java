package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.FieldViolation;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The dates a request gives for stock that a booking changes (FM-BK-11 to FM-BK-15, FM-CH-1).
 *
 * @param dueDate {@code null}: the proposal, unless it is left empty
 * @param chillFrom {@code null}: it follows the due date ({@link ChillDates}), unless it is left empty
 */
public record EnteredDates(@Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, EmptyFields empty) {

    /** Nothing but a due date, if any. */
    public static EnteredDates ofDueDate(@Nullable LocalDate dueDate) {
        return new EnteredDates(dueDate, null, EmptyFields.NONE);
    }

    /** Absent: the proposal. */
    Patch<LocalDate> due() {
        return empty.entered(EmptyField.DUE_DATE, dueDate);
    }

    /** Absent: what follows from the due date. */
    Patch<LocalDate> chill() {
        return empty.entered(EmptyField.CHILL_FROM, chillFrom);
    }

    /** For stock that keeps its due date: only a correction or a split takes one away (D57). */
    void checkKeepingDueDate(String path, List<FieldViolation> violations) {
        empty.check(path, violations, new EmptyFields.Entered(EmptyField.CHILL_FROM, chillFrom));
    }

    /** For stock whose due date can be taken away as well. */
    void check(String path, List<FieldViolation> violations) {
        empty.check(path, violations, new EmptyFields.Entered(EmptyField.CHILL_FROM, chillFrom),
                new EmptyFields.Entered(EmptyField.DUE_DATE, dueDate));
    }
}
