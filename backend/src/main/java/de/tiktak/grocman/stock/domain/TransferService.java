package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transfers (FM-BK-11, FM-BK-12): entries or parts of them go to another location. Nothing is merged there, and
 * container type and tare stay (FM-CT-4). Whether an entry is to be chilled follows from its location alone (FM-CH-3).
 */
@Service
public class TransferService {

    private static final String LOCATION_FIELD = "locationId";

    private final EntryBookings bookings;
    private final EntryAmounts amounts;
    private final RecordReferences references;

    TransferService(EntryBookings bookings, EntryAmounts amounts, RecordReferences references) {
        this.bookings = bookings;
        this.amounts = amounts;
        this.references = references;
    }

    /**
     * Books a transfer, all lines or none.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 with every violated rule
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED},
     *     {@code STOCK_AMOUNT_EXCEEDED}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView book(TransferDraft draft) {
        return bookings.book(command(draft), planner(draft));
    }

    /** What {@link #book} would book now, without booking. */
    @Transactional(readOnly = true)
    public DivisionPreview preview(TransferDraft draft) {
        return bookings.preview(command(draft), planner(draft));
    }

    private static String path(int line) {
        return "lines[" + line + "].";
    }

    private static EntryBookings.Command command(TransferDraft draft) {
        List<EntryBookings.Named> named = new ArrayList<>();
        for (TransferDraft.Line line : draft.lines()) {
            named.add(new EntryBookings.Named(path(named.size()), line.stockEntryId()));
        }
        return new EntryBookings.Command(BookingType.TRANSFER, draft.head(), draft.useDefaults(), named);
    }

    private EntryBookings.Planner planner(TransferDraft draft) {
        return (found, rules, violations) -> plan(draft.lines(), found, rules, violations);
    }

    private List<EntryDivision> plan(List<TransferDraft.Line> lines, Map<Long, StockEntry> found,
            PartChange.Rules rules, List<FieldViolation> violations) {
        references.preload(List.of(), new RecordReferences.Ids(
                lines.stream().map(TransferDraft.Line::locationId).collect(Collectors.toSet()), Set.of(), Set.of(),
                Set.of()));
        List<EntryAmounts.Asked> asked = new ArrayList<>();
        List<EntryContent> contents = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            TransferDraft.Line line = lines.get(index);
            StockEntry entry = found.get(line.stockEntryId());
            if (entry != null) {
                String path = path(index);
                asked.add(new EntryAmounts.Asked(path, entry, line.amount(), line.unit()));
                contents.add(new PartChange(path, target(path, line, entry, violations), null, null, line.dueDate(),
                        false, line.freezingConfirmed()).appliedTo(entry, rules, violations));
            }
        }
        List<EntryAmounts.Taken> taken = amounts.take(asked, violations);
        List<EntryDivision> divisions = new ArrayList<>();
        for (int index = 0; index < taken.size(); index++) {
            divisions.add(EntryDivision.of(asked.get(index).entry(),
                    taken.get(index).toPart(contents.get(index))));
        }
        return divisions;
    }

    /** Nothing would move, so there is nothing to book: a part is a split, another date a correction. */
    private @Nullable Location target(String path, TransferDraft.Line line, StockEntry entry,
            List<FieldViolation> violations) {
        if (entry.getContent().location().getId() == line.locationId()) {
            violations.add(new FieldViolation(path + LOCATION_FIELD, ErrorCodes.FIELD_SAME_LOCATION));
            return null;
        }
        return references.location(path + LOCATION_FIELD, line.locationId(), violations);
    }
}
