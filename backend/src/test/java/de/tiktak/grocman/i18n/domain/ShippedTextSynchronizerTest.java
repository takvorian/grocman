package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Q-I18N-2: the sync refuses to run on a database or configuration it cannot handle. */
class ShippedTextSynchronizerTest {

    private final LanguageRepository languages = mock(LanguageRepository.class);
    private final UiTextRepository texts = mock(UiTextRepository.class);
    private final ShippedTexts nothing = new ShippedTexts(Map.of());

    @Test
    void withoutEnglishRow_theStartFails() {
        when(languages.lockByCode(LanguageCode.FALLBACK)).thenReturn(Optional.empty());
        ShippedTextSynchronizer synchronizer = new ShippedTextSynchronizer(languages, texts, "en");
        assertThatIllegalStateException().isThrownBy(() -> synchronizer.synchronize(nothing))
                .withMessageContaining("en");
    }

    @Test
    void invalidInstallationLanguage_failsTheFirstStart() {
        Language english = new Language(LanguageCode.FALLBACK, "English", true);
        when(languages.lockByCode(LanguageCode.FALLBACK)).thenReturn(Optional.of(english));
        when(languages.findAll()).thenReturn(List.of(english));
        ShippedTextSynchronizer synchronizer = new ShippedTextSynchronizer(languages, texts, "1x");
        assertThatIllegalArgumentException().isThrownBy(() -> synchronizer.synchronize(nothing))
                .withMessageContaining("'1x'");
    }
}
