package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

/** W25.1: concurrency failures of saving texts. */
class TextMaintenanceServiceTest {

    private static final String KEY = "web.i18nTest.plain";

    private final LanguageRepository languages = mock(LanguageRepository.class);
    private final UiTextRepository texts = mock(UiTextRepository.class);
    private final TextMaintenanceService service = new TextMaintenanceService(languages, texts,
            mock(ApplicationEventPublisher.class));

    @Test // W25.1 (review H1): two users create the same missing text at once: the unique key decides, 409
    void sameMissingTextCreatedTwice_isAConcurrentModification() {
        Language english = new Language(LanguageCode.FALLBACK, "English", true);
        Language german = new Language("de", "Deutsch", true);
        when(languages.findAll()).thenReturn(List.of(english, german));
        when(texts.findByKeysWithLanguage(any())).thenReturn(List.of(UiText.shipped(KEY, english, "Plain")));
        when(texts.saveAllAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_ui_text_key_language"));

        assertThatThrownBy(() -> service.save(List.of(new TextChange(KEY, "de", "Schlicht", null))))
                .isInstanceOfSatisfying(ConflictException.class,
                        conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION));
    }
}
