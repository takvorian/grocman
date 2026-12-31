package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.ConcurrencyFailures;
import de.tiktak.grocman.common.error.ConflictException;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs imports in the background, one at a time (FM-IMP-2). Every stage reads the source first and then changes GrocMan
 * in one transaction, except one that saves every record by itself ({@link ImportStageKey#isSavingEachRecord}). What
 * the running stage has done so far is told from memory ({@link #liveCounts}): others cannot see it in the database
 * before the stage ends, and a second connection beside its transaction is not needed.
 */
@Component
public class ImportRunner implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ImportRunner.class);
    private static final int SECONDS_TO_END = 10;
    private static final int CHANGES_HELD = 50;

    private final GrocyAccess access;
    private final ImportStages stages;
    private final StageReader reader;
    private final ImportRunLog log;
    private final ImportMappings mappings;
    private final RememberedAnswers answers;
    private final EntityManager entityManager;
    private final TransactionTemplate stageTransaction;
    private final TransactionTemplate readOnly;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("import").factory());
    private volatile @Nullable Running running;
    private volatile boolean closing;

    ImportRunner(GrocyAccess access, ImportStages stages, StageReader reader, ImportRunLog log,
            ImportMappings mappings, RememberedAnswers answers, EntityManager entityManager,
            PlatformTransactionManager transactions) {
        this.access = access;
        this.stages = stages;
        this.reader = reader;
        this.log = log;
        this.mappings = mappings;
        this.answers = answers;
        this.entityManager = entityManager;
        this.stageTransaction = new TransactionTemplate(transactions);
        this.stageTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
    }

    /** The run under way and what its present stage counts. */
    private record Running(long runId, @Nullable ImportStageKey stage, @Nullable StageReport report) {
    }

    /**
     * Starts a run for the signed-in user, whom the records it saves name as well. Never called inside a transaction.
     *
     * @return the id of the run
     * @throws ConflictException 409 {@code IMPORT_RUNNING}
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 as for a preview
     */
    public long start(ImportRequest request) {
        if (!isIdle()) {
            log.requireNoneRunning();
        }
        return begin(request, usableGrocy());
    }

    /** Whether no run is under way in this application; a finished one has noted its end. */
    boolean isIdle() {
        return running == null;
    }

    private synchronized long begin(ImportRequest request, GrocyAccess.OpenGrocy grocy) {
        if (isIdle()) {
            log.interruptLeftOvers(); // a run that could not even note its end
        }
        List<ImportStage> planned = stages.of(request.scopes());
        long runId = log.begin(request, planned, grocy.version(), grocy.client().address());
        SecurityContext user = SecurityContextHolder.createEmptyContext();
        user.setAuthentication(SecurityContextHolder.getContext().getAuthentication());
        running = new Running(runId, null, null);
        executor.execute(() -> {
            SecurityContextHolder.setContext(user);
            try {
                run(runId, planned, request);
            } catch (RuntimeException failed) {
                LOG.error("The end of import run {} could not be noted", runId, failed);
            } finally {
                SecurityContextHolder.clearContext();
                ended(runId);
            }
        });
        return runId;
    }

    /** The next run can have begun as soon as the end of this one was noted. */
    private synchronized void ended(long runId) {
        Running current = running;
        if (current != null && current.runId() == runId) {
            running = null;
        }
    }

    private GrocyAccess.OpenGrocy usableGrocy() {
        try {
            return access.open();
        } catch (GrocyFailure failure) {
            throw GrocyAccess.refusal(failure);
        }
    }

    /** What the present stage of the run has done so far; empty when it is not under way. */
    Map<ImportEntity, EntityCounts> liveCounts(long runId, ImportStageKey stage) {
        Running current = running;
        return current == null || current.runId() != runId || current.stage() != stage || current.report() == null
                ? Map.of() : current.report().counts();
    }

    private void run(long runId, List<ImportStage> planned, ImportRequest request) {
        StageHandover handover = StageHandover.ofRun();
        for (ImportStage stage : planned) {
            StageReport report = new StageReport(stage.entities());
            running = new Running(runId, stage.key(), report);
            log.stageBegins(runId, stage.key());
            boolean completed = isCompleted(runId, stage, report, request, handover);
            if (closing) {
                return; // the next start notes what was cut off
            }
            if (!completed) {
                if (stage.key().isSavingEachRecord()) {
                    report.restFailed();
                } else {
                    report.failed();
                }
                log.stageEnds(runId, stage.key(), report, ImportStageStatus.FAILED);
                break;
            }
        }
        log.end(runId);
    }

    private boolean isCompleted(long runId, ImportStage stage, StageReport report, ImportRequest request,
            StageHandover handover) {
        try {
            ImportStage.StageData data = reader.read(stage, access.open().client(), report, handover);
            log.progress(runId, stage.key(), report);
            if (stage.key().isSavingEachRecord()) {
                List<PlannedChange> changes = readOnly.execute(transaction ->
                        data.plan(context(request, report, handover)));
                return isCarriedOutOneByOne(runId, stage.key(), Objects.requireNonNull(changes), report);
            }
            return isDone(runId, stage, data, report, request, handover);
        } catch (GrocyFailure failure) {
            LOG.warn("Stage {} of import run {} could not read Grocy: {}", stage.key(), runId, failure.getMessage());
            report.say(ImportMessageCode.SOURCE_NOT_READ, ImportArgument.label(failure.status()));
        } catch (RuntimeException failure) {
            LOG.error("Stage {} of import run {} failed and was rolled back", stage.key(), runId, failure);
            boolean concurrent = failure instanceof ConflictException
                    || ConcurrencyFailures.classify(failure).isPresent();
            report.say(concurrent ? ImportMessageCode.CHANGED_MEANWHILE : ImportMessageCode.UNEXPECTED_FAILURE);
        }
        return false;
    }

    private StageContext context(ImportRequest request, StageReport report, StageHandover handover) {
        return new StageContext(request.behaviour(),
                ImportAnswers.of(answers.of(ImportSource.GROCY), request.answers()), report, handover);
    }

    /** Every change is a transaction of its own; what was saved stays, however the stage ends. */
    private boolean isCarriedOutOneByOne(long runId, ImportStageKey stage, List<PlannedChange> changes,
            StageReport report) {
        boolean completed = false;
        boolean noted = false;
        try {
            for (PlannedChange change : changes) {
                if (closing) {
                    break;
                }
                Outcome outcome = change.action().get();
                report.count(change.entity(), outcome);
                if (!noted && (outcome == Outcome.CREATED || outcome == Outcome.UPDATED)) {
                    log.originsNoted(runId);
                    noted = true;
                }
            }
            completed = !closing;
        } catch (GrocyFailure failure) {
            LOG.warn("Stage {} of import run {} gave up: {}", stage, runId, failure.getMessage());
            report.say(ImportMessageCode.SOURCE_LOST, ImportArgument.label(failure.status()));
        } catch (RuntimeException failure) {
            if (!closing) {
                LOG.error("Stage {} of import run {} failed", stage, runId, failure);
                report.say(ImportMessageCode.UNEXPECTED_FAILURE_PARTLY_SAVED);
            }
        }
        if (closing) {
            Thread.interrupted(); // the stop of the application must not keep it from being noted
        }
        if (completed) {
            log.stageEnds(runId, stage, report, ImportStageStatus.COMPLETED);
        } else if (closing) {
            log.progress(runId, stage, report);
        }
        return completed;
    }

    /** In one transaction; in a new one again for every {@link StageRepetition}. */
    private boolean isDone(long runId, ImportStage stage, ImportStage.StageData data, StageReport report,
            ImportRequest request, StageHandover handover) {
        StageReport.State asRead = report.state();
        while (true) {
            try {
                return Boolean.TRUE.equals(stageTransaction.execute(transaction -> {
                    StageContext context = context(request, report, handover);
                    List<PlannedChange> changes = data.plan(context);
                    if (report.hasErrors()) {
                        transaction.setRollbackOnly();
                        return false;
                    }
                    if (!isCarriedOut(changes, report)) {
                        transaction.setRollbackOnly();
                        return false;
                    }
                    if (!context.origins().isEmpty()) {
                        log.originsNoted(runId);
                        mappings.save(context.origins());
                    }
                    answers.save(ImportSource.GROCY, context.answers().used());
                    log.stageEnds(runId, stage.key(), report, ImportStageStatus.COMPLETED);
                    return true;
                }));
            } catch (StageRepetition repetition) {
                LOG.debug("Stage {} of import run {} is done again", stage.key(), runId, repetition);
                report.backTo(asRead);
            }
        }
    }

    /**
     * The services flush after every record, and a flush looks at everything the session holds: letting go of it now
     * and then keeps the time per record the same however many there are. No plan holds on to entities but the
     * mappings, which {@link ImportMappings#save} reads again.
     *
     * @return {@code false} when the application was stopped meanwhile
     */
    private boolean isCarriedOut(List<PlannedChange> changes, StageReport report) {
        entityManager.clear();
        int done = 0;
        for (PlannedChange change : changes) {
            if (closing) {
                return false;
            }
            report.count(change.entity(), change.action().get());
            done++;
            if (done % CHANGES_HELD == 0) {
                entityManager.flush();
                entityManager.clear();
            }
        }
        return true;
    }

    /**
     * The stage under way is rolled back, or ends between two records if it saves each by itself; the next start marks
     * the run as interrupted.
     */
    @Override
    public void close() {
        closing = true;
        executor.shutdownNow();
        try {
            if (!executor.awaitTermination(SECONDS_TO_END, TimeUnit.SECONDS)) {
                LOG.warn("The import under way did not end in time");
            }
        } catch (InterruptedException impatient) {
            Thread.currentThread().interrupt();
        }
    }
}
