package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Elsewhere;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.LookupOutcome.NotFound;
import de.tiktak.grocman.barcode.persistence.BarcodeLookupCacheRepository;
import de.tiktak.grocman.barcode.persistence.BarcodeProviderRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.RejectedChanges;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/** FM-BC-3, D34 (d): how long answers are kept. */
@IntegrationTest
@Import(FakeWeb.class)
class LookupCacheIT {

    private static final String CODE = "04006381333931";
    private static final ServiceProduct PRODUCT = new ServiceProduct("Müsli", null, "500 g", List.of("A", "B"), null,
            null, null);

    @Autowired
    private LookupCache cache;

    @Autowired
    private BarcodeLookupCacheRepository answers;

    @Autowired
    private BarcodeProviderRepository providers;

    @Autowired
    private FakeWeb web;

    private long food;
    private long beauty;

    @BeforeEach
    void setUp() {
        web.reset();
        List<BarcodeProvider> all = providers.findAllByOrderBySortOrderAscIdAsc();
        food = all.get(0).getId();
        beauty = all.get(1).getId();
    }

    private void insert(long provider, Duration age, String product) {
        answers.saveAndFlush(new BarcodeLookupCache(provider, CODE, Instant.now(java.time.Clock.systemUTC()).minus(age),
                product, null));
    }

    private long version(long provider) {
        return providers.findById(provider).orElseThrow().getVersion();
    }

    private void store(List<Long> family, long provider, LookupOutcome outcome) {
        cache.store(family, provider, version(provider), CODE, outcome);
    }

    @Test
    void anAnswer_isReadAsItWasStored() {
        store(List.of(food), food, new Found(PRODUCT));
        store(List.of(beauty), beauty, new NotFound());

        assertThat(cache.find(CODE)).containsEntry(food, new Found(PRODUCT)).containsEntry(beauty, new NotFound());
    }

    @Test // 30 days, found and not found alike
    void anAnswer_isKeptFor30Days() {
        insert(food, Duration.ofDays(30).minusMinutes(5), null);
        insert(beauty, Duration.ofDays(30).plusMinutes(5), null);

        assertThat(cache.find(CODE)).containsOnlyKeys(food);

        cache.store(List.of(food), food, version(food), "other", new NotFound());
        assertThat(answers.findAll()).extracting(BarcodeLookupCache::getProviderId).containsExactlyInAnyOrder(food,
                food);
    }

    @Test // D34 (c): one answer per family
    void anAnswer_replacesThoseOfTheFamily() {
        store(List.of(food, beauty), food, new Elsewhere("openBeautyFacts"));
        assertThat(cache.find(CODE)).containsOnly(Map.entry(food, new Elsewhere("openBeautyFacts")));
        store(List.of(food, beauty), beauty, new Found(PRODUCT));

        assertThat(cache.find(CODE)).containsOnlyKeys(beauty);
    }

    @Test
    void whatThisVersionCannotRead_isAskedAgain() {
        insert(food, Duration.ZERO, "{\"name\": {}");

        assertThat(cache.find(CODE)).isEmpty();
    }

    @Test // an answer larger than the column is not kept, and the older one is gone
    void anOversizedProduct_isNotKept() {
        store(List.of(food), food, new NotFound());
        store(List.of(food), food, new Found(new ServiceProduct("a", null, "x".repeat(8000), List.of(), null, null,
                null)));

        assertThat(cache.find(CODE)).isEmpty();
    }

    @Test
    void theDatabase_allowsOneAnswerPerServiceAndBarcode() {
        insert(food, Duration.ZERO, null);

        RejectedChanges.assertViolates(() -> insert(food, Duration.ZERO, null),
                "uk_barcode_lookup_cache_provider_barcode");
    }

    @Test // an answer that was asked for with settings that have changed since
    void anAnswerOfOlderSettings_isNotKept() {
        cache.store(List.of(food), food, version(food) - 1, CODE, new Found(PRODUCT));

        assertThat(cache.find(CODE)).isEmpty();
    }
}
