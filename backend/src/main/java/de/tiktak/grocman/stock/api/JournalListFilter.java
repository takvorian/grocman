package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.JournalFilter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** The filters of the journal, its sums and its export (FM-BK-18); absent means "any", an empty one is refused. */
public record JournalListFilter(
        @Schema(description = "Only bookings at or after this moment (occurredAt). For a period of days send the "
                + "first moment of the first day in the time zone of the installation.")
        @Nullable Instant from,
        @Schema(description = "Only bookings before this moment. For a period of days send the first moment of the day "
                + "after the last one. PERIOD_REVERSED when it lies before from.")
        @Nullable Instant before,
        @Schema(description = "Only bookings of these types; repeatable, or one value with commas between them.")
        @Nullable List<@Nullable BookingType> type,
        @Schema(description = "Only bookings with this key.") @Nullable Long keyId,
        @Schema(description = "Only rows of this product.") @Nullable Long productId,
        @Schema(description = "Only rows whose stock was at this location before or after the booking.")
        @Nullable Long locationId,
        @Schema(description = "Only bookings of this user; the choices: listStockJournalUsers.") @Nullable Long userId,
        @Schema(description = "Only bookings from this source.") @Nullable BookingSource source,
        @Schema(description = "Only bookings that were (true) or were not (false) reversed.")
        @Nullable Boolean reversed,
        @Schema(description = "Only reversals (true), or none of them (false). Together with reversed=false: only what "
                + "counts.")
        @Nullable Boolean reversal) {

    /**
     * Refuses a filter without a value and one given in a form that is not read, with 400 {@code INVALID}: every
     * parameter once, only {@code type} also repeated or as one list with commas.
     */
    static void requireUsable(Map<String, String[]> parameters) {
        List<FieldViolation> violations = new ArrayList<>();
        for (RecordComponent filter : JournalListFilter.class.getRecordComponents()) {
            String name = filter.getName();
            boolean indexed = parameters.keySet().stream().anyMatch(parameter -> parameter.startsWith(name + "["));
            if (indexed || !isUsable(parameters.get(name), filter.getType() == List.class)) {
                violations.add(new FieldViolation(name, ErrorCodes.FIELD_INVALID));
            }
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    private static boolean isUsable(String @Nullable [] given, boolean several) {
        if (given == null) {
            return true;
        }
        Stream<String> values = Arrays.stream(given);
        return several ? values.flatMap(value -> Arrays.stream(value.split(",", -1))).noneMatch(String::isBlank)
                : given.length == 1 && values.noneMatch(String::isBlank);
    }

    /** Refuses a type without a value as well: Spring makes one of parameters such as {@code !type=PURCHASE,}. */
    JournalFilter toFilter() {
        if (type != null && type.stream().anyMatch(Objects::isNull)) {
            throw new ValidationException(new FieldViolation("type", ErrorCodes.FIELD_INVALID));
        }
        return new JournalFilter(from, before, type == null ? List.of() : type, keyId, productId, locationId, userId,
                source, reversed, reversal);
    }
}
