package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.text.LanguageCode;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

/** Q-I18N-1, W25.5: the snapshot follows committed changes, also when loading it fails once. */
class DatabaseMessageResolverTest {

    private static final String KEY = "server.i18nTest.message";

    private final TextSnapshotLoader loader = mock(TextSnapshotLoader.class);
    private final DatabaseMessageResolver resolver = new DatabaseMessageResolver(mock(ShippedTextSynchronizer.class),
            loader, Clock.systemUTC());

    @Test // W25.5 (review L4): a refresh that fails is retried at the next read instead of keeping the old texts
    void failedRefresh_isRetried() {
        when(loader.load()).thenReturn(snapshot("Old"))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"))
                .thenReturn(snapshot("New"));
        resolver.afterPropertiesSet();

        resolver.onTextsChanged(new TextsChanged());

        assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("Old");
        assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("New");
        assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("New");
    }

    private static TextSnapshot snapshot(String text) {
        return new TextSnapshot(Set.of(LanguageCode.FALLBACK), LanguageCode.FALLBACK,
                List.of(new TextRow(KEY, LanguageCode.FALLBACK, text)));
    }
}
