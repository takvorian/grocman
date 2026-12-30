package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.LocationType;
import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The one place that decides the status of a stock entry (FM-S-3, FM-CH-2, FM-CH-3) on one day. {@link StatusCalendar}
 * makes them for the present day of the installation.
 *
 * @param bestBeforeLeadDays days before a best-before date from which an entry is expiring
 * @param useByLeadDays likewise before a use-by date
 * @param chillLeadDays days before "chill from" from which an entry is to be chilled
 */
record StatusRules(LocalDate today, long bestBeforeLeadDays, long useByLeadDays, long chillLeadDays) {

    /** Every status of the entry; an entry that has expired is not expiring any more. */
    Set<StockStatus> of(OpenEntry entry, DueType dueType) {
        return of(entry.dueDate(), entry.chillFrom(), entry.opened(), entry.locationType(), dueType);
    }

    /**
     * The same for a content that is not booked yet: none once nothing is left; without a location nobody can say
     * whether it is to be chilled.
     */
    Set<StockStatus> of(EntryContent content, DueType dueType) {
        if (content.amount() != null && content.amount().signum() == 0) {
            return Set.of();
        }
        return of(content.dueDate(), content.chillFrom(), content.opened(),
                content.location() == null ? null : content.location().getType(), dueType);
    }

    private Set<StockStatus> of(@Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, boolean opened,
            @Nullable LocationType locationType, DueType dueType) {
        Set<StockStatus> statuses = EnumSet.noneOf(StockStatus.class);
        if (isExpired(dueDate)) {
            statuses.add(StockStatus.EXPIRED);
        } else if (isReached(dueDate, leadDays(dueType))) {
            statuses.add(StockStatus.EXPIRING);
        }
        if (isUncooled(locationType) && isReached(chillFrom, chillLeadDays)) {
            statuses.add(StockStatus.TO_CHILL);
        }
        if (opened) {
            statuses.add(StockStatus.OPENED);
        }
        return Collections.unmodifiableSet(statuses);
    }

    /** FM-S-6: past its use-by date it is thrown away and never counts as usable; past a best-before date it does. */
    boolean isToDiscard(OpenEntry entry, DueType dueType) {
        return dueType == DueType.USE_BY && isExpired(entry.dueDate());
    }

    /** FM-CH-2, FM-CH-3: only what lies in a normal location can still be to be chilled. */
    static boolean isUncooled(OpenEntry entry) {
        return isUncooled(entry.locationType());
    }

    private static boolean isUncooled(@Nullable LocationType locationType) {
        return locationType == LocationType.NORMAL;
    }

    /** D35: without a date it never expires. */
    private boolean isExpired(@Nullable LocalDate dueDate) {
        return dueDate != null && dueDate.isBefore(today);
    }

    private boolean isReached(@Nullable LocalDate day, long leadDays) {
        return day != null && !day.isAfter(today.plusDays(leadDays));
    }

    private long leadDays(DueType dueType) {
        return dueType == DueType.USE_BY ? useByLeadDays : bestBeforeLeadDays;
    }
}
