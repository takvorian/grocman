package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.ConcurrencyFailures;
import de.tiktak.grocman.common.error.ConflictException;
import java.util.List;
import java.util.Map;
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
 * in one transaction. What the running stage has done so far is told from memory ({@link #liveCounts}): others cannot
 * see it in the database before the stage ends, and a second connection beside its transaction is not needed.
 */
@Component
public class ImportRunner implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ImportRunner.class);
    private static final int SECONDS_TO_END = 10;

    private final GrocyAccess access;
    private final ImportStages stages;
    private final StageReader reader;
    private final ImportRunLog log;
    private final TransactionTemplate stageTransaction;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("import").factory());
    private volatile @Nullable Running running;
    private volatile boolean closing;

    ImportRunner(GrocyAccess access, ImportStages stages, StageReader reader, ImportRunLog log,
            PlatformTransactionManager transactions) {
        this.access = access;
        this.stages = stages;
        this.reader = reader;
        this.log = log;
        this.stageTransaction = new TransactionTemplate(transactions);
        this.stageTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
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
        if (running != null) {
            log.requireNoneRunning();
        }
        GrocyVersion version = supportedVersion();
        return begin(request, version);
    }

    private synchronized long begin(ImportRequest request, GrocyVersion version) {
        if (running == null) {
            log.interruptLeftOvers(); // a run that could not even note its end
        }
        List<ImportStage> planned = stages.of(request.scopes());
        long runId = log.begin(request, planned, version);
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

    private GrocyVersion supportedVersion() {
        try {
            return access.open().version();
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
        for (ImportStage stage : planned) {
            StageReport report = new StageReport(stage.entities());
            running = new Running(runId, stage.key(), report);
            log.stageBegins(runId, stage.key());
            boolean completed = isCompleted(runId, stage, report, request);
            if (closing) {
                return; // the next start notes what was cut off
            }
            if (!completed) {
                report.failed();
                log.stageEnds(runId, stage.key(), report, ImportStageStatus.FAILED);
                break;
            }
        }
        log.end(runId);
    }

    private boolean isCompleted(long runId, ImportStage stage, StageReport report, ImportRequest request) {
        try {
            ImportStage.StageData data = reader.read(stage, access.open().client(), report);
            log.progress(runId, stage.key(), report);
            StageContext context = new StageContext(request.behaviour(), ImportAnswers.of(request.answers()), report);
            return Boolean.TRUE.equals(stageTransaction.execute(transaction -> {
                List<PlannedChange> changes = data.plan(context);
                if (report.hasErrors()) {
                    transaction.setRollbackOnly();
                    return false;
                }
                for (PlannedChange change : changes) {
                    change.action().run();
                    report.count(change.entity(), change.outcome());
                }
                log.stageEnds(runId, stage.key(), report, ImportStageStatus.COMPLETED);
                return true;
            }));
        } catch (GrocyFailure failure) {
            LOG.warn("Stage {} of import run {} could not read Grocy: {}", stage.key(), runId, failure.getMessage());
            report.say(null, ImportMessageCode.SOURCE_NOT_READ, ImportArgument.label(failure.status()));
        } catch (RuntimeException failure) {
            boolean concurrent = failure instanceof ConflictException
                    || ConcurrencyFailures.classify(failure).isPresent();
            LOG.error("Stage {} of import run {} failed and was rolled back", stage.key(), runId, failure);
            report.say(null, concurrent ? ImportMessageCode.CHANGED_MEANWHILE : ImportMessageCode.UNEXPECTED_FAILURE);
        }
        return false;
    }

    /** The stage under way is rolled back; the next start marks the run as interrupted. */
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
