package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A split as requested (FM-BK-13): the parts become entries of their own, the rest stays in the entry. The rest has no
 * amount in the request, so nothing is lost or gained by the rounding of a client.
 *
 * @param version of the entry as the user has seen it; {@code null}: whatever it is now
 * @param rest what changes about the rest; {@code null}: nothing
 * @param useDefaults a due date that is left out gets its proposal; {@code false}: it stays as it is
 */
public record SplitDraft(BookingHead head, long stockEntryId, @Nullable Long version, List<Part> parts,
        @Nullable Changes rest, boolean useDefaults) {

    public SplitDraft(BookingHead head, long stockEntryId, List<Part> parts, @Nullable Changes rest,
            boolean useDefaults) {
        this(head, stockEntryId, null, parts, rest, useDefaults);
    }

    /** @param unit id or abbreviation (API-C-9) */
    public record Part(BigDecimal amount, String unit, Changes changes) {
    }

    /**
     * What is different about a part; {@code null} is inherited.
     *
     * @param freezingConfirmed see {@link TransferDraft.Line}
     */
    public record Changes(@Nullable Long locationId, @Nullable Boolean opened, @Nullable Container container,
            boolean freezingConfirmed, EnteredDates dates) {

        public Changes(@Nullable Long locationId, @Nullable Boolean opened, @Nullable Container container,
                @Nullable LocalDate dueDate, boolean freezingConfirmed) {
            this(locationId, opened, container, freezingConfirmed, EnteredDates.ofDueDate(dueDate));
        }
    }

    /** The container of a part (FM-CT-4). Without a tare that of the type counts; neither: it is in none. */
    public record Container(@Nullable Long containerTypeId, @Nullable BigDecimal tareWeight) {
    }
}
