package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.ProductTransition;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.TransitionDueMode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What a transition makes of an entry or a part of it (FM-ST-1, FM-ST-4). The days of the transition count from the day
 * of the booking. Its rule is more specific than those of the product for freezing and thawing (FM-BK-12), which apply
 * where it says nothing: when it keeps the due date, or when the user puts the result into a freezer on their own.
 *
 * @param path what stands before the names of its fields, e.g. {@code lines[2].}
 * @param location where the result goes; {@code null}: it stays where it is
 * @param dates as entered
 * @param freezingConfirmed the user knows that the product is not meant for a freezer (FM-BK-12)
 */
record StateChange(String path, StockEntry entry, ProductTransition transition, @Nullable Location location,
        EnteredDates dates, boolean freezingConfirmed) {

    /**
     * How much comes out by the yield factor, rounded once; it may round to 0.
     *
     * @param taken in the stock unit
     */
    BigDecimal yieldOf(BigDecimal taken) {
        return taken.multiply(transition.getYieldFactor()).setScale(EntryContent.AMOUNT_SCALE, RoundingMode.HALF_UP);
    }

    /** The content of the result, with amount and price of the entry. The result is a new thing: it is not opened. */
    EntryContent applied(PartChange.Rules rules, List<FieldViolation> violations) {
        EntryContent old = entry.getContent();
        Location target = location == null ? old.location() : location;
        FreezerPassage passage = FreezerPassage.between(old.location(), target);
        PartChange.requireConfirmation(entry.getProduct(), passage, path, rules.booking() && !freezingConfirmed,
                violations);
        ShelfLife shelfLife = entry.getProduct().getShelfLife();
        LocalDate given = dates.dueDate();
        if (given != null && isDueDateKept() && shelfLife.neverExpires() && !given.equals(old.dueDate())) {
            violations.add(new FieldViolation(path + "dueDate", ErrorCodes.FIELD_NEVER_EXPIRES)); // D35
        }
        LocalDate due = given != null ? given
                : rules.useDefaults() ? proposedDueDate(shelfLife, target, passage, rules.day()) : old.dueDate();
        return new EntryContent(old.amount(), transition.getToState(), target, due,
                dates.chill().orElse(ChillDates.following(shelfLife, old, due)), old.purchasedOn(),
                old.pricePerUnit(), false, null, passage.frozenOn(old.frozenOn(), rules.day()),
                old.containerType(), old.tareWeight(), old.store(), old.productBarcodeId());
    }

    private boolean isDueDateKept() {
        return transition.getDueMode() == TransitionDueMode.KEEP;
    }

    private @Nullable LocalDate proposedDueDate(ShelfLife shelfLife, Location target, FreezerPassage passage,
            LocalDate day) {
        LocalDate byTransition = dueDateOfTransition(day);
        boolean frozenByUser = passage == FreezerPassage.FREEZING && !target.equals(transition.getTargetLocation());
        return isDueDateKept() || frozenByUser
                ? DueDates.proposal(shelfLife, byTransition, passage, false, null, day) : byTransition;
    }

    private @Nullable LocalDate dueDateOfTransition(LocalDate day) {
        LocalDate old = entry.getContent().dueDate();
        return switch (transition.getDueMode()) {
            case KEEP -> old;
            case REPLACE -> day.plusDays(transition.getDueDays());
            case EARLIEST -> {
                LocalDate limit = day.plusDays(transition.getDueDays());
                yield old != null && old.isBefore(limit) ? old : limit;
            }
        };
    }
}
