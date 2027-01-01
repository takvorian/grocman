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
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code quantity_units}: Grocy knows names, plural and description; kind, abbreviation and decimals of a new
 * unit are asked. A unit GrocMan has is also recognised by its abbreviation ("g" is the gram). One object per plan: it
 * keeps the abbreviations given out.
 */
final class UnitAdapter implements NamedRecordAdapter<UnitDraft> {

    private static final String PLURAL = "name_plural";
    private static final String ABBREVIATION = "abbreviation";
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");
    /** What a household that names a unit of its own has: a tin, a net. What it holds says nothing about its kind. */
    private static final UnitKind PROPOSED_KIND = UnitKind.PACKAGE;
    private static final int PROPOSED_DECIMALS = 1;

    private final UnitService units;
    private final Set<String> abbreviations = new HashSet<>();

    UnitAdapter(UnitService units) {
        this.units = units;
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
                                view.decimals(), view.description(), view.active()))
                        .recognisedBy(view.abbreviation()))
                .toList();
        stored.forEach(unit -> abbreviations.add(UniqueNames.comparisonKey(unit.draft().abbreviation())));
        return stored;
    }

    @Override
    public UnitDraft merged(UnitDraft current, GrocyRecord record, StageContext context) {
        String plural = plural(record, context.report());
        return new UnitDraft(record.name(), plural == null ? current.namePlural() : plural, current.abbreviation(),
                current.kind(), current.decimals(),
                record.descriptionOr(current.description()),
                record.activeOr(current.active()));
    }

    @Override
    public @Nullable UnitDraft created(GrocyRecord record, StageContext context) {
        String plural = plural(record, context.report());
        if (plural == null) {
            plural = askedPlural(record, context);
        }
        String kind = context.answers().ask(ImportQuestion.choice(record, ImportQuestionCode.UNIT_KIND,
                ImportQuestion.choicesOf(UnitKind.values()), PROPOSED_KIND, true), context.report());
        String abbreviation = askedAbbreviation(record, context);
        String decimals = context.answers().ask(ImportQuestion.wholeNumber(record,
                ImportQuestionCode.UNIT_DECIMALS, PROPOSED_DECIMALS,
                Unit.MIN_DECIMALS, Unit.MAX_DECIMALS), context.report());
        return plural == null || kind == null || abbreviation == null || decimals == null ? null
                : new UnitDraft(record.name(), plural, abbreviation, UnitKind.valueOf(kind),
                        Integer.parseInt(decimals), record.description(), record.active());
    }

    /** The plural of Grocy; {@code null} when it has none, or none GrocMan can store. */
    private static @Nullable String plural(GrocyRecord record, StageReport report) {
        if (record.row().isUnreadableText(PLURAL)) {
            report.sayNotReadable(record.ref(), record.row(), PLURAL);
            return null;
        }
        String sent = record.row().text(PLURAL);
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
        ImportQuestion question = ImportQuestion.text(record, ImportQuestionCode.UNIT_PLURAL, record.name(),
                Unit.NAME_MAX_LENGTH);
        String answer = context.answers().ask(question, UnitAdapter::isPlural, context.report());
        if (answer != null && !isPlural(answer)) {
            context.report().say(question, ImportMessageCode.ANSWER_NOT_USABLE, question.label(),
                    ImportArgument.text(answer));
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

    private @Nullable String askedAbbreviation(GrocyRecord record, StageContext context) {
        String proposal = isFreeAbbreviation(record.name()) ? record.name() : null;
        ImportQuestion question = ImportQuestion.text(record, ImportQuestionCode.UNIT_ABBREVIATION, proposal,
                Unit.ABBREVIATION_MAX_LENGTH);
        String answer = context.answers().ask(question, this::isFreeAbbreviation, context.report());
        if (answer == null) {
            return null;
        }
        if (!isAbbreviation(answer)) {
            context.report().say(question, ImportMessageCode.ANSWER_NOT_USABLE, question.label(),
                    ImportArgument.text(answer));
            return null;
        }
        if (!abbreviations.add(UniqueNames.comparisonKey(answer))) {
            context.report().say(question, ImportMessageCode.ANSWER_ABBREVIATION_TAKEN,
                    ImportArgument.text(answer));
            return null;
        }
        return answer;
    }

    private boolean isFreeAbbreviation(String text) {
        return isAbbreviation(text) && !abbreviations.contains(UniqueNames.comparisonKey(text));
    }

    /** The rules of {@link UnitService}: valid, short enough, never only digits (that would be a number, API-C-9). */
    private static boolean isAbbreviation(String text) {
        try {
            UniqueNames.requireValidName(ABBREVIATION, text, Unit.ABBREVIATION_MAX_LENGTH);
            return !DIGITS.matcher(UniqueNames.comparisonKey(text)).matches();
        } catch (ValidationException refused) {
            return false;
        }
    }

    @Override
    public boolean isActive(UnitDraft draft) {
        return draft.active();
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
