package de.tiktak.grocman.importing.domain;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code quantity_unit_conversions} without product: one conversion for each pair of units, which counts as
 * one record. A conversion GrocMan had before keeps its factor; one that an import created follows Grocy.
 */
final class ConversionPlan {

    private static final ImportEntity ENTITY = ImportEntity.UNIT_CONVERSION;

    /** The answers to a factor of 1 between two different units; labels {@code common.enum.OneToOne.<VALUE>}. */
    private enum OneToOne { LEAVE_OUT, TAKE }

    private final UnitConversionService service;
    private final ImportMappings mappings;
    private final Map<Long, RecordTarget<UnitDraft>> units;
    private final StageContext context;
    private final Map<String, ImportMapping> known;
    private final Map<Set<Long>, ConversionView> stored = new HashMap<>();
    private final List<PlannedChange> changes = new ArrayList<>();

    ConversionPlan(UnitConversionService service, ImportMappings mappings, Map<Long, RecordTarget<UnitDraft>> units,
            StageContext context) {
        this.service = service;
        this.mappings = mappings;
        this.units = units;
        this.context = context;
        this.known = mappings.of(ImportSource.GROCY, ENTITY);
    }

    /** The conversion of a pair to take over. */
    private record Chosen(GrocyConversion row, SourceRef ref, RecordTarget<UnitDraft> from,
            RecordTarget<UnitDraft> to, BigDecimal factor) {
    }

    List<PlannedChange> plan(List<GrocyConversion> conversions) {
        MasterRecords.all(page -> service.list(new ConversionFilter(null, ConversionScope.GLOBAL, null, null), page))
                .forEach(view -> stored.put(Set.of(view.fromUnit().id(), view.toUnit().id()), view));
        Collection<List<GrocyConversion>> pairs = pairs(conversions);
        context.report().read(ENTITY, pairs.size());
        pairs.forEach(this::planPair);
        return changes;
    }

    /** By what the units become in GrocMan, else by their numbers in Grocy. */
    private Collection<List<GrocyConversion>> pairs(List<GrocyConversion> conversions) {
        Map<Set<Object>, List<GrocyConversion>> pairs = new LinkedHashMap<>();
        for (GrocyConversion conversion : conversions) {
            RecordTarget<UnitDraft> from = unit(conversion.from());
            RecordTarget<UnitDraft> to = unit(conversion.to());
            Set<Object> pair = from != null && to != null && from != to ? Set.of(from, to)
                    : conversion.from() == conversion.to() ? Set.of(conversion.from())
                    : Set.of(conversion.from(), conversion.to());
            pairs.computeIfAbsent(pair, key -> new ArrayList<>()).add(conversion);
        }
        return pairs.values();
    }

    private @Nullable RecordTarget<UnitDraft> unit(long grocyId) {
        RecordTarget<UnitDraft> unit = units.get(grocyId);
        return unit == null || !unit.isAvailable() ? null : unit;
    }

    private void planPair(List<GrocyConversion> rows) {
        GrocyConversion row = rows.stream().filter(GrocyConversion::isExact).findFirst()
                .or(() -> rows.stream().filter(any -> any.storableFactor() != null).findFirst())
                .orElse(rows.getFirst());
        RecordTarget<UnitDraft> from = unit(row.from());
        RecordTarget<UnitDraft> to = unit(row.to());
        SourceRef ref = SourceRef.of(ENTITY, row.id(), name(from, row.from()) + " \u2192 " + name(to, row.to()));
        BigDecimal factor = row.storableFactor();
        if (from == null || to == null) {
            skip(ref, ImportMessageCode.CONVERSION_UNIT_MISSING,
                    ImportArgument.text(Long.toString(from == null ? row.from() : row.to())));
        } else if (from == to) {
            skip(ref, ImportMessageCode.CONVERSION_SAME_UNIT);
        } else if (factor == null) {
            skip(ref, ImportMessageCode.CONVERSION_FACTOR_NOT_USABLE);
        } else {
            Chosen chosen = new Chosen(row, ref, from, to, factor);
            sayContradictions(chosen, rows);
            planUsable(chosen, rows);
        }
    }

    private static String name(@Nullable RecordTarget<UnitDraft> unit, long grocyId) {
        return unit == null ? Long.toString(grocyId) : unit.leader().name();
    }

    /** Two units of Grocy that are one in GrocMan can each have a conversion of their own. */
    private void sayContradictions(Chosen chosen, List<GrocyConversion> rows) {
        for (GrocyConversion other : rows) {
            BigDecimal factor = other.storableFactor();
            if (unit(other.from()) == chosen.from() && factor != null && other.factor() != null
                    && factor.compareTo(chosen.factor()) != 0) {
                context.report().say(chosen.ref(), ImportMessageCode.CONVERSION_CONTRADICTORY,
                        ImportArgument.number(other.factor()), ImportArgument.number(chosen.factor()));
            }
        }
    }

    private void planUsable(Chosen chosen, List<GrocyConversion> rows) {
        ConversionView existing = existing(chosen);
        if (existing == null) {
            planNew(chosen);
            return;
        }
        boolean same = existing.factor().compareTo(factorInDirectionOf(existing, chosen, rows)) == 0;
        boolean own = rows.stream().map(row -> known.get(Long.toString(row.id())))
                .anyMatch(mapping -> mapping != null && mapping.isRecordCreated()
                        && mapping.getInternalId() == existing.id());
        if (!same && !own) {
            skip(chosen.ref(), ImportMessageCode.CONVERSION_KEPT,
                    ImportArgument.number(factorInDirectionOf(existing, chosen, rows)),
                    ImportArgument.number(existing.factor()), ImportArgument.text(existing.fromUnit().name()),
                    ImportArgument.text(existing.toUnit().name()));
        } else if (context.behaviour() == ImportBehaviour.SKIP) {
            add(chosen, Outcome.SKIPPED, own, existing::id);
        } else if (same) {
            add(chosen, Outcome.UNCHANGED, own, existing::id);
        } else {
            sayRounded(chosen);
            add(chosen, Outcome.UPDATED, true, () -> service.update(existing.id(), existing.version(),
                    draft(chosen, existing.note())).id());
        }
    }

    private @Nullable ConversionView existing(Chosen chosen) {
        StoredRecord<UnitDraft> from = chosen.from().stored();
        StoredRecord<UnitDraft> to = chosen.to().stored();
        return from == null || to == null ? null : stored.get(Set.of(from.id(), to.id()));
    }

    /** What Grocy says for the direction GrocMan keeps: its own row, else the reciprocal; 0 when that is too small. */
    private BigDecimal factorInDirectionOf(ConversionView existing, Chosen chosen, List<GrocyConversion> rows) {
        if (chosen.from().id() == existing.fromUnit().id()) {
            return chosen.factor();
        }
        BigDecimal other = rows.stream().filter(row -> unit(row.from()) == chosen.to())
                .map(GrocyConversion::storableFactor).filter(factor -> factor != null).findFirst()
                .orElseGet(chosen.row()::storableReciprocal);
        return other == null ? BigDecimal.ZERO : other;
    }

    private void planNew(Chosen chosen) {
        if (chosen.row().isOneToOne()) {
            String answer = context.answers().ask(ImportQuestion.choice(chosen.ref(),
                    ImportQuestionCode.CONVERSION_OF_ONE, ImportQuestion.choicesOf(OneToOne.values()),
                    OneToOne.LEAVE_OUT, true, ImportArgument.text(chosen.from().leader().name()),
                    ImportArgument.text(chosen.to().leader().name())), context.report());
            if (!OneToOne.TAKE.name().equals(answer)) {
                skip(chosen.ref(), ImportMessageCode.CONVERSION_NOT_CONFIRMED);
                return;
            }
        }
        sayRounded(chosen);
        add(chosen, Outcome.CREATED, true, () -> service.createGlobal(draft(chosen, null)).id());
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
        changes.add(PlannedChange.skipped(ENTITY));
    }

    private void add(Chosen chosen, Outcome outcome, boolean created, java.util.function.LongSupplier save) {
        changes.add(new PlannedChange(ENTITY, outcome, () -> mappings.note(known.get(chosen.ref().externalId()),
                ImportSource.GROCY, chosen.ref(), save.getAsLong(), created)));
    }
}
