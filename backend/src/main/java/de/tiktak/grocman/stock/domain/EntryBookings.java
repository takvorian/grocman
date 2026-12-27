package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the booking types that divide or move entries have in common: they lock the entries, plan one
 * {@link EntryDivision} per entry and book it, or show the same plan as a preview.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class EntryBookings {

    static final String ENTRY_FIELD = "stockEntryId";

    private final StockLedger ledger;
    private final StockEntryRepository entries;
    private final BookingHeads heads;
    private final BookingTypeService bookingTypes;
    private final BookingKeyService keys;
    private final StockAmounts amounts;
    private final StockViews views;
    private final InstallationCalendar calendar;

    EntryBookings(StockLedger ledger, StockEntryRepository entries, BookingHeads heads,
            BookingTypeService bookingTypes, BookingKeyService keys, StockAmounts amounts, StockViews views,
            InstallationCalendar calendar) {
        this.ledger = ledger;
        this.entries = entries;
        this.heads = heads;
        this.bookingTypes = bookingTypes;
        this.keys = keys;
        this.amounts = amounts;
        this.views = views;
        this.calendar = calendar;
    }

    /**
     * What a request says besides the entries' own rules.
     *
     * @param useDefaults see {@link PartChange.Rules}
     * @param named the entries; one named twice is refused
     */
    record Command(BookingType type, BookingHead head, boolean useDefaults, List<Named> named) {
    }

    /**
     * An entry a request names.
     *
     * @param path what stands before the names of its fields, e.g. {@code lines[2].}
     */
    record Named(String path, long entryId) {
    }

    /** Decides what is booked. */
    interface Planner {

        /**
         * @param found the entries by id, all in stock; an entry that does not exist is missing and reported already
         * @param violations what was found so far; the planner throws when there are any at the end
         *     ({@link EntryAmounts#take})
         */
        List<EntryDivision> plan(Map<Long, StockEntry> found, PartChange.Rules rules,
                List<FieldViolation> violations);
    }

    BookingView book(Command command, Planner planner) {
        List<StockEntry> locked = ledger.lock(ids(command));
        List<FieldViolation> violations = new ArrayList<>();
        TransactionDraft transaction = heads.check(command.type(), command.head(), violations);
        List<EntryDivision> divisions = plan(command, locked, transaction.occurredAt(), true, planner, violations);
        return views.booking(ledger.book(transaction,
                divisions.stream().flatMap(division -> division.toChanges().stream()).toList()));
    }

    /**
     * What {@link #book} would book now; whatever does that refuses, this refuses as well,
     * but a missing key and a missing confirmation, which it shows.
     */
    DivisionPreview preview(Command command, Planner planner) {
        BookingHead head = command.head();
        List<FieldViolation> violations = new ArrayList<>();
        if (head.keyId() != null) {
            heads.checkKey(command.type(), head.keyId(), violations);
        }
        Instant occurredAt = heads.occurredAt(head, violations);
        List<EntryDivision> divisions = plan(command, entries.findWithReferencesByIdIn(ids(command)), occurredAt,
                false, planner, violations);
        KeyTag key = heads.proposedKey(command.type(), head)
                .flatMap(id -> keys.findTags(List.of(id)).stream().findFirst()).orElse(null);
        return new DivisionPreview(occurredAt, key, bookingTypes.setup(command.type()).required(), lines(divisions));
    }

    private static Set<Long> ids(Command command) {
        return command.named().stream().map(Named::entryId).collect(Collectors.toSet());
    }

    private List<EntryDivision> plan(Command command, List<StockEntry> read, Instant occurredAt, boolean booking,
            Planner planner, List<FieldViolation> violations) {
        Map<Long, StockEntry> found = read.stream().collect(Collectors.toMap(StockEntry::getId, Function.identity()));
        requireInStock(command.named(), found);
        Set<Long> seen = new HashSet<>();
        for (Named named : command.named()) {
            if (!found.containsKey(named.entryId())) {
                violations.add(new FieldViolation(named.path() + ENTRY_FIELD, ErrorCodes.FIELD_UNKNOWN_ID));
            } else if (!seen.add(named.entryId())) {
                violations.add(new FieldViolation(named.path() + ENTRY_FIELD, ErrorCodes.FIELD_DUPLICATE));
            }
        }
        return planner.plan(found, new PartChange.Rules(calendar.dayOf(occurredAt), command.useDefaults(), booking),
                violations);
    }

    /** FM-S-2: who names a closed entry has an old state before them, so nothing else is checked. */
    private static void requireInStock(List<Named> named, Map<Long, StockEntry> found) {
        List<FieldViolation> closed = named.stream()
                .filter(next -> found.containsKey(next.entryId()) && found.get(next.entryId()).isClosed())
                .map(next -> new FieldViolation(next.path() + ENTRY_FIELD, ErrorCodes.STOCK_ENTRY_CLOSED)).toList();
        if (!closed.isEmpty()) {
            throw BusinessRuleException.onFields(ErrorCodes.STOCK_ENTRY_CLOSED, closed);
        }
    }

    // --- preview -----------------------------------------------------------------------------------------------

    /** The amounts of all parts and rests are described together (FM-U-8). */
    private List<DivisionPreview.Line> lines(List<EntryDivision> divisions) {
        Iterator<StockAmount> described = amounts.describe(divisions.stream().flatMap(division -> contents(division)
                .map(content -> new StockAmounts.Item(division.entry().getProduct(),
                        division.entry().getProductBarcodeId(), content.amount()))).toList()).iterator();
        return divisions.stream().map(division -> line(division, described)).toList();
    }

    private static Stream<EntryContent> contents(EntryDivision division) {
        Stream<EntryContent> parts = division.parts().stream().map(EntryDivision.Part::content);
        return division.isWhole() ? parts : Stream.concat(parts, Stream.of(rest(division)));
    }

    private static EntryContent rest(EntryDivision division) {
        return division.kept().withAmount(division.rest());
    }

    private static DivisionPreview.Line line(EntryDivision division, Iterator<StockAmount> described) {
        StockEntry entry = division.entry();
        List<DivisionPreview.Part> parts = division.parts().stream()
                .map(part -> part(entry, part.content(), !division.isWhole(), described.next())).toList();
        DivisionPreview.@Nullable Part rest = division.isWhole() ? null
                : part(entry, rest(division), false, described.next());
        return new DivisionPreview.Line(entry.getId(), RecordRef.of(entry.getProduct()),
                StateView.of(entry.getContent().state()), parts, rest);
    }

    private static DivisionPreview.Part part(StockEntry entry, EntryContent after, boolean newEntry,
            StockAmount amount) {
        EntryContent before = entry.getContent();
        FreezerPassage passage = FreezerPassage.between(before.location(), after.location());
        return new DivisionPreview.Part(newEntry, amount, EntryPrice.value(after.pricePerUnit(), after.amount()),
                RecordRef.of(before.location()), RecordRef.of(after.location()), before.dueDate(), after.dueDate(),
                before.chillFrom(), after.chillFrom(), after.opened(), after.openedOn(), after.frozenOn(),
                StockViews.containerType(after.containerType()), after.tareWeight(),
                passage == FreezerPassage.FREEZING, passage == FreezerPassage.THAWING,
                passage.isUnsuitableFor(entry.getProduct()));
    }
}
