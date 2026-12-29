package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Splits (FM-BK-13): parts of an entry become entries of their own, the rest stays in it. */
@Service
public class SplitService {

    private static final SplitDraft.Changes NO_CHANGES = new SplitDraft.Changes(null, null, null, false,
            EnteredDates.ofDueDate(null));

    private final EntryBookings bookings;
    private final EntryAmounts amounts;
    private final RecordReferences references;
    private final PartLocations locations;

    SplitService(EntryBookings bookings, EntryAmounts amounts, RecordReferences references,
            PartLocations locations) {
        this.bookings = bookings;
        this.amounts = amounts;
        this.references = references;
        this.locations = locations;
    }

    /**
     * @throws de.tiktak.grocman.common.error.ValidationException 400 with every violated rule
     * @throws BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED}, {@code STOCK_AMOUNT_EXCEEDED},
     *     {@code SPLIT_NOTHING_LEFT}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView book(SplitDraft draft) {
        return bookings.book(command(draft), planner(draft));
    }

    /** What {@link #book} would book now, without booking. */
    @Transactional(readOnly = true)
    public DivisionPreview preview(SplitDraft draft) {
        return bookings.preview(command(draft), planner(draft));
    }

    private static EntryBookings.Command command(SplitDraft draft) {
        return new EntryBookings.Command(BookingType.SPLIT, draft.head(), draft.useDefaults(),
                List.of(new EntryBookings.Named("", draft.stockEntryId(), draft.version())));
    }

    private EntryBookings.Planner<List<EntryDivision>> planner(SplitDraft draft) {
        return (found, rules, violations) -> plan(draft, found, rules, violations);
    }

    private List<EntryDivision> plan(SplitDraft draft, Map<Long, StockEntry> found, PartChange.Rules rules,
            List<FieldViolation> violations) {
        StockEntry entry = found.get(draft.stockEntryId());
        if (entry == null) {
            amounts.take(List.of(), violations);
            return List.of();
        }
        SplitDraft.Changes rest = draft.rest() == null ? NO_CHANGES : draft.rest();
        preload(draft.parts(), rest);
        List<EntryAmounts.Asked> asked = new ArrayList<>();
        List<EntryContent> contents = new ArrayList<>();
        for (SplitDraft.Part part : draft.parts()) {
            String path = FieldPaths.element("parts", asked.size());
            asked.add(new EntryAmounts.Asked(path, entry, part.amount(), part.unit()));
            contents.add(content(path, part.changes(), entry, rules, violations));
        }
        EntryContent kept = content("rest.", rest, entry, rules, violations);
        List<EntryAmounts.Taken> taken = amounts.take(asked, violations);
        List<EntryDivision.Part> parts = new ArrayList<>();
        for (int index = 0; index < taken.size(); index++) {
            parts.add(taken.get(index).toPart(contents.get(index)));
        }
        EntryDivision division = new EntryDivision(entry, parts, kept);
        if (division.rest().signum() == 0) {
            throw new BusinessRuleException(ErrorCodes.SPLIT_NOTHING_LEFT);
        }
        return List.of(division);
    }

    private void preload(List<SplitDraft.Part> parts, SplitDraft.Changes rest) {
        List<SplitDraft.Changes> changes = Stream.concat(parts.stream().map(SplitDraft.Part::changes),
                Stream.of(rest)).toList();
        references.preload(List.of(), new RecordReferences.Ids(ids(changes, SplitDraft.Changes::locationId),
                Set.of(), ids(changes, change -> change.container() == null ? null
                        : change.container().containerTypeId()), Set.of()));
    }

    private static Set<Long> ids(List<SplitDraft.Changes> changes,
            Function<SplitDraft.Changes, @Nullable Long> id) {
        return changes.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private EntryContent content(String path, SplitDraft.Changes changes, StockEntry entry, PartChange.Rules rules,
            List<FieldViolation> violations) {
        changes.dates().check(path, violations);
        return new PartChange(path, locations.find(path + "locationId", changes.locationId(), entry, violations),
                changes.opened(), container(path, changes.container(), entry, violations), changes.dates(),
                changes.freezingConfirmed()).appliedTo(entry, rules, violations);
    }

    /** FM-CT-2, FM-CT-4: a container of its own replaces type and tare together; a tare that is given wins. */
    private PartChange.@Nullable Container container(String path, SplitDraft.@Nullable Container container,
            StockEntry entry, List<FieldViolation> violations) {
        if (container == null) {
            return null;
        }
        ContainerType type = references.containerType(path + "container.containerTypeId",
                container.containerTypeId(), entry.getContent().containerType(), violations);
        return new PartChange.Container(type, container.tareWeight() != null || type == null
                ? container.tareWeight() : type.getTareWeight());
    }
}
