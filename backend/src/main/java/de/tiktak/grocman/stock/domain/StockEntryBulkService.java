package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.ProductBulkService;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes many stock entries in one transaction of the database, all or nothing (W06.6), by the rules of the single
 * changes: a new location is a transfer of the whole entry (FM-BK-11, FM-BK-12, {@link PartChange}), a date that is set
 * right a correction (FM-BK-16, {@link DateCorrection}), note, container type and tare are no booking (FM-CT-2,
 * {@link StockEntryDetails}).
 *
 * <p>One request books at most one transaction per booking type, because a transaction has one type and one key
 * (FM-BK-4): first the transfer, then the correction. A due date typed beside a new location belongs to the transfer,
 * as in its own dialog; the correction sets right only what the transfer cannot say, a cleared due date and the day to
 * chill from. It comes last, so what the user typed wins over what the transfer proposes.
 */
@Service
public class StockEntryBulkService {

    /** Most entries of one request. */
    public static final int MAX_ENTRIES = ProductBulkService.MAX_PRODUCTS;
    private static final String ENTRIES_FIELD = "entries";
    private static final String TRANSFER_KEY_FIELD = "transferKeyId";
    private static final String CORRECTION_KEY_FIELD = "correctionKeyId";

    private final StockLedger ledger;
    private final StockEntryRepository entries;
    private final StockEntryDetails details;
    private final PartLocations locations;
    private final RecordReferences references;
    private final BookingHeads heads;
    private final StockViews views;
    private final InstallationCalendar calendar;

    StockEntryBulkService(StockLedger ledger, StockEntryRepository entries, StockEntryDetails details,
            PartLocations locations, RecordReferences references, BookingHeads heads, StockViews views,
            InstallationCalendar calendar) {
        this.ledger = ledger;
        this.entries = entries;
        this.details = details;
        this.locations = locations;
        this.references = references;
        this.heads = heads;
        this.views = views;
        this.calendar = calendar;
    }

    /** A line whose entry was found. */
    private record Named(String path, StockEntryEdits.Line line, StockEntry entry) {
    }

    /**
     * What becomes of one entry.
     *
     * @param moved its content after the transfer; {@code null}: it is not moved
     * @param corrected its content after the correction; {@code null}: no date is set right
     */
    private record Planned(StockEntry entry, @Nullable EntryContent moved, @Nullable EntryContent corrected,
            StockEntryDetails.@Nullable Changed details) {

        EntryContent after() {
            EntryContent transferred = moved == null ? entry.getContent() : moved;
            return corrected == null ? transferred : corrected;
        }
    }

    /**
     * Changes the entries.
     *
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}, naming {@code entries[i].version} of the entries
     *     that are not as the user has seen them
     * @throws ValidationException 400 with every violated rule
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockEntryEditsView change(StockEntryEdits edits) {
        List<Named> named = named(edits, ledger.lock(ids(edits)));
        List<FieldViolation> violations = unusable(edits, named);
        Instant occurredAt = heads.occurredAt(edits.head().withoutKey(), violations);
        List<Planned> planned = plan(edits, named, occurredAt, true, violations);
        List<TransactionDraft> drafts = new ArrayList<>();
        List<EntryChange> transfer = changes(planned, Planned::moved);
        if (!transfer.isEmpty()) {
            drafts.add(heads.check(BookingType.TRANSFER, TRANSFER_KEY_FIELD,
                    edits.head().withKey(edits.head().transferKeyId(), occurredAt), violations));
        }
        List<EntryChange> correction = changes(planned, Planned::corrected);
        if (!correction.isEmpty()) {
            drafts.add(heads.check(BookingType.INVENTORY, CORRECTION_KEY_FIELD,
                    edits.head().withKey(edits.head().correctionKeyId(), occurredAt), violations));
        }
        requireNone(violations);
        List<BookedTransaction> booked = drafts.stream().map(draft -> ledger.book(draft,
                draft.type() == BookingType.TRANSFER ? transfer : correction)).toList();
        details.apply(planned.stream().map(Planned::details).filter(Objects::nonNull).toList());
        return new StockEntryEditsView(views.transactions(booked),
                views.entries(planned.stream().map(Planned::entry).toList()));
    }

    /**
     * What {@link #change} would do now, without doing it. Whatever does that refuses, this refuses as well, but a
     * missing key and a missing confirmation (FM-BK-12), which it shows.
     */
    @Transactional(readOnly = true)
    public StockEntryEditsPreview preview(StockEntryEdits edits) {
        List<Named> named = named(edits, entries.findWithReferencesByIdIn(ids(edits)));
        List<FieldViolation> violations = unusable(edits, named);
        Instant occurredAt = heads.occurredAt(edits.head().withoutKey(), violations);
        List<Planned> planned = plan(edits, named, occurredAt, false, violations);
        StockEntryEditsPreview.Booking transfer = planned.stream().allMatch(next -> next.moved() == null) ? null
                : StockEntryEditsPreview.Booking.of(heads.preview(BookingType.TRANSFER, TRANSFER_KEY_FIELD,
                        edits.head().withKey(edits.head().transferKeyId(), occurredAt), violations));
        StockEntryEditsPreview.Booking correction = planned.stream().allMatch(next -> next.corrected() == null) ? null
                : StockEntryEditsPreview.Booking.of(heads.preview(BookingType.INVENTORY, CORRECTION_KEY_FIELD,
                        edits.head().withKey(edits.head().correctionKeyId(), occurredAt), violations));
        requireNone(violations);
        return new StockEntryEditsPreview(occurredAt, transfer, correction,
                planned.stream().map(StockEntryBulkService::shown).toList());
    }

    private static Set<Long> ids(StockEntryEdits edits) {
        return edits.lines().stream().map(StockEntryEdits.Line::stockEntryId).collect(Collectors.toSet());
    }

    private static String path(int index) {
        return FieldPaths.element(ENTRIES_FIELD, index);
    }

    // --- checking -----------------------------------------------------------------------------------------------

    /** The lines whose entry exists, once nothing is used up and nothing has changed since the user looked. */
    private static List<Named> named(StockEntryEdits edits, List<StockEntry> read) {
        Map<Long, StockEntry> found = read.stream().collect(Collectors.toMap(StockEntry::getId, Function.identity()));
        List<EntryBookings.Named> asked = new ArrayList<>();
        List<Named> named = new ArrayList<>();
        List<FieldViolation> stale = new ArrayList<>();
        for (StockEntryEdits.Line line : edits.lines()) {
            String path = path(asked.size());
            asked.add(new EntryBookings.Named(path, line.stockEntryId()));
            StockEntry entry = found.get(line.stockEntryId());
            if (entry != null) {
                named.add(new Named(path, line, entry));
                if (line.version() != entry.getVersion()) {
                    stale.add(new FieldViolation(path + "version", ErrorCodes.CONCURRENT_MODIFICATION));
                }
            }
        }
        EntryBookings.requireNoneUsedUp(asked, found);
        if (!stale.isEmpty()) {
            throw ConflictException.onFields(ErrorCodes.CONCURRENT_MODIFICATION, stale);
        }
        return named;
    }

    /** {@code UNKNOWN_ID} and {@code DUPLICATE} on the entries. */
    private static List<FieldViolation> unusable(StockEntryEdits edits, List<Named> named) {
        Set<Long> known = named.stream().map(next -> next.entry().getId()).collect(Collectors.toSet());
        Set<Long> seen = new HashSet<>();
        List<FieldViolation> violations = new ArrayList<>();
        for (int index = 0; index < edits.lines().size(); index++) {
            long id = edits.lines().get(index).stockEntryId();
            if (!known.contains(id)) {
                violations.add(new FieldViolation(path(index) + EntryBookings.ENTRY_FIELD,
                        ErrorCodes.FIELD_UNKNOWN_ID));
            } else if (!seen.add(id)) {
                violations.add(new FieldViolation(path(index) + EntryBookings.ENTRY_FIELD,
                        ErrorCodes.FIELD_DUPLICATE));
            }
        }
        return violations;
    }

    private static void requireNone(List<FieldViolation> violations) {
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    // --- planning -----------------------------------------------------------------------------------------------

    private List<Planned> plan(StockEntryEdits edits, List<Named> named, Instant occurredAt, boolean booking,
            List<FieldViolation> violations) {
        references.preload(List.of(), new RecordReferences.Ids(edits.lines().stream()
                .map(StockEntryEdits.Line::locationId).filter(Objects::nonNull).collect(Collectors.toSet()), Set.of(),
                edits.lines().stream().map(line -> line.details().containerTypeId().orElse(null))
                        .filter(Objects::nonNull).collect(Collectors.toSet()), Set.of()));
        PartChange.Rules rules = new PartChange.Rules(calendar.dayOf(occurredAt), edits.useDefaults(), booking);
        return named.stream().map(next -> plan(next, rules, violations)).toList();
    }

    private Planned plan(Named named, PartChange.Rules rules, List<FieldViolation> violations) {
        StockEntry entry = named.entry();
        StockEntryChanges changes = named.line().details();
        StockEntryDetails.Changed changed = changes.isEmpty() ? null
                : details.plan(named.path(), entry, changes, violations);
        if (named.line().locationId() == null) {
            return new Planned(entry, null, corrected(named, violations), changed);
        }
        EntryContent moved = new PartChange(named.path(), locations.findOther(
                named.path() + PartLocations.LOCATION_FIELD, named.line().locationId(), entry, violations), null, null,
                named.line().dueDate().orElse(null), named.line().freezingConfirmed())
                .appliedTo(entry, rules, violations);
        return new Planned(entry, moved, correctedAfterTransfer(named, moved), changed);
    }

    /** The entry is not moved: a date that is given has to change something, as in a correction of its own. */
    private static @Nullable EntryContent corrected(Named named, List<FieldViolation> violations) {
        DateCorrection dates = new DateCorrection(named.line().dueDate(), named.line().chillFrom());
        if (dates.firstGiven().isEmpty()) {
            return null;
        }
        dates.check(named.path(), named.entry().getProduct(), violations);
        EntryContent before = named.entry().getContent();
        EntryContent after = dates.appliedTo(named.entry().getProduct(), before);
        if (after.equals(before)) {
            violations.add(new FieldViolation(named.path() + dates.firstGiven().orElseThrow(),
                    ErrorCodes.FIELD_NOTHING_CHANGED));
        }
        return after;
    }

    /** What the transfer cannot say; nothing when it happens to leave the dates as the user typed them. */
    private static @Nullable EntryContent correctedAfterTransfer(Named named, EntryContent moved) {
        Patch<LocalDate> dueDate = named.line().dueDate();
        boolean cleared = dueDate.isPresent() && dueDate.value() == null;
        EntryContent after = new DateCorrection(cleared ? dueDate : Patch.absent(), named.line().chillFrom())
                .appliedTo(named.entry().getProduct(), moved);
        return after.equals(moved) ? null : after;
    }

    private static List<EntryChange> changes(List<Planned> planned, Function<Planned, @Nullable EntryContent> after) {
        return planned.stream().filter(next -> after.apply(next) != null)
                .<EntryChange>map(next -> new EntryChange.Change(next.entry(), after.apply(next), null)).toList();
    }

    // --- preview ------------------------------------------------------------------------------------------------

    private static StockEntryEditsPreview.Entry shown(Planned planned) {
        StockEntry entry = planned.entry();
        EntryContent before = entry.getContent();
        EntryContent after = planned.after();
        StockEntryDetails.Changed details = planned.details();
        FreezerPassage passage = FreezerPassage.between(before.location(), after.location());
        return new StockEntryEditsPreview.Entry(entry.getId(), RecordRef.of(entry.getProduct()),
                planned.moved() != null, planned.corrected() != null, RecordRef.of(before.location()),
                RecordRef.of(after.location()), before.dueDate(), after.dueDate(), before.chillFrom(),
                after.chillFrom(), after.frozenOn(),
                StockViews.containerType(details == null ? before.containerType() : details.containerType()),
                details == null ? before.tareWeight() : details.tareWeight(),
                details == null ? entry.getNote() : Notes.stored(details.note()),
                passage == FreezerPassage.FREEZING, passage == FreezerPassage.THAWING,
                passage.isUnsuitableFor(entry.getProduct()));
    }
}
