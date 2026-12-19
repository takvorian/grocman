package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads a {@link TextSnapshot} in two queries. */
@Component
public class TextSnapshotLoader {

    private final LanguageRepository languages;
    private final UiTextRepository texts;

    TextSnapshotLoader(LanguageRepository languages, UiTextRepository texts) {
        this.languages = languages;
        this.texts = texts;
    }

    /**
     * Reads the committed state. Called outside any transaction ({@link DatabaseMessageResolver} makes sure of it), so
     * it needs only the one connection of its own read-only transaction.
     */
    @Transactional(readOnly = true)
    public TextSnapshot load() {
        List<Language> all = languages.findAll();
        Set<String> active = all.stream().filter(Language::isActive).map(Language::getCode).collect(Collectors.toSet());
        String defaultLanguage = all.stream().filter(Language::isDefaultLanguage).map(Language::getCode).findFirst()
                .orElse(LanguageCode.FALLBACK);
        return new TextSnapshot(active, defaultLanguage, texts.findDeliverableRows(LanguageCode.FALLBACK));
    }
}
