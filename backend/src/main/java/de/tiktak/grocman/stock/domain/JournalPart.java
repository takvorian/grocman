package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The sums of the journal, and the only place that says which rows count in them (FM-BK-18). Reversed bookings and
 * their reversals count nowhere, whatever their type.
 */
public enum JournalPart {
    /** What came into the stock: bought, cooked or found. */
    RECEIPT,
    CONSUMPTION,
    SPOILAGE,
    /** An existing entry held more than the books said. */
    INCREASE,
    /** An existing entry held less than the books said. */
    DECREASE,
    /** It moves or divides stock, changes only dates, or was there before GrocMan knew it. */
    NOWHERE;

    /** The booking types with rows that count, whatever these rows are. */
    private static final Set<BookingType> COUNTED = Arrays.stream(BookingType.values())
            .filter(type -> Stream.of(of(type, true, 1), of(type, false, 1), of(type, false, -1))
                    .anyMatch(part -> part != NOWHERE))
            .collect(Collectors.toUnmodifiableSet());

    /** The sources of transactions whose rows count by their type. */
    private static final Set<BookingSource> COUNTED_SOURCES = Arrays.stream(BookingSource.values())
            .filter(JournalPart::isCounted).collect(Collectors.toUnmodifiableSet());

    /** FM-IMP-3: the household received nothing on the day of the import. Purchases of before are not imported. */
    private static boolean isCounted(BookingSource source) {
        return switch (source) {
            case WEB, ANDROID, API, IMPORT, SYSTEM -> true;
            case IMPORT_STOCK -> false;
        };
    }

    /**
     * Where a row of one of the {@link #countedSources} counts.
     *
     * @param entryCreated the row created its entry
     * @param sign of its amount: -1, 0 or 1
     */
    static JournalPart of(BookingType type, boolean entryCreated, int sign) {
        return switch (type) {
            case PURCHASE, PRODUCE -> RECEIPT;
            case CONSUME -> CONSUMPTION;
            case SPOIL -> SPOILAGE;
            case INVENTORY -> entryCreated ? RECEIPT : corrected(sign);
            case OPEN, TRANSFER, SPLIT, MERGE, STATE_CHANGE, REVERSAL -> NOWHERE;
        };
    }

    private static JournalPart corrected(int sign) {
        if (sign == 0) {
            return NOWHERE;
        }
        return sign > 0 ? INCREASE : DECREASE;
    }

    /** What a query over the sums has to read; the rest counts nowhere. */
    public static Set<BookingType> countedTypes() {
        return COUNTED;
    }

    /** Likewise: rows of all others count nowhere, whatever their type. */
    public static Set<BookingSource> countedSources() {
        return COUNTED_SOURCES;
    }
}
