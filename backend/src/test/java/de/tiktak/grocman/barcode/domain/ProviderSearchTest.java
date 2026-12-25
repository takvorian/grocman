package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.masterdata.domain.ScannedCode;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;

/** FM-BC-3: what the search does when the cache fails. */
class ProviderSearchTest {

    private static final ServiceProduct PRODUCT = new ServiceProduct("Rice", null, null, List.of(), null, null, null);

    private final ProviderRegistry registry = mock(ProviderRegistry.class);
    private final ProviderCalls calls = mock(ProviderCalls.class);
    private final LookupCache cache = mock(LookupCache.class);
    private final ProviderSearch search = new ProviderSearch(registry, calls, cache);
    private final ScannedCode code = ScannedCode.of("code", BarcodeFixtures.ANY);

    @BeforeEach
    void aServiceThatKnowsTheProduct() {
        BarcodeLookupProvider provider = mock(BarcodeLookupProvider.class);
        when(provider.family()).thenReturn("service");
        ReadyProvider ready = new ReadyProvider(1, 7, "Service", provider,
                new ProviderAccess("ua", Duration.ofSeconds(1), null), false, "");
        when(registry.active()).thenReturn(List.of(ready));
        when(calls.ask(any(), any())).thenReturn(ProviderAnswer.of(new Found(PRODUCT), null));
    }

    @Test // a deadlock or a lock wait that ended: the answer is good without a cache
    void anAnswerThatCannotBeKept_isStillTheAnswer() {
        doThrow(new CannotAcquireLockException("deadlock")).when(cache).store(any(), anyLong(), anyLong(), any(),
                any());

        assertThat(search.search(code, false).hit()).hasValueSatisfying(hit ->
                assertThat(hit.product()).isEqualTo(PRODUCT));
        verify(cache).store(List.of(1L), 1, 7, code.key(), new Found(PRODUCT));
    }

    @Test // a failed search is over: the next one starts anew
    void afterAFailure_theSameBarcodeCanBeSearchedAgain() {
        when(cache.find(any())).thenThrow(new IllegalStateException("no database")).thenReturn(java.util.Map.of());

        assertThatThrownBy(() -> search.search(code, false)).hasMessage("no database");
        assertThat(search.search(code, false).hit()).isPresent();
    }
}
