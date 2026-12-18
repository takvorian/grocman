package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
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
     * Reads the committed state. In a new transaction because it also runs after the commit of another one, whose
     * resources are still bound to the thread.
     */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public TextSnapshot load() {
        Set<String> active = languages.findAll().stream().filter(Language::isActive).map(Language::getCode)
                .collect(Collectors.toSet());
        return new TextSnapshot(active, texts.findDeliverableRows(LanguageCode.FALLBACK));
    }
}
