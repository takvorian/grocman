package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitDraft;
import de.tiktak.grocman.masterdata.domain.UnitFilter;
import de.tiktak.grocman.masterdata.domain.UnitService;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code quantity_units}: Grocy knows names, plural and description; kind, abbreviation and decimals of a new
 * unit are asked. One object per plan: it keeps the abbreviations given out.
 */
final class UnitAdapter implements NamedRecordAdapter<UnitDraft> {

    private static final String ABBREVIATION = "abbreviation";
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");
    private static final int DECIMALS_OF_MEASURES = 3;
    private static final int DECIMALS_OF_OTHERS = 1;

    private final UnitService units;
    private final List<GrocyConversion> conversions;
    private final Set<String> abbreviations = new HashSet<>();

    /** @param conversions the global ones of Grocy: they tell what kind a unit is */
    UnitAdapter(UnitService units, List<GrocyConversion> conversions) {
        this.units = units;
        this.conversions = conversions;
    }

    @Override
    public ImportEntity entity() {
        return ImportEntity.UNIT;
    }

    @Override
    public List<StoredRecord<UnitDraft>> stored() {
        List<StoredRecord<UnitDraft>> stored = MasterRecords
                .all(page -> units.list(new UnitFilter(null, null, null), page)).stream()
                .map(view -> new StoredRecord<>(view.id(), view.version(), view.name(),
                        new UnitDraft(view.name(), view.namePlural(), view.abbreviation(), view.kind(),
                                view.decimals(), view.description(), view.active())))
                .toList();
        stored.forEach(unit -> abbreviations.add(UniqueNames.comparisonKey(unit.draft().abbreviation())));
        return stored;
    }

    @Override
    public UnitDraft merged(UnitDraft current, GrocyRecord record, StageContext context) {
        String plural = plural(record, context.report());
        return new UnitDraft(record.name(), plural == null ? current.namePlural() : plural, current.abbreviation(),
                current.kind(), current.decimals(),
                record.description() == null ? current.description() : record.description(), record.active());
    }

    @Override
    public @Nullable UnitDraft created(GrocyRecord record, Map<Long, RecordTarget<UnitDraft>> targets,
            StageContext context) {
        String plural = plural(record, context.report());
        if (plural == null) {
            plural = askedPlural(record, context);
        }
        UnitKind proposed = proposedKind(record, targets);
        String kind = context.answers().ask(ImportQuestion.choice(record.ref(), ImportQuestionCode.UNIT_KIND,
                ImportQuestion.choicesOf(UnitKind.values()), proposed, true), context.report());
        String abbreviation = askedAbbreviation(record, context);
        String decimals = context.answers().ask(ImportQuestion.wholeNumber(record.ref(),
                ImportQuestionCode.UNIT_DECIMALS, proposed.isMeasure() ? DECIMALS_OF_MEASURES : DECIMALS_OF_OTHERS,
                Unit.MIN_DECIMALS, Unit.MAX_DECIMALS), context.report());
        return plural == null || kind == null || abbreviation == null || decimals == null ? null
                : new UnitDraft(record.name(), plural, abbreviation, UnitKind.valueOf(kind),
                        Integer.parseInt(decimals), record.description(), record.active());
    }

    /** The plural of Grocy; {@code null} when it has none, or none GrocMan can store. */
    private static @Nullable String plural(GrocyRecord record, StageReport report) {
        String sent = record.row().text("name_plural");
        String plural = sent == null ? "" : UniqueNames.displayName(sent);
        if (plural.isEmpty()) {
            return null;
        }
        if (!isPlural(plural)) {
            report.say(record.ref(), ImportMessageCode.PLURAL_NOT_USABLE);
            return null;
        }
        return plural;
    }

    private static @Nullable String askedPlural(GrocyRecord record, StageContext context) {
        ImportQuestion question = ImportQuestion.text(record.ref(), ImportQuestionCode.UNIT_PLURAL, record.name(),
                Unit.NAME_MAX_LENGTH);
        String answer = context.answers().ask(question, context.report());
        if (answer != null && !isPlural(answer)) {
            context.report().say(record.ref(), ImportMessageCode.ANSWER_NOT_USABLE,
                    ImportQuestionCode.UNIT_PLURAL.label(), ImportArgument.text(answer));
            return null;
        }
        return answer;
    }

    private static boolean isPlural(String text) {
        try {
            UniqueNames.requireValidFreeName("namePlural", text, Unit.NAME_MAX_LENGTH);
            return true;
        } catch (ValidationException refused) {
            return false;
        }
    }

    /** From the first conversion to a unit GrocMan already has; a factor of 1 says nothing. */
    private UnitKind proposedKind(GrocyRecord record, Map<Long, RecordTarget<UnitDraft>> targets) {
        long id = record.row().id();
        for (GrocyConversion conversion : conversions) {
            boolean concerned = conversion.from() == id || conversion.to() == id;
            if (concerned && conversion.factor() != null && !conversion.isOneToOne()) {
                RecordTarget<UnitDraft> other = targets
                        .get(conversion.from() == id ? conversion.to() : conversion.from());
                StoredRecord<UnitDraft> stored = other == null ? null : other.stored();
                if (stored != null) {
                    return stored.draft().kind();
                }
            }
        }
        return UnitKind.PACKAGE;
    }

    private @Nullable String askedAbbreviation(GrocyRecord record, StageContext context) {
        String proposal = isAbbreviation(record.name())
                && !abbreviations.contains(UniqueNames.comparisonKey(record.name())) ? record.name() : null;
        ImportQuestion question = ImportQuestion.text(record.ref(), ImportQuestionCode.UNIT_ABBREVIATION, proposal,
                Unit.ABBREVIATION_MAX_LENGTH);
        String answer = context.answers().ask(question, context.report());
        if (answer == null) {
            return null;
        }
        if (!isAbbreviation(answer)) {
            context.report().say(record.ref(), ImportMessageCode.ANSWER_NOT_USABLE,
                    ImportQuestionCode.UNIT_ABBREVIATION.label(), ImportArgument.text(answer));
            return null;
        }
        if (!abbreviations.add(UniqueNames.comparisonKey(answer))) {
            context.report().say(record.ref(), ImportMessageCode.ANSWER_ABBREVIATION_TAKEN,
                    ImportArgument.text(answer));
            return null;
        }
        return answer;
    }

    /** The rules of {@link UnitService}: valid, short enough and never only digits, which would be a number (API-C-9). */
    private static boolean isAbbreviation(String text) {
        try {
            UniqueNames.requireValidName(ABBREVIATION, text, Unit.ABBREVIATION_MAX_LENGTH);
            return !DIGITS.matcher(UniqueNames.comparisonKey(text)).matches();
        } catch (ValidationException refused) {
            return false;
        }
    }

    @Override
    public long create(UnitDraft draft) {
        return units.create(draft).id();
    }

    @Override
    public void update(StoredRecord<UnitDraft> stored, UnitDraft draft) {
        units.update(stored.id(), stored.version(), draft);
    }
}
