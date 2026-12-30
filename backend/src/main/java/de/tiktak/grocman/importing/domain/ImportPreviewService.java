package de.tiktak.grocman.importing.domain;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The preview of an import (W26.3): the plan of every stage, counted instead of carried out. */
@Service
public class ImportPreviewService {

    private final GrocyAccess access;
    private final ImportStages stages;
    private final StageReader reader;
    private final ImportRunLog log;
    private final RememberedAnswers answers;
    private final TransactionTemplate readOnly;

    ImportPreviewService(GrocyAccess access, ImportStages stages, StageReader reader, ImportRunLog log,
            RememberedAnswers answers, PlatformTransactionManager transactions) {
        this.access = access;
        this.stages = stages;
        this.reader = reader;
        this.log = log;
        this.answers = answers;
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
    }

    /**
     * Reads the source and changes nothing. Never called inside a transaction.
     *
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code GROCY_NOT_CONFIGURED},
     *     {@code GROCY_VERSION_NOT_SUPPORTED}, {@code GROCY_NOT_READABLE}
     */
    public ImportPreview preview(ImportRequest request) {
        try {
            GrocyAccess.OpenGrocy grocy = access.open();
            List<ImportNotice> hints = new ArrayList<>(StageReader.versionHints(grocy.version()));
            log.addressHint(grocy.client().address()).ifPresent(hints::add);
            List<ImportQuestion> questions = new ArrayList<>();
            List<ImportPreview.StagePreview> previews = new ArrayList<>();
            StageHandover handover = new StageHandover();
            for (ImportStage stage : stages.of(request.scopes())) {
                StageReport report = new StageReport(stage.entities());
                ImportStage.StageData data = reader.read(stage, grocy.client(), report, handover);
                readOnly.executeWithoutResult(transaction -> data
                        .plan(new StageContext(true, request.behaviour(),
                                ImportAnswers.ofPreview(answers.of(ImportSource.GROCY)), report,
                                handover))
                        .forEach(change -> report.count(change.entity(), change.outcome())));
                previews.add(new ImportPreview.StagePreview(stage.key(), report.counts()));
                hints.addAll(report.hints());
                questions.addAll(report.questions());
            }
            return ImportPreview.of(grocy.version(), grocy.client().address(), previews, hints, questions);
        } catch (GrocyFailure failure) {
            throw GrocyAccess.refusal(failure);
        }
    }
}
