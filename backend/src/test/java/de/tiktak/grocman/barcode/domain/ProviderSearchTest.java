package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.masterdata.domain.ScannedCode;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.CannotAcquireLockException;

/** FM-BC-3: what the search does when the cache fails, and searches for one barcode at the same time. */
class ProviderSearchTest {

    private static final ServiceProduct PRODUCT = new ServiceProduct("Rice", null, null, List.of(), null, null, null);

    /** For every wait: a defect fails the test instead of stopping it. */
    private static final Duration LIMIT = Duration.ofSeconds(5);
    private static final ServiceProduct OTHER = new ServiceProduct("Oats", null, null, List.of(), null, null, null);

    private final ProviderRegistry registry = mock(ProviderRegistry.class);
    private final ProviderCalls calls = mock(ProviderCalls.class);
    private final LookupCache cache = mock(LookupCache.class);
    private final ProviderSearch search = new ProviderSearch(registry, calls, cache);
    private final ScannedCode code = ScannedCode.of("code", BarcodeFixtures.ANY);

    private final BarcodeLookupProvider provider = mock(BarcodeLookupProvider.class);
    private final CountDownLatch asked = new CountDownLatch(1);
    private final CountDownLatch answered = new CountDownLatch(1);

    private ReadyProvider service(long version) {
        return new ReadyProvider(1, version, "Service", provider,
                new ProviderAccess("ua", Duration.ofSeconds(1), null), false, "");
    }

    @BeforeEach
    void aServiceThatKnowsTheProduct() {
        when(provider.family()).thenReturn("service");
        when(registry.active()).thenReturn(List.of(service(7)));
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

    /** The first request waits for {@link #answered}, then it fails or answers; later ones answer at once. */
    private void theFirstRequestWaits(Throwable failure) {
        when(calls.ask(any(), any())).thenAnswer(call -> {
            asked.countDown();
            answered.await(LIMIT.toSeconds(), TimeUnit.SECONDS);
            if (failure != null) {
                throw failure;
            }
            return ProviderAnswer.of(new Found(PRODUCT), null);
        }).thenReturn(ProviderAnswer.of(new Found(OTHER), null));
    }

    private static SearchResult resultOf(Future<SearchResult> search) throws Exception {
        return search.get(LIMIT.toSeconds(), TimeUnit.SECONDS);
    }

    static Stream<Throwable> failures() {
        return Stream.of(new CannotAcquireLockException("lock"), new StackOverflowError("defect"));
    }

    @ParameterizedTest // FM-BC-3: who waits for the search of another request gets its error, not a wrapped one (409)
    @MethodSource("failures")
    void aWaitingCaller_getsTheFailureItself(Throwable failure) throws Exception {
        theFirstRequestWaits(failure);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<SearchResult> first = executor.submit(() -> search.search(code, false));
            Future<SearchResult> waiting;
            try {
                assertThat(asked.await(LIMIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
                waiting = executor.submit(() -> search.search(code, false));
                await().atMost(LIMIT).until(() -> FakeWeb.waitingFor(search) == 1);
            } finally {
                answered.countDown();
            }

            assertThatThrownBy(() -> resultOf(first)).hasCause(failure);
            assertThatThrownBy(() -> resultOf(waiting)).hasCause(failure);
        }
        verify(calls, times(1)).ask(any(), any());
    }

    @Test // FM-BC-3: a search begun with other settings is no answer for one that starts after their change
    void afterAChangeOfTheSettings_noRunningSearchIsJoined() throws Exception {
        theFirstRequestWaits(null);
        when(registry.active()).thenReturn(List.of(service(7))).thenReturn(List.of(service(8)));
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<SearchResult> before = executor.submit(() -> search.search(code, false));
            try {
                assertThat(asked.await(LIMIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
                Future<SearchResult> after = executor.submit(() -> search.search(code, false));
                assertThat(resultOf(after).hit().orElseThrow().product()).isEqualTo(OTHER);
            } finally {
                answered.countDown();
            }

            assertThat(resultOf(before).hit().orElseThrow().product()).isEqualTo(PRODUCT);
        }
    }
}
