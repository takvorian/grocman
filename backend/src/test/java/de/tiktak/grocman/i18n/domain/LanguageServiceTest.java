package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

/** W25.3: concurrency failures of adding languages. */
class LanguageServiceTest {

    private final LanguageRepository languages = mock(LanguageRepository.class);
    private final LanguageService service = new LanguageService(languages, mock(UiTextRepository.class),
            mock(ApplicationEventPublisher.class));

    @Test // M1-B0 (6): two users add the same code at once: the unique code decides, 409 as for an existing code
    void sameCodeAddedTwice_isLanguageExists() {
        when(languages.existsByCode("xr")).thenReturn(false);
        when(languages.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_language_code"));

        assertThatThrownBy(() -> service.create("xr", "Race", true))
                .isInstanceOfSatisfying(ConflictException.class,
                        conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.LANGUAGE_EXISTS));
    }
}
