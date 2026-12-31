package de.tiktak.grocman.importing.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a stage counts, says and asks. Written by one thread; {@link #counts} may be read by others meanwhile (the
 * progress of a run).
 */
final class StageReport {

    /** What a preview says once per kind, with the number of times, instead of each time. */
    private static final Map<String, ImportMessageCode> COUNTED = Map.of(
            ImportMessageCode.RECOGNISED.name(), ImportMessageCode.RECOGNISED_COUNT,
            ImportMessageCode.RECOGNISED_OTHER_UNIT.name(), ImportMessageCode.RECOGNISED_COUNT,
            ImportMessageCode.BARCODE_CONTENT_DIFFERS.name(), ImportMessageCode.BARCODE_CONTENT_DIFFERS_COUNT,
            ImportMessageCode.STOCK_NEGATIVE.name(), ImportMessageCode.STOCK_NEGATIVE_COUNT,
            ImportMessageCode.STOCK_NEGATIVE_NOWHERE.name(), ImportMessageCode.STOCK_NEGATIVE_COUNT,
            ImportMessageCode.STOCK_NEGATIVE_ELSEWHERE.name(), ImportMessageCode.STOCK_NEGATIVE_COUNT);

    /** What is true of a record also when nothing about it was changed. */
    private static final Set<String> STAYS_TRUE = Set.of(ImportMessageCode.PRODUCT_OF_GONE_ROW.name(),
            ImportMessageCode.STOCK_NEGATIVE.name(), ImportMessageCode.STOCK_NEGATIVE_NOWHERE.name(),
            ImportMessageCode.STOCK_NEGATIVE_ELSEWHERE.name());

    private final Map<ImportEntity, EntityCounts> counts = new ConcurrentHashMap<>();
    private final List<ImportNotice> notices = new ArrayList<>();
    private final List<ImportNotice> previewOnly = new ArrayList<>();
    private final List<ImportQuestion> questions = new ArrayList<>();

    StageReport(Collection<ImportEntity> entities) {
        entities.forEach(entity -> counts.put(entity, EntityCounts.NONE));
    }

    void read(ImportEntity entity, int records) {
        counts.computeIfPresent(entity, (key, count) -> count.plusRead(records));
    }

    void count(ImportEntity entity, Outcome outcome) {
        counts.computeIfPresent(entity, (key, count) -> count.plus(outcome));
    }

    /** What was counted, said and asked up to a moment. */
    record State(Map<ImportEntity, EntityCounts> counts, List<ImportNotice> notices, List<ImportNotice> previewOnly,
            List<ImportQuestion> questions) {
    }

    State state() {
        return new State(counts(), List.copyOf(notices), List.copyOf(previewOnly), List.copyOf(questions));
    }

    /** Forgets everything since then: it was rolled back. */
    void backTo(State earlier) {
        counts.putAll(earlier.counts());
        replace(notices, earlier.notices());
        replace(previewOnly, earlier.previewOnly());
        replace(questions, earlier.questions());
    }

    private static <T> void replace(List<T> present, List<T> earlier) {
        present.clear();
        present.addAll(earlier);
    }

    /** About the whole stage. */
    void say(ImportMessageCode code, ImportArgument... arguments) {
        notices.add(ImportNotice.of(code, arguments));
    }

    void say(ImportEntity entity, ImportMessageCode code, ImportArgument... arguments) {
        notices.add(ImportNotice.of(entity, code, arguments));
    }

    void say(SourceRef record, ImportMessageCode code, ImportArgument... arguments) {
        notices.add(ImportNotice.of(record, null, code, arguments));
    }

    /** Something in a row that cannot be read ({@link GrocyRow#isUnreadable}) is not taken over. */
    void sayNotReadable(SourceRef record, GrocyRow row, String column) {
        say(record, ImportMessageCode.VALUE_NOT_READABLE, ImportArgument.text(column),
                ImportArgument.text(row.asSent(column)));
    }

    /** Nobody knows what a row is, or what it says at all, because one of its values cannot be read. */
    void sayLeftOut(SourceRef record, String column, String sent) {
        say(record, ImportMessageCode.ROW_NOT_READABLE, ImportArgument.text(column), ImportArgument.text(sent));
    }

    /** About something only a run can tell: a preview says so. */
    void sayInPreview(SourceRef record, ImportMessageCode code, ImportArgument... arguments) {
        previewOnly.add(ImportNotice.of(record, null, code, arguments));
    }

    /** Takes back what was said would change about a record: it stays as it is. */
    void nothingChanged(SourceRef record) {
        notices.removeIf(notice -> notice.entity() == record.entity()
                && record.externalId().equals(notice.externalId()) && !STAYS_TRUE.contains(notice.code()));
    }

    /** About the answer to a question. */
    void say(ImportQuestion question, ImportMessageCode code, ImportArgument... arguments) {
        SourceRef record = new SourceRef(question.entity(), question.externalId(), question.recordName());
        notices.add(ImportNotice.of(record, question.key(), code, arguments));
    }

    void ask(ImportQuestion question) {
        questions.add(question);
    }

    /** A stage with an error saves nothing. */
    boolean hasErrors() {
        return notices.stream().anyMatch(notice -> notice.level() == ImportMessageLevel.ERROR);
    }

    /** After a failure: nothing of the stage is saved. */
    void failed() {
        counts.replaceAll((entity, count) -> count.allFailed());
    }

    /** After a failure of a stage that saves every record by itself: what is done stays done. */
    void restFailed() {
        counts.replaceAll((entity, count) -> count.restFailed());
    }

    /** A copy in the order of the enum. */
    Map<ImportEntity, EntityCounts> counts() {
        return new EnumMap<>(counts);
    }

    List<ImportNotice> notices() {
        return List.copyOf(notices);
    }

    /** For a preview, with numbers in place of the hints that many records can have ({@link #COUNTED}). */
    List<ImportNotice> hints() {
        List<ImportNotice> hints = new ArrayList<>();
        Map<ImportEntity, Map<ImportMessageCode, Integer>> counted = new EnumMap<>(ImportEntity.class);
        for (ImportNotice notice : notices) {
            ImportMessageCode count = COUNTED.get(notice.code());
            if (notice.entity() != null && count != null) {
                counted.computeIfAbsent(notice.entity(), entity -> new EnumMap<>(ImportMessageCode.class))
                        .merge(count, 1, Integer::sum);
            } else {
                hints.add(notice);
            }
        }
        hints.addAll(previewOnly);
        counted.forEach((entity, codes) -> codes.forEach((code, records) ->
                hints.add(ImportNotice.of(entity, code, ImportArgument.number(records)))));
        return hints;
    }

    List<ImportQuestion> questions() {
        return List.copyOf(questions);
    }
}
