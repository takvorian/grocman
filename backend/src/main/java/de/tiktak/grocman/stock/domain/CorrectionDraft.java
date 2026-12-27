package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A correction as requested (FM-BK-16).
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
}
