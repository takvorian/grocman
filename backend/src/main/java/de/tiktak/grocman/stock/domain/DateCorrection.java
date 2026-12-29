package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.Product;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The dates of an entry that are set right (FM-BK-16, D59); absent = unchanged, {@code null} = cleared.
 *
 * @param chillFrom absent: it follows a changed due date by the rule of the product (FM-CH-1)
 */
record DateCorrection(Patch<LocalDate> dueDate, Patch<LocalDate> chillFrom) {

    private static final String DUE_DATE_FIELD = "dueDate";

    static DateCorrection of(CorrectionDraft.OfEntry line) {
        return new DateCorrection(given(line.dueDate(), line.clearDueDate()),
                given(line.chillFrom(), line.clearChillFrom()));
    }

    private static Patch<LocalDate> given(@Nullable LocalDate date, boolean cleared) {
        return date == null && !cleared ? Patch.absent() : Patch.ofNullable(date);
    }

    /** D35: a product that never expires takes no due date. */
    void check(String path, Product product, List<FieldViolation> violations) {
        if (dueDate.orElse(null) != null && product.getShelfLife().neverExpires()) {
            violations.add(new FieldViolation(path + DUE_DATE_FIELD, ErrorCodes.FIELD_NEVER_EXPIRES));
        }
    }

    /** {@code before} with the dates that are right. */
    EntryContent appliedTo(Product product, EntryContent before) {
        LocalDate due = dueDate.orElse(before.dueDate());
        return before.withDates(due, chillFrom.isPresent() ? chillFrom.value()
                : ChillDates.following(product.getShelfLife(), before, due));
    }

    /** The first date that is given, where a form shows that nothing changes. */
    Optional<String> firstGiven() {
        if (dueDate.isPresent()) {
            return Optional.of(DUE_DATE_FIELD);
        }
        return chillFrom.isPresent() ? Optional.of("chillFrom") : Optional.empty();
    }
}
