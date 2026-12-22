package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.i18n.domain.ImportResult;
import de.tiktak.grocman.i18n.domain.LanguageInfo;
import de.tiktak.grocman.i18n.domain.LanguageProgress;
import de.tiktak.grocman.i18n.domain.TextArea;
import de.tiktak.grocman.i18n.domain.TextChange;
import de.tiktak.grocman.i18n.domain.TextEntry;
import de.tiktak.grocman.i18n.domain.TextKeyEntries;
import de.tiktak.grocman.i18n.domain.TextReset;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps the values of the i18n domain to and from the API records. */
@Component
public class I18nMapper {

    public LanguageResponse toResponse(LanguageInfo language) {
        return new LanguageResponse(language.code(), language.name(), language.active(), language.defaultLanguage(),
                language.shipped());
    }

    public LanguageDetailsResponse toDetails(LanguageInfo language) {
        return new LanguageDetailsResponse(language.code(), language.name(), language.active(),
                language.defaultLanguage(), language.shipped(), language.version());
    }

    public LanguageProgressResponse toResponse(LanguageProgress progress) {
        return new LanguageProgressResponse(progress.code(), progress.translated(), progress.total(),
                progress.percent());
    }

    public TextResponse toResponse(TextEntry entry) {
        return new TextResponse(entry.key(), entry.language(), entry.text(), entry.status(), entry.version(),
                entry.defaultText());
    }

    public TextKeyResponse toResponse(TextKeyEntries row) {
        return new TextKeyResponse(row.key(), row.texts().stream().map(this::toResponse).toList());
    }

    public TextAreaResponse toResponse(TextArea area) {
        return new TextAreaResponse(area.scope().parameterValue(), area.area(), area.keys());
    }

    public TextsResponse toResponse(List<TextEntry> entries) {
        return new TextsResponse(entries.stream().map(this::toResponse).toList());
    }

    public TextImportResponse toResponse(ImportResult result) {
        return new TextImportResponse(result.changed(), result.unchanged(), result.skipped(), result.unknownKeys());
    }

    public List<TextChange> toChanges(TextsPatchRequest request) {
        return request.texts().stream()
                .map(entry -> new TextChange(entry.key(), entry.language(), entry.text(), entry.version()))
                .toList();
    }

    public List<TextReset> toResets(TextsResetRequest request) {
        return request.texts().stream()
                .map(entry -> new TextReset(entry.key(), entry.language(), entry.version()))
                .toList();
    }
}
