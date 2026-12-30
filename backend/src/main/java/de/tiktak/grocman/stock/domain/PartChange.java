package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What a booking changes about a part of an entry; everything it does not name is inherited (FM-BK-13).
 *
 * @param path what stands before the names of its fields, e.g. {@code lines[2].}
 * @param location {@code null}: it stays where it is
 * @param opened {@code null}: as it is; opening it has the same effect whatever the booking type (FM-BK-10)
 * @param container {@code null}: as it is (FM-CT-4)
 * @param dates as entered
 * @param freezingConfirmed the user knows that the product is not meant for a freezer (FM-BK-12)
 */
record PartChange(String path, @Nullable Location location, @Nullable Boolean opened, @Nullable Container container,
        EnteredDates dates, boolean freezingConfirmed) {

    static final String CONFIRMATION_FIELD = "confirmNotFreezable";

    /** FM-CT-2: both together. */
    record Container(@Nullable ContainerType type, @Nullable BigDecimal tareWeight) {
    }

    /**
     * How a plan is made.
     *
     * @param day the day of the booking for the household
     * @param useDefaults a due date that is not given gets its proposal; {@code false}: it stays as it is
     * @param booking whether the plan is booked: then the confirmation may not be missing; everything else is refused
     *     in a preview as well
     */
    record Rules(LocalDate day, boolean useDefaults, boolean booking) {
    }

    /** The content of the part, with the amount of the entry. */
    EntryContent appliedTo(StockEntry entry, Rules rules, List<FieldViolation> violations) {
        EntryContent old = entry.getContent();
        Location target = location == null ? old.location() : location;
        FreezerPassage passage = FreezerPassage.between(old.location(), target);
        check(entry.getProduct(), old, passage, rules, violations);
        boolean open = opened == null ? old.opened() : opened;
        LocalDate openedNow = open && !old.opened() ? rules.day() : null;
        LocalDate openedBefore = open ? old.openedOn() : null;
        ShelfLife shelfLife = entry.getProduct().getShelfLife();
        LocalDate due = dueDate(shelfLife, old, passage, open, openedNow, rules);
        return new EntryContent(old.amount(), old.state(), target, due,
                dates.chill().orElse(ChillDates.following(shelfLife, old, due)), old.purchasedOn(),
                old.pricePerUnit(), open, openedNow == null ? openedBefore : openedNow,
                passage.frozenOn(old.frozenOn(), rules.day()),
                container == null ? old.containerType() : container.type(),
                container == null ? old.tareWeight() : container.tareWeight(), old.store(),
                old.productBarcodeId());
    }

    private void check(Product product, EntryContent old, FreezerPassage passage, Rules rules,
            List<FieldViolation> violations) {
        LocalDate given = dates.dueDate();
        if (given != null && product.getShelfLife().neverExpires() && !given.equals(old.dueDate())) {
            violations.add(new FieldViolation(path + "dueDate", ErrorCodes.FIELD_NEVER_EXPIRES)); // D35
        }
        requireConfirmation(product, passage, path, rules.booking() && !freezingConfirmed, violations);
    }

    /** FM-BK-12, also for a purchase: freezing what is not meant for it needs a confirmation. */
    static void requireConfirmation(Product product, FreezerPassage passage, String path, boolean unconfirmed,
            List<FieldViolation> violations) {
        if (unconfirmed && passage.isUnsuitableFor(product)) {
            violations.add(new FieldViolation(path + CONFIRMATION_FIELD, ErrorCodes.FIELD_NOT_FREEZABLE,
                    product.getName()));
        }
    }

    private @Nullable LocalDate dueDate(ShelfLife shelfLife, EntryContent old, FreezerPassage passage,
            boolean open, @Nullable LocalDate openedNow, Rules rules) {
        if (dates.due().isPresent()) {
            return dates.due().value();
        }
        return rules.useDefaults() ? DueDates.proposal(shelfLife, old.dueDate(), passage, open,
                openedNow, rules.day()) : old.dueDate();
    }
}
