package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.importing.persistence.ImportRunCountRepository;
import de.tiktak.grocman.importing.persistence.ImportRunMessageRepository;
import de.tiktak.grocman.importing.persistence.ImportRunRepository;
import de.tiktak.grocman.importing.persistence.ImportRunStageRepository;
import de.tiktak.grocman.security.domain.UserDirectory;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shows the runs and their log (W26.4, FM-IMP-5). */
@Service
public class ImportRunService {

    private final ImportRunRepository runs;
    private final ImportRunStageRepository stages;
    private final ImportRunCountRepository counts;
    private final ImportRunMessageRepository messages;
    private final MessageArguments arguments;
    private final ImportRunner runner;
    private final UserDirectory users;

    ImportRunService(ImportRunRepository runs, ImportRunStageRepository stages, ImportRunCountRepository counts,
            ImportRunMessageRepository messages, MessageArguments arguments, ImportRunner runner,
            UserDirectory users) {
        this.runs = runs;
        this.stages = stages;
        this.counts = counts;
        this.messages = messages;
        this.arguments = arguments;
        this.runner = runner;
        this.users = users;
    }

    /** One page of runs, without their stages. */
    @Transactional(readOnly = true)
    public Page<ImportRunView> list(Pageable pageable) {
        Page<ImportRun> page = runs.findAll(pageable);
        Map<Long, String> names = users.displayNames(page.stream().map(ImportRun::getCreatedBy)
                .filter(Objects::nonNull).distinct().toList());
        return page.map(run -> view(run, names, List.of()));
    }

    /**
     * A run with its stages; the one running with what it has done so far.
     *
     * @throws NotFoundException 404 when there is no such run
     */
    @Transactional(readOnly = true)
    public ImportRunView get(long id) {
        ImportRun run = runs.findById(id).orElseThrow(ImportRunService::notFound);
        List<ImportRunCount> stored = counts.findByRunId(id);
        List<ImportStageView> shown = stages.findByRunIdOrderByStagePosition(id).stream()
                .map(stage -> new ImportStageView(stage.getStage(), stage.getStatus(), countsOf(id, stage, stored)))
                .toList();
        Map<Long, String> names = run.getCreatedBy() == null ? Map.of()
                : users.displayNames(List.of(run.getCreatedBy()));
        return view(run, names, shown);
    }

    private Map<ImportEntity, EntityCounts> countsOf(long runId, ImportRunStage stage, List<ImportRunCount> stored) {
        Map<ImportEntity, EntityCounts> all = new EnumMap<>(ImportEntity.class);
        stored.stream().filter(count -> count.getStage() == stage.getStage())
                .forEach(count -> all.put(count.getEntity(), count.getCounts()));
        if (stage.getStatus() == ImportStageStatus.RUNNING) {
            all.putAll(runner.liveCounts(runId, stage.getStage()));
        }
        return all;
    }

    /**
     * One page of the log of a run.
     *
     * @param level {@code null}: all
     * @param entity {@code null}: all
     * @throws NotFoundException 404 when there is no such run
     */
    @Transactional(readOnly = true)
    public Page<ImportMessageView> messages(long runId, @Nullable ImportMessageLevel level,
            @Nullable ImportEntity entity, Pageable pageable) {
        if (!runs.existsById(runId)) {
            throw notFound();
        }
        return messages.find(runId, level, entity, pageable).map(message -> new ImportMessageView(
                message.getId(), new ImportNotice(message.getMessageLevel(), message.getEntity(),
                        message.getExternalId(), message.getRecordName(), message.getCode(),
                        arguments.read(message.getArguments()), message.getQuestionKey())));
    }

    private static ImportRunView view(ImportRun run, Map<Long, String> names, List<ImportStageView> stages) {
        Long user = run.getCreatedBy();
        return new ImportRunView(run.getId(), run.getSource(), run.getStatus(), run.getScopes(), run.getBehaviour(),
                run.getSourceVersion(), run.getSourceAddress(), run.getStartedAt(), run.getFinishedAt(), user,
                user == null ? null : names.get(user), run.getWarnings(), run.getErrors(), stages);
    }

    private static NotFoundException notFound() {
        return new NotFoundException(ErrorCodes.NOT_FOUND);
    }
}
