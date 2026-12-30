package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.importing.domain.EntityCounts;
import de.tiktak.grocman.importing.domain.GrocyConnectionResult;
import de.tiktak.grocman.importing.domain.ImportArgument;
import de.tiktak.grocman.importing.domain.ImportEntity;
import de.tiktak.grocman.importing.domain.ImportMessageView;
import de.tiktak.grocman.importing.domain.ImportNotice;
import de.tiktak.grocman.importing.domain.ImportPreview;
import de.tiktak.grocman.importing.domain.ImportQuestion;
import de.tiktak.grocman.importing.domain.ImportRequest;
import de.tiktak.grocman.importing.domain.ImportRunView;
import de.tiktak.grocman.importing.domain.ImportTexts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Between the import and its requests and responses; texts are resolved in the language of the reader. */
@Component
public class ImportMapper {

    private final ImportTexts texts;

    ImportMapper(ImportTexts texts) {
        this.texts = texts;
    }

    ImportRequest toDomain(ImportPreviewRequest request) {
        return new ImportRequest(request.scope(), request.behaviour(), Map.of());
    }

    /** @throws ValidationException 400 {@code DUPLICATE} on {@code answers[i].key} */
    ImportRequest toDomain(ImportRunRequest request) {
        Map<String, String> answers = new HashMap<>();
        List<FieldViolation> violations = new ArrayList<>();
        List<ImportAnswerRequest> given = request.answers() == null ? List.of() : request.answers();
        for (int index = 0; index < given.size(); index++) {
            if (answers.putIfAbsent(given.get(index).key(), given.get(index).answer()) != null) {
                violations.add(new FieldViolation("answers[" + index + "].key", ErrorCodes.FIELD_DUPLICATE));
            }
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return new ImportRequest(request.scope(), request.behaviour(), answers);
    }

    GrocyConnectionResponse toResponse(GrocyConnectionResult result) {
        return new GrocyConnectionResponse(result.status(), result.httpStatus(), result.version(),
                result.releaseDate(), result.timeZone(), result.newerThanTested());
    }

    ImportPreviewResponse toResponse(ImportPreview preview, Locale language) {
        return new ImportPreviewResponse(preview.sourceVersion(), preview.sourceAddress(),
                preview.stages().stream()
                        .map(stage -> new ImportStagePreviewResponse(stage.stage(), counts(stage.counts()))).toList(),
                preview.hints().stream().map(hint -> new ImportHintResponse(hint.level(), hint.entity(),
                        hint.externalId(), hint.recordName(), hint.code(), arguments(hint, language),
                        texts.message(hint, language), hint.questionKey())).toList(),
                preview.omittedHints() == 0 ? null : preview.omittedHints(),
                preview.questions().stream().map(question -> toResponse(question, language)).toList());
    }

    private ImportQuestionResponse toResponse(ImportQuestion question, Locale language) {
        return new ImportQuestionResponse(question.key(), question.code(), question.entity(), question.externalId(),
                question.recordName(), texts.question(question, language), question.form(),
                question.choices().stream().map(choice -> new ImportChoiceResponse(choice.choice(),
                        texts.argument(choice.label(), language))).toList(),
                question.proposal(), question.required(), question.answeredBefore(), question.minimum(),
                question.maximum(), question.maxLength());
    }

    ImportRunSummaryResponse toSummary(ImportRunView run) {
        return new ImportRunSummaryResponse(run.id(), run.source(), run.status(), List.copyOf(run.scopes()),
                run.behaviour(), run.sourceVersion(), run.sourceAddress(), run.startedAt(), run.finishedAt(),
                startedBy(run),
                run.warnings(), run.errors());
    }

    ImportRunResponse toResponse(ImportRunView run) {
        return new ImportRunResponse(run.id(), run.source(), run.status(), List.copyOf(run.scopes()),
                run.behaviour(), run.sourceVersion(), run.sourceAddress(), run.startedAt(), run.finishedAt(),
                startedBy(run),
                run.warnings(), run.errors(), run.stages().stream()
                        .map(stage -> new ImportStageResponse(stage.stage(), stage.status(), counts(stage.counts())))
                        .toList());
    }

    ImportMessageResponse toResponse(ImportMessageView message, Locale language) {
        ImportNotice notice = message.notice();
        return new ImportMessageResponse(message.id(), notice.level(), notice.entity(), notice.externalId(),
                notice.recordName(), notice.code(), arguments(notice, language), texts.message(notice, language),
                notice.questionKey());
    }

    private List<String> arguments(ImportNotice notice, Locale language) {
        return notice.arguments().stream().map((ImportArgument argument) -> texts.argument(argument, language))
                .toList();
    }

    private static @Nullable Ref startedBy(ImportRunView run) {
        return run.startedBy() == null || run.startedByName() == null ? null
                : new Ref(run.startedBy(), run.startedByName());
    }

    private static List<ImportCountsResponse> counts(Map<ImportEntity, EntityCounts> counts) {
        return counts.entrySet().stream().map(entry -> {
            EntityCounts count = entry.getValue();
            return new ImportCountsResponse(entry.getKey(), count.read(), count.created(), count.updated(),
                    count.unchanged(), count.skipped(), count.failed());
        }).toList();
    }
}
