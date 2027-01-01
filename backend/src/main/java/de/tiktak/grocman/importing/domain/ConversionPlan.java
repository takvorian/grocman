package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.ConversionDraft;
import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import de.tiktak.grocman.masterdata.domain.UnitDraft;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code quantity_unit_conversions}, those without product or those of one product ({@link Owner}): one
 * conversion for each pair of units, which counts as one record. A conversion GrocMan had before keeps its factor; one
 * that an import created follows Grocy, also when Grocy has it under another number since. A factor of 1 is only taken
 * over when the user has confirmed it.
 */
final class ConversionPlan {

    /** No key of a name contains it: white space in names is a single space. */
    private static final String SUBJECT_SEPARATOR = "\n";
    /** In place of a unit the row does not name, or not in a readable way. */
    private static final String UNKNOWN_UNIT = "?";
    private static final String ARROW = " \u2192 ";
    /** Names whose keys differ only behind so many characters count as one subject: it has a column to fit into. */
    private static final int SUBJECT_KEY_LENGTH = 190;

    /** The answers to a factor of 1 between two different units; labels {@code common.enum.OneToOne.<VALUE>}. */
    private enum OneToOne { LEAVE_OUT, TAKE }

    /**
     * Whose conversions they are. What {@code create} and {@code update} answer is asked when the change is carried
     * out: the id of the conversion, {@code null} when GrocMan refused its product, whose conversions then stay as they
     * are. They get the draft as a supplier, because a unit the import creates has its id only by then.
     *
     * @param product as Grocy names it; {@code null} for the global ones
     * @param inherited what counts without a conversion of the owner's own
     */
    record Owner(ImportEntity entity, @Nullable GrocyRecord product,
            Function<Supplier<ConversionDraft>, Supplier<@Nullable Long>> create,
            BiFunction<ConversionView, Supplier<ConversionDraft>, Supplier<@Nullable Long>> update,
            List<Conversion> inherited) {
    }

    /** 1 {@code from} = {@code factor} x {@code to}, by the ids of the units ({@link RecordTarget#id}). */
    record Conversion(long from, long to, BigDecimal factor) {

        static Conversion of(ConversionView view) {
            return new Conversion(view.fromUnit().id(), view.toUnit().id(), view.factor());
        }

        private boolean isOf(long one, long other) {
            return from == one && to == other || from == other && to == one;
        }
    }

    private final Owner owner;
    private final NamedRecordPlan<UnitDraft> units;
    private final StageContext context;
    private final KnownOrigins known;
    private final Map<Set<Long>, ConversionView> stored = new HashMap<>();
    /** Conversions of GrocMan that belong to a pair Grocy has. */
    private final Set<Long> met = new HashSet<>();
    /** What is created or gets another factor. */
    private final List<Chosen> saved = new ArrayList<>();
    private final Set<Long> replaced = new HashSet<>();
    private final List<PlannedChange> changes = new ArrayList<>();

    /** @param present the conversions the owner has */
    ConversionPlan(Owner owner, KnownOrigins known, NamedRecordPlan<UnitDraft> units, List<ConversionView> present,
            StageContext context) {
        this.owner = owner;
        this.units = units;
        this.context = context;
        this.known = known;
        present.forEach(view -> stored.put(Set.of(view.fromUnit().id(), view.toUnit().id()), view));
    }

    /** For the conversions that count for every product. */
    static ConversionPlan global(UnitConversionService service, ImportMappings mappings,
            NamedRecordPlan<UnitDraft> units, StageContext context) {
        return new ConversionPlan(new Owner(ImportEntity.UNIT_CONVERSION, null,
                draft -> () -> service.createGlobal(draft.get()).id(),
                (view, draft) -> () -> service.update(view.id(), view.version(), draft.get()).id(), List.of()),
                mappings.of(ImportSource.GROCY, ImportEntity.UNIT_CONVERSION), units,
                MasterRecords.all(page -> service.list(
                        new ConversionFilter(null, ConversionScope.GLOBAL, null, null), page)), context);
    }

    /** The conversion of a pair to take over. */
    private record Chosen(GrocyConversion row, SourceRef ref, RecordTarget<UnitDraft> from,
            RecordTarget<UnitDraft> to, BigDecimal factor) {
    }

    List<PlannedChange> plan(List<GrocyConversion> conversions) {
        Collection<List<GrocyConversion>> pairs = pairs(conversions, units);
        context.report().read(owner.entity(), pairs.size());
        pairs.forEach(this::planPair);
        return changes;
    }

    /** Conversions of the owner GrocMan already had for a pair that Grocy has. */
    Set<Long> met() {
        return met;
    }

    /** The conversions the owner has after the import. */
    List<Conversion> after() {
        return Stream.concat(
                stored.values().stream().filter(view -> !replaced.contains(view.id())).map(Conversion::of),
                saved.stream().map(chosen -> new Conversion(chosen.from().id(), chosen.to().id(), chosen.factor())))
                .toList();
    }

    /** @param conversions all rows of Grocy this plan was made from */
    void sayGone(List<GrocyConversion> conversions) {
        Set<String> numbers = conversions.stream().map(row -> Long.toString(row.id())).collect(Collectors.toSet());
        Set<Long> others = stored.values().stream().map(ConversionView::id).filter(id -> !met.contains(id))
                .collect(Collectors.toSet());
        long gone = known.goneInSource(numbers::contains, others);
        if (gone > 0) {
            context.report().say(owner.entity(), ImportMessageCode.GONE_IN_SOURCE, ImportArgument.number(gone));
        }
    }

    /** By what the units become in GrocMan, else by their numbers in Grocy. */
    static Collection<List<GrocyConversion>> pairs(List<GrocyConversion> conversions,
            NamedRecordPlan<UnitDraft> units) {
        Map<Set<Object>, List<GrocyConversion>> pairs = new LinkedHashMap<>();
        for (GrocyConversion conversion : conversions) {
            RecordTarget<UnitDraft> from = units.target(conversion.from());
            RecordTarget<UnitDraft> to = units.target(conversion.to());
            Set<Object> pair = from != null && to != null && from != to ? Set.of(from, to)
                    : conversion.from() == conversion.to() ? Set.of(conversion.from())
                    : Set.of(conversion.from(), conversion.to());
            pairs.computeIfAbsent(pair, key -> new ArrayList<>()).add(conversion);
        }
        return pairs.values();
    }

    private @Nullable RecordTarget<UnitDraft> unit(long grocyId) {
        return units.target(grocyId);
    }

    /**
     * Of two units of Grocy that are one in GrocMan, the one that is called like it says what it holds: a unit called
     * otherwise now can be another thing by now.
     */
    private void planPair(List<GrocyConversion> all) {
        all.forEach(this::sayNotReadable);
        List<GrocyConversion> called = all.stream()
                .filter(row -> !units.isCalledOtherwise(row.from()) && !units.isCalledOtherwise(row.to())).toList();
        List<GrocyConversion> rows = called.isEmpty() ? all : called;
        GrocyConversion row = rows.stream().filter(GrocyConversion::isExact).findFirst()
                .or(() -> rows.stream().filter(any -> any.storableFactor() != null).findFirst())
                .orElse(rows.getFirst());
        RecordTarget<UnitDraft> from = unit(row.from());
        RecordTarget<UnitDraft> to = unit(row.to());
        SourceRef ref = ref(row);
        BigDecimal factor = row.storableFactor();
        if (row.unreadable() != null) {
            changes.add(PlannedChange.skipped(owner.entity()));
        } else if (from == null || to == null) {
            skip(ref, ImportMessageCode.CONVERSION_UNIT_MISSING,
                    ImportArgument.text(Long.toString(from == null ? row.from() : row.to())));
        } else if (from == to) {
            skip(ref, ImportMessageCode.CONVERSION_SAME_UNIT);
        } else if (factor == null) {
            skip(ref, ImportMessageCode.CONVERSION_FACTOR_NOT_USABLE);
        } else {
            Chosen chosen = new Chosen(row, ref, from, to, factor);
            sayContradictions(chosen, rows);
            all.stream().filter(other -> !rows.contains(other)).forEach(other -> sayLeftOut(other, chosen));
            planUsable(chosen, rows);
        }
    }

    /** Also of a row beside a readable one of the opposite direction, which is taken. */
    private void sayNotReadable(GrocyConversion row) {
        GrocyConversion.Unreadable unreadable = row.unreadable();
        if (unreadable != null) {
            context.report().sayLeftOut(ref(row), unreadable.column(), unreadable.sent());
        }
    }

    private void sayLeftOut(GrocyConversion other, Chosen chosen) {
        boolean sameDirection = unit(other.from()) == chosen.from();
        BigDecimal factor = other.storableFactor();
        if (factor != null && other.factor() != null && !(sameDirection ? factor.compareTo(chosen.factor()) == 0
                : chosen.row().fitsOpposite(other))) {
            context.report().say(ref(other), ImportMessageCode.CONVERSION_OF_RENAMED_UNIT,
                    ImportArgument.number(other.factor()), ImportArgument.number(chosen.factor()),
                    ImportArgument.text(chosen.ref().name()));
        }
    }

    private SourceRef ref(GrocyConversion row) {
        String pair = name(row.from()) + ARROW + name(row.to());
        return SourceRef.of(owner.entity(), row.id(),
                owner.product() == null ? pair : owner.product().name() + ": " + pair);
    }

    /** As Grocy names the unit, which can share its record of GrocMan with one of another name. */
    private String name(long grocyId) {
        GrocyRecord unit = units.record(grocyId);
        return unit != null ? unit.name() : grocyId == 0 ? UNKNOWN_UNIT : Long.toString(grocyId);
    }

    /**
     * What the user confirms: that these two units are equal, whichever of them the row begins with, and for which
     * product.
     */
    private String subject(GrocyConversion row) {
        Stream<String> pair = Stream.of(row.from(), row.to()).map(this::name).map(UniqueNames::comparisonKey).sorted();
        return owner.product() == null ? pair.collect(Collectors.joining(SUBJECT_SEPARATOR))
                : Stream.concat(Stream.of(owner.product().key()), pair)
                        .map(key -> LogText.cut(key, SUBJECT_KEY_LENGTH))
                        .collect(Collectors.joining(SUBJECT_SEPARATOR));
    }

    /**
     * Two units of Grocy that are one in GrocMan can each have a conversion of their own, and the two directions of a
     * pair need not fit each other.
     */
    private void sayContradictions(Chosen chosen, List<GrocyConversion> rows) {
        for (GrocyConversion other : rows) {
            BigDecimal factor = other.storableFactor();
            if (unit(other.from()) == chosen.from() && factor != null && other.factor() != null
                    && factor.compareTo(chosen.factor()) != 0) {
                context.report().say(chosen.ref(), ImportMessageCode.CONVERSION_CONTRADICTORY,
                        ImportArgument.number(other.factor()), ImportArgument.number(chosen.factor()));
            } else if (unit(other.from()) == chosen.to() && other.factor() != null
                    && !chosen.row().fitsOpposite(other)) {
                context.report().say(chosen.ref(), ImportMessageCode.CONVERSION_OPPOSITE_CONTRADICTORY,
                        ImportArgument.number(other.factor()), ImportArgument.number(chosen.factor()));
            }
        }
    }

    private void planUsable(Chosen chosen, List<GrocyConversion> rows) {
        ConversionView existing = existing(chosen);
        if (existing == null) {
            if (repeatsInherited(chosen, rows)) {
                changes.add(PlannedChange.none(owner.entity(), Outcome.UNCHANGED));
            } else {
                planNew(chosen);
            }
            return;
        }
        met.add(existing.id());
        boolean same = isSame(Conversion.of(existing), chosen, rows);
        boolean own = known.isCreatedByImport(existing.id());
        if (!same && !own) {
            skip(chosen.ref(), ImportMessageCode.CONVERSION_KEPT,
                    ImportArgument.number(factorFrom(existing.fromUnit().id(), chosen, rows)),
                    ImportArgument.number(existing.factor()), ImportArgument.text(existing.fromUnit().name()),
                    ImportArgument.text(existing.toUnit().name()));
        } else if (!own) {
            context.report().say(chosen.ref(), ImportMessageCode.RECOGNISED, ImportArgument.text(
                    existing.fromUnit().name() + ARROW + existing.toUnit().name()));
            add(chosen, Outcome.UNCHANGED, false, existing::id);
        } else if (context.behaviour() == ImportBehaviour.SKIP) {
            add(chosen, Outcome.SKIPPED, true, existing::id);
        } else if (same) {
            add(chosen, Outcome.UNCHANGED, true, existing::id);
        } else if (isConfirmed(chosen)) {
            sayRounded(chosen);
            replaced.add(existing.id());
            saved.add(chosen);
            add(chosen, Outcome.UPDATED, true, owner.update().apply(existing,
                    () -> draft(chosen, existing.note())));
        }
    }

    private @Nullable ConversionView existing(Chosen chosen) {
        return stored.get(Set.of(chosen.from().id(), chosen.to().id()));
    }

    /** One that says for a product what counts for every product anyway. */
    private boolean repeatsInherited(Chosen chosen, List<GrocyConversion> rows) {
        return owner.inherited().stream()
                .anyMatch(other -> other.isOf(chosen.from().id(), chosen.to().id()) && isSame(other, chosen, rows));
    }

    private boolean isSame(Conversion present, Chosen chosen, List<GrocyConversion> rows) {
        return present.factor().compareTo(factorFrom(present.from(), chosen, rows)) == 0;
    }

    /** What Grocy says for the direction GrocMan keeps: its own row, else the reciprocal; 0 when that is too small. */
    private BigDecimal factorFrom(long fromUnitId, Chosen chosen, List<GrocyConversion> rows) {
        if (chosen.from().id() == fromUnitId) {
            return chosen.factor();
        }
        BigDecimal other = rows.stream().filter(row -> unit(row.from()) == chosen.to())
                .map(GrocyConversion::storableFactor).filter(factor -> factor != null).findFirst()
                .orElseGet(chosen.row()::storableReciprocal);
        return other == null ? BigDecimal.ZERO : other;
    }

    private void planNew(Chosen chosen) {
        if (isConfirmed(chosen)) {
            sayRounded(chosen);
            saved.add(chosen);
            add(chosen, Outcome.CREATED, true, owner.create().apply(() -> draft(chosen, null)));
        }
    }

    /** Asks about a factor of 1; without the confirmation the conversion is left out, or as it is. */
    private boolean isConfirmed(Chosen chosen) {
        if (!chosen.row().isOneToOne()) {
            return true;
        }
        ImportQuestion question = question(chosen);
        String answer = context.answers().ask(question, context.report());
        if (OneToOne.TAKE.name().equals(answer)) {
            return true;
        }
        if (answer != null) { // else the report says already what is wrong with it
            context.report().say(question, ImportMessageCode.CONVERSION_NOT_CONFIRMED);
        }
        changes.add(PlannedChange.skipped(owner.entity()));
        return false;
    }

    /** With the names of GrocMan as well where Grocy calls a unit otherwise: for those the answer counts. */
    private ImportQuestion question(Chosen chosen) {
        List<String> names = new ArrayList<>(List.of(name(chosen.row().from()), name(chosen.row().to())));
        List<String> ofGrocMan = List.of(chosen.from().name(), chosen.to().name());
        boolean same = names.stream().map(UniqueNames::comparisonKey).toList()
                .equals(ofGrocMan.stream().map(UniqueNames::comparisonKey).toList());
        if (!same) {
            names.addAll(ofGrocMan);
        }
        return ImportQuestion.choice(chosen.ref(), subject(chosen.row()),
                same ? ImportQuestionCode.CONVERSION_OF_ONE : ImportQuestionCode.CONVERSION_OF_ONE_OTHER_NAMES,
                ImportQuestion.choicesOf(OneToOne.values()), OneToOne.LEAVE_OUT, true,
                names.stream().map(ImportArgument::text).toArray(ImportArgument[]::new));
    }

    private void sayRounded(Chosen chosen) {
        BigDecimal sent = chosen.row().factor();
        if (sent != null && !chosen.row().isExact()) {
            context.report().say(chosen.ref(), ImportMessageCode.CONVERSION_ROUNDED, ImportArgument.number(sent),
                    ImportArgument.number(chosen.factor()));
        }
    }

    private static ConversionDraft draft(Chosen chosen, @Nullable String note) {
        return new ConversionDraft(chosen.from().id(), chosen.to().id(), chosen.factor(), note);
    }

    private void skip(SourceRef ref, ImportMessageCode code, ImportArgument... arguments) {
        context.report().say(ref, code, arguments);
        changes.add(PlannedChange.skipped(owner.entity()));
    }

    private void add(Chosen chosen, Outcome outcome, boolean created, Supplier<@Nullable Long> save) {
        changes.add(new PlannedChange(owner.entity(), outcome, () -> {
            Long id = save.get();
            if (id == null) {
                context.report().nothingChanged(chosen.ref());
                return Outcome.SKIPPED;
            }
            context.origins().note(known.of(chosen.ref()), ImportSource.GROCY, chosen.ref(), id, created);
            return outcome;
        }));
    }
}
