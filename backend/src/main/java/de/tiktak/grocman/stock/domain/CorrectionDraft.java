package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.FieldViolation;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A correction as requested (FM-BK-16). Of an entry only the amount, the due date and the day to chill from can be set
 * right.
 *
 * @param useDefaults what the line of a found entry leaves out gets its proposal, as for a purchase
 */
public record CorrectionDraft(BookingHead head, List<Line> lines, boolean useDefaults) {

    /** What is right for one stock entry. */
    public sealed interface Line {
    }

    /**
     * An entry whose amount or dates are wrong.
     *
     * @param version the version the user has seen: a correction says what is there instead of it, so it must not be
     *     applied to anything else
     * @param amount what is there, not the difference; {@code null}: unchanged; 0 closes the entry
     * @param unit id or abbreviation (API-C-9); given together with {@code amount}
     * @param dueDate {@code null}: unchanged, unless it is cleared
     * @param chillFrom {@code null}: it follows a changed due date by the rule of the product (FM-CH-1), unless it is
     *     cleared
     */
    public record OfEntry(long stockEntryId, long version, @Nullable BigDecimal amount, @Nullable String unit,
            @Nullable LocalDate dueDate, boolean clearDueDate, @Nullable LocalDate chillFrom, boolean clearChillFrom)
            implements Line {
    }

    /**
     * An entry that was found and is not in the books yet.
     *
     * @param entry what is entered, by the rules of a purchase
     * @param stateId {@code null}: fresh (FM-ST-2)
     */
    public record Found(PurchaseDraft.Line entry, @Nullable Long stateId) implements Line {
    }

    /**
     * A line that is neither, or only half of one; and stock that was found beside such a line, whose names are then
     * not looked up.
     *
     * @param stockEntryId the entry it names; a closed one is reported before the violations
     * @param violations what is wrong with it; empty only when another line has some
     */
    public record Invalid(@Nullable Long stockEntryId, List<FieldViolation> violations) implements Line {
    }

    /**
     * Stock that was found, where the lines name records that do not exist (API-SCRIPT-2). The names are looked up
     * before anything is locked, but a closed entry is reported before them.
     *
     * @param refusal what the correction is refused with, about all such lines
     */
    public record Unresolved(BusinessRuleException refusal) implements Line {
    }
}
