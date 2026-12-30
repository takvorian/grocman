package de.tiktak.grocman.importing.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/**
 * What a stage counts, says and asks. Written by one thread; {@link #counts} may be read by others meanwhile (the
 * progress of a run).
 */
final class StageReport {

    private final Map<ImportEntity, EntityCounts> counts = new ConcurrentHashMap<>();
    private final List<ImportNotice> notices = new ArrayList<>();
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

    void say(@Nullable SourceRef record, ImportMessageCode code, ImportArgument... arguments) {
        notices.add(ImportNotice.of(record, code, arguments));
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

    /** A copy in the order of the enum. */
    Map<ImportEntity, EntityCounts> counts() {
        return new EnumMap<>(counts);
    }

    List<ImportNotice> notices() {
        return List.copyOf(notices);
    }

    List<ImportQuestion> questions() {
        return List.copyOf(questions);
    }
}
