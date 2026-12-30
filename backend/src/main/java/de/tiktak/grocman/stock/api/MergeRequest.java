package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.stock.domain.EmptyField;
import de.tiktak.grocman.stock.domain.MergeDueDateRule;
import de.tiktak.grocman.stock.domain.StockTransaction;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/stock/merges} (FM-BK-14).
 *
 * @param entries each once, {@value #MIN_ENTRIES} to {@value #MAX_ENTRIES}, the target included
 * @param keyId the key (FM-BK-4); required when the key type of merges is
 * @param note of the transaction
 */
public record MergeRequest(
        @NotNull @Size(min = MergeRequest.MIN_ENTRIES, max = MergeRequest.MAX_ENTRIES)
        List<@NotNull @Valid MergeEntryRequest> entries,
        @Schema(description = "One of entries: it takes up the others, which are used up, and keeps its container "
                + "type, tare and note. Absent: the one with the largest amount, of equal ones the oldest.")
        @Nullable Long targetEntryId,
        @Schema(description = "Absent: where the target is.") @Nullable Long locationId,
        @Schema(description = "Which of the due dates counts; absent, without dueDate: EARLIEST. Entries without a due "
                + "date do not count unless none has one.")
        @Nullable MergeDueDateRule dueDateRule,
        @Schema(description = "A date of the user's own instead of dueDateRule; both together are INVALID.")
        @Nullable LocalDate dueDate,
        @Schema(description = "Absent: the earliest of the entries; with the chill mode DAYS_BEFORE_DUE it follows a "
                + "due date other than their earliest one.")
        @Nullable LocalDate chillFrom,
        @Schema(description = StockApi.LEAVE_EMPTY + "Only CHILL_FROM, and not beside chillFrom "
                + StockApi.NOT_TO_LEAVE_EMPTY)
        @Nullable List<@NotNull EmptyField> leaveEmpty,
        @Schema(description = "Absent: opened as soon as one of the entries is. true: opened in any case; if none of "
                + "them is, on the day of the booking, with the due dates of an opening (POST /stock/openings). "
                + "false: MERGE_HAS_OPENED if one of them is opened.")
        @Nullable Boolean opened,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable,
        @Nullable Long keyId,
        @Schema(description = StockApi.OCCURRED_AT_RULE)
        @Nullable Instant occurredAt,
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = "Absent or true: what gets into a freezer or out of one gets the due date of the product "
                + "for that before dueDateRule chooses. false: the due dates count as they are.")
        @Nullable Boolean useDefaults) {

    static final int MIN_ENTRIES = 2;
    /** Most entries poured together at once. */
    static final int MAX_ENTRIES = 100;
}
