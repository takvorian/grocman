package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.importing.persistence.ImportMappingRepository;
import de.tiktak.grocman.importing.persistence.ImportRunCountRepository;
import de.tiktak.grocman.importing.persistence.ImportRunMessageRepository;
import de.tiktak.grocman.importing.persistence.ImportRunRepository;
import de.tiktak.grocman.importing.persistence.ImportRunStageRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writes what a run does (FM-IMP-5): its state, the state and counters of its stages, its messages. */
@Service
public class ImportRunLog {

    private static final Logger LOG = LoggerFactory.getLogger(ImportRunLog.class);
    private static final String ONE_RUN = "uk_import_run_running_key";

    private final ImportRunRepository runs;
    private final ImportRunStageRepository stages;
    private final ImportRunCountRepository counts;
    private final ImportRunMessageRepository messages;
    private final ImportMappingRepository mappings;
    private final MessageArguments arguments;
    private final Clock clock;

    ImportRunLog(ImportRunRepository runs, ImportRunStageRepository stages, ImportRunCountRepository counts,
            ImportRunMessageRepository messages, ImportMappingRepository mappings, MessageArguments arguments,
            Clock clock) {
        this.runs = runs;
        this.stages = stages;
        this.counts = counts;
        this.messages = messages;
        this.mappings = mappings;
        this.arguments = arguments;
        this.clock = clock;
    }

    /**
     * Notes a run that begins.
     *
     * @param address where it reads from
     * @return its id
     * @throws ConflictException 409 {@code IMPORT_RUNNING} when one is running
     */
    @Transactional
    long begin(ImportRequest request, List<ImportStage> planned, GrocyVersion version, String address) {
        requireNoneRunning();
        Optional<ImportNotice> otherAddress = addressHint(address);
        ImportRun run = UniqueViolations.translate(() -> runs.saveAndFlush(new ImportRun(ImportSource.GROCY,
                request.scopes(), request.behaviour(), version.toString(), address, now())), ONE_RUN,
                ImportRunLog::running);
        int position = 0;
        for (ImportStage stage : planned) {
            stages.save(new ImportRunStage(run.getId(), stage.key(), position++));
            stage.entities().forEach(entity -> counts.save(new ImportRunCount(run.getId(), stage.key(), entity)));
        }
        addMessages(run, StageReader.versionHints(version));
        otherAddress.ifPresent(hint -> addMessages(run, List.of(hint)));
        return run.getId();
    }

    /** @throws ConflictException 409 {@code IMPORT_RUNNING} */
    @Transactional(readOnly = true)
    void requireNoneRunning() {
        if (!runs.findByStatus(ImportRunStatus.RUNNING).isEmpty()) {
            throw running();
        }
    }

    private static ConflictException running() {
        return new ConflictException(ErrorCodes.IMPORT_RUNNING);
    }

    @Transactional
    void stageBegins(long runId, ImportStageKey stage) {
        stageOf(runId, stage).setStatus(ImportStageStatus.RUNNING);
    }

    /** What has been done so far: only read, or saved already by a stage that saves every record by itself. */
    @Transactional
    void progress(long runId, ImportStageKey stage, StageReport report) {
        saveCounts(runId, stage, report);
    }

    /**
     * Notes the end of a stage with its counters and messages. For a completed stage it is called inside the
     * transaction of the stage, so that the log never says anything else than what was saved.
     */
    @Transactional
    void stageEnds(long runId, ImportStageKey stage, StageReport report, ImportStageStatus status) {
        stageOf(runId, stage).setStatus(status);
        saveCounts(runId, stage, report);
        addMessages(find(runId), report.notices());
    }

    /**
     * The run notes where records came from; called inside the transaction of the stage before it does, or after the
     * first record of a stage that saves each in a transaction of its own (others are known then already). The records
     * known are then those of its address, unless some of another one are known already: then they belong to no single
     * address until a completed run settles it ({@link ImportRun#finish}).
     */
    @Transactional
    void originsNoted(long runId) {
        ImportRun run = find(runId);
        if (addressHint(Objects.requireNonNull(run.getSourceAddress(), "noted at its begin")).isEmpty()) {
            run.setOriginsCurrent();
        } else {
            run.setOriginsMixed();
        }
    }

    /**
     * FM-IMP-1: known records are found again by their numbers, which mean something else in another Grocy. Whether it
     * is another one nobody can tell from the address alone, so this refuses nothing, and a run of the master data
     * completed at the new address settles it. After records of two addresses were saved it holds at every address.
     */
    @Transactional(readOnly = true)
    Optional<ImportNotice> addressHint(String address) {
        if (!mappings.existsBySource(ImportSource.GROCY)) {
            return Optional.empty();
        }
        return runs.findWithOrigins(ImportSource.GROCY, Limit.of(1)).stream().findFirst()
                .flatMap(run -> addressHint(run, address));
    }

    private static Optional<ImportNotice> addressHint(ImportRun last, String address) {
        String before = Objects.requireNonNull(last.getSourceAddress(), "noted at its begin");
        if (last.isOriginsMixed()) {
            return Optional.of(ImportNotice.of(ImportMessageCode.SOURCE_ADDRESSES_MIXED, ImportArgument.text(before)));
        }
        return before.equals(address) ? Optional.empty() : Optional.of(ImportNotice.of(
                ImportMessageCode.SOURCE_ADDRESS_CHANGED, ImportArgument.text(address), ImportArgument.text(before)));
    }

    /** Ends a run by what became of its stages; those not begun after a failure are not run any more. */
    @Transactional
    void end(long runId) {
        List<ImportRunStage> all = stages.findByRunIdOrderByStagePosition(runId);
        boolean failed = all.stream().anyMatch(stage -> stage.getStatus() != ImportStageStatus.COMPLETED);
        all.stream().filter(stage -> stage.getStatus() == ImportStageStatus.PENDING)
                .forEach(stage -> stage.setStatus(ImportStageStatus.NOT_RUN));
        find(runId).finish(failed, now());
    }

    /** At the start of the application, or when no run is under way in it: what is noted as running was cut off. */
    @Transactional
    public void interruptLeftOvers() {
        for (ImportRun run : runs.findByStatus(ImportRunStatus.RUNNING)) {
            List<ImportRunStage> all = stages.findByRunIdOrderByStagePosition(run.getId());
            Set<ImportStageStatus> found = all.stream().map(ImportRunStage::getStatus).collect(Collectors.toSet());
            if (found.contains(ImportStageStatus.FAILED) || found.equals(Set.of(ImportStageStatus.COMPLETED))) {
                LOG.warn("The end of import run {} was not noted; it is now", run.getId());
                end(run.getId());
            } else {
                interrupt(run, whatWasCutOff(all));
            }
        }
    }

    private void interrupt(ImportRun run, ImportMessageCode message) {
        LOG.warn("Import run {} was interrupted", run.getId());
        for (ImportRunStage stage : stages.findByRunIdOrderByStagePosition(run.getId())) {
            if (stage.getStatus() == ImportStageStatus.RUNNING) {
                stage.setStatus(ImportStageStatus.INTERRUPTED);
            } else if (stage.getStatus() == ImportStageStatus.PENDING) {
                stage.setStatus(ImportStageStatus.NOT_RUN);
            }
        }
        addMessages(run, List.of(ImportNotice.of(message)));
        run.interrupt(now());
    }

    private static ImportMessageCode whatWasCutOff(List<ImportRunStage> all) {
        return all.stream().filter(stage -> stage.getStatus() == ImportStageStatus.RUNNING).findFirst()
                .map(stage -> stage.getStage().isSavingEachRecord() ? ImportMessageCode.RUN_INTERRUPTED_PARTLY_SAVED
                        : ImportMessageCode.RUN_INTERRUPTED)
                .orElse(ImportMessageCode.RUN_INTERRUPTED_BETWEEN_STAGES);
    }

    private void saveCounts(long runId, ImportStageKey stage, StageReport report) {
        var current = report.counts();
        counts.findByRunId(runId).stream().filter(count -> count.getStage() == stage)
                .forEach(count -> count.setCounts(current.getOrDefault(count.getEntity(), EntityCounts.NONE)));
    }

    private void addMessages(ImportRun run, List<ImportNotice> notices) {
        messages.saveAll(notices.stream().map(notice -> new ImportRunMessage(run.getId(), notice,
                arguments.write(notice.arguments()))).toList());
        notices.forEach(notice -> run.addMessage(notice.level()));
    }

    private ImportRunStage stageOf(long runId, ImportStageKey key) {
        return stages.findByRunIdOrderByStagePosition(runId).stream().filter(stage -> stage.getStage() == key)
                .findFirst().orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private ImportRun find(long runId) {
        return runs.findById(runId).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private Instant now() {
        return TimePrecision.toStored(clock.instant());
    }
}
