package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.Product;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Openings (FM-BK-10): an unopened entry or a part of it is opened and, where the product says so, moved. */
@Service
public class OpeningService {

    private static final String LOCATION_FIELD = "locationId";

    private final EntryBookings bookings;
    private final EntryAmounts amounts;
    private final PartLocations locations;

    OpeningService(EntryBookings bookings, EntryAmounts amounts, PartLocations locations) {
        this.bookings = bookings;
        this.amounts = amounts;
        this.locations = locations;
    }

    /**
     * @throws de.tiktak.grocman.common.error.ValidationException 400 with every violated rule
     * @throws BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED}, {@code STOCK_ENTRY_OPENED},
     *     {@code STOCK_AMOUNT_EXCEEDED}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView book(OpeningDraft draft) {
        return bookings.book(command(draft), planner(draft));
    }

    /** What {@link #book} would book now, without booking. */
    @Transactional(readOnly = true)
    public DivisionPreview preview(OpeningDraft draft) {
        return bookings.preview(command(draft), planner(draft));
    }

    private static EntryBookings.Command command(OpeningDraft draft) {
        return new EntryBookings.Command(BookingType.OPEN, draft.head(), draft.useDefaults(),
                List.of(new EntryBookings.Named("", draft.stockEntryId())));
    }

    private EntryBookings.Planner<List<EntryDivision>> planner(OpeningDraft draft) {
        return (found, rules, violations) -> plan(draft, found, rules, violations);
    }

    private List<EntryDivision> plan(OpeningDraft draft, Map<Long, StockEntry> found, PartChange.Rules rules,
            List<FieldViolation> violations) {
        StockEntry entry = found.get(draft.stockEntryId());
        if (entry == null) {
            amounts.take(List.of(), violations);
            return List.of();
        }
        if (entry.getContent().opened()) {
            throw BusinessRuleException.onFields(ErrorCodes.STOCK_ENTRY_OPENED, List.of(
                    new FieldViolation(EntryBookings.ENTRY_FIELD, ErrorCodes.STOCK_ENTRY_OPENED)));
        }
        EntryContent content = new PartChange("", target(draft, entry, violations), true, null,
                EnteredDates.ofDueDate(draft.dueDate()), draft.freezingConfirmed()).appliedTo(entry, rules, violations);
        return amounts.take(List.of(new EntryAmounts.Asked("", entry, draft.amount(), draft.unit())), violations)
                .stream().map(taken -> EntryDivision.of(entry, taken.toPart(content))).toList();
    }

    private @Nullable Location target(OpeningDraft draft, StockEntry entry,
            List<FieldViolation> violations) {
        if (draft.locationId() == null) {
            Location proposal = moves(draft, entry.getProduct()) ? consumeLocation(entry.getProduct()) : null;
            if (proposal == null && Boolean.TRUE.equals(draft.move())) {
                violations.add(new FieldViolation(LOCATION_FIELD, ErrorCodes.FIELD_REQUIRED));
            }
            return proposal;
        }
        if (Boolean.FALSE.equals(draft.move())) { // "leave it" and "take it there"
            violations.add(new FieldViolation(LOCATION_FIELD, ErrorCodes.FIELD_INVALID));
            return null;
        }
        return locations.find(LOCATION_FIELD, draft.locationId(), entry, violations);
    }

    private static boolean moves(OpeningDraft draft, Product product) {
        return draft.move() == null ? draft.useDefaults() && product.getBehaviour().moveOnOpen() : draft.move();
    }

    /** One that is no longer active is not proposed. */
    private static @Nullable Location consumeLocation(Product product) {
        Location location = product.getConsumeLocation();
        return location != null && location.isActive() ? location : null;
    }
}
