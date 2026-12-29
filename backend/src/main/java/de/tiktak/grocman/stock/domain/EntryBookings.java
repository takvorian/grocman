package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    private static final String VERSION_FIELD = "version";

    private final StockLedger ledger;
    private final StockEntryRepository entries;
    private final BookingHeads heads;
    private final StockAmounts amounts;
    private final StockViews views;
    private final InstallationCalendar calendar;

    EntryBookings(StockLedger ledger, StockEntryRepository entries, BookingHeads heads,
            StockAmounts amounts, StockViews views, InstallationCalendar calendar) {
        this.ledger = ledger;
        this.entries = entries;
        this.heads = heads;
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
     * @param version of the entry as the user has seen it; {@code null}: the request does not say
     */
    record Named(String path, long entryId, @Nullable Long version) {

        Named(String path, long entryId) {
            this(path, entryId, null);
        }

        private boolean isOutdated(Map<Long, StockEntry> found) {
            return version != null && found.containsKey(entryId) && !version.equals(found.get(entryId).getVersion());
        }
    }

    /**
     * Decides what is booked.
     *
     * @param <P> the plan
     */
    interface Planner<P> {

        /**
         * @param found the entries by id, all in stock; an entry that does not exist is missing and reported already
         * @param violations what was found so far; the planner throws when there are any at the end
         *     ({@link EntryAmounts#take})
         */
        P plan(Map<Long, StockEntry> found, PartChange.Rules rules, List<FieldViolation> violations);
    }

    /** What a preview shows. */
    record Previewed<P>(PreviewHead head, P plan) {
    }

    BookingView book(Command command, Planner<List<EntryDivision>> planner) {
        return book(command, planner, divisions ->
                divisions.stream().flatMap(division -> division.toChanges().stream()).toList());
    }

    /** The same for a booking type whose plan is more than divisions. */
    <P> BookingView book(Command command, Planner<P> planner, Function<P, List<EntryChange>> changes) {
        List<StockEntry> locked = ledger.lock(ids(command));
        List<FieldViolation> violations = new ArrayList<>();
        TransactionDraft transaction = heads.check(command.type(), command.head(), violations);
        P plan = plan(command, locked, transaction.occurredAt(), true, planner, violations);
        return views.booking(ledger.book(transaction, changes.apply(plan)));
    }

    /**
     * What {@link #book} would book now; whatever does that refuses, this refuses as well,
     * but a missing key and a missing confirmation, which it shows.
     */
    <P> Previewed<P> previewed(Command command, Planner<P> planner) {
        List<FieldViolation> violations = new ArrayList<>();
        PreviewHead head = heads.preview(command.type(), command.head(), violations);
        return new Previewed<>(head, plan(command, entries.findWithReferencesByIdIn(ids(command)), head.occurredAt(),
                false, planner, violations));
    }

    /** {@link #previewed} for a plan of divisions, as it is shown. */
    DivisionPreview preview(Command command, Planner<List<EntryDivision>> planner) {
        Previewed<List<EntryDivision>> previewed = previewed(command, planner);
        PreviewHead head = previewed.head();
        return new DivisionPreview(head.occurredAt(), head.key(), head.keyRequired(), lines(previewed.plan()));
    }

    private static Set<Long> ids(Command command) {
        return command.named().stream().map(Named::entryId).collect(Collectors.toSet());
    }

    private <P> P plan(Command command, List<StockEntry> read, Instant occurredAt, boolean booking,
            Planner<P> planner, List<FieldViolation> violations) {
        Map<Long, StockEntry> found = read.stream().collect(Collectors.toMap(StockEntry::getId, Function.identity()));
        requireNoneUsedUp(command.named(), found);
        requireUnchanged(command.named(), found);
        Set<Long> seen = new HashSet<>();
        for (Named named : command.named()) {
            String refusal = refusal(named.entryId(), found, seen);
            if (refusal != null) {
                violations.add(new FieldViolation(named.path() + ENTRY_FIELD, refusal));
            }
        }
        return planner.plan(found, new PartChange.Rules(calendar.dayOf(occurredAt), command.useDefaults(), booking),
                violations);
    }

    /**
     * Why an entry cannot be named: {@code UNKNOWN_ID}, {@code DUPLICATE}; {@code null}: it can.
     *
     * @param seen the entries named before; this one is added
     */
    static @Nullable String refusal(long entryId, Map<Long, StockEntry> found, Set<Long> seen) {
        if (!found.containsKey(entryId)) {
            return ErrorCodes.FIELD_UNKNOWN_ID;
        }
        return seen.add(entryId) ? null : ErrorCodes.FIELD_DUPLICATE;
    }

    /** FM-S-2: who names a closed entry has an old state before them, so nothing else is checked. */
    static void requireNoneUsedUp(List<Named> named, Map<Long, StockEntry> found) {
        List<FieldViolation> closed = named.stream()
                .filter(next -> found.containsKey(next.entryId()) && found.get(next.entryId()).isClosed())
                .map(next -> new FieldViolation(next.path() + ENTRY_FIELD, ErrorCodes.STOCK_ENTRY_CLOSED)).toList();
        if (!closed.isEmpty()) {
            throw BusinessRuleException.onFields(ErrorCodes.STOCK_ENTRY_CLOSED, closed);
        }
    }

    /**
     * API-C-6: what the user decided on is no longer there, so nothing else about the request is checked. An entry that
     * is named without a version is taken as it is.
     */
    static void requireUnchanged(List<Named> named, Map<Long, StockEntry> found) {
        requireNoneOutdated(named.stream().flatMap(next -> outdated(next, found).stream()).toList());
    }

    /** That the entry, if it is there, is not as the user has seen it. */
    static Optional<FieldViolation> outdated(Named named, Map<Long, StockEntry> found) {
        return named.isOutdated(found)
                ? Optional.of(new FieldViolation(named.path() + VERSION_FIELD, ErrorCodes.CONCURRENT_MODIFICATION))
                : Optional.empty();
    }

    /** @param outdated as {@link #outdated} names them */
    static void requireNoneOutdated(List<FieldViolation> outdated) {
        if (!outdated.isEmpty()) {
            throw ConflictException.onFields(ErrorCodes.CONCURRENT_MODIFICATION, outdated);
        }
    }

    // --- preview -----------------------------------------------------------------------------------------------

    /** The amounts of all parts and rests are described together (FM-U-8). */
    List<DivisionPreview.Line> lines(List<EntryDivision> divisions) {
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
        return new DivisionPreview.Part(newEntry, amount, EntryPrice.shown(after.pricePerUnit()),
                EntryPrice.value(after.pricePerUnit(), after.amount()),
                RecordRef.of(before.location()), RecordRef.of(after.location()), before.dueDate(), after.dueDate(),
                before.chillFrom(), after.chillFrom(), after.opened(), after.openedOn(), after.frozenOn(),
                StockViews.containerType(after.containerType()), after.tareWeight(),
                passage == FreezerPassage.FREEZING, passage == FreezerPassage.THAWING,
                passage.isUnsuitableFor(entry.getProduct()));
    }
}
