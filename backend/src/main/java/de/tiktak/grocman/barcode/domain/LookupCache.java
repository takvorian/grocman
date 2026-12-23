package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.LookupOutcome.NotFound;
import de.tiktak.grocman.barcode.persistence.BarcodeLookupCacheRepository;
import de.tiktak.grocman.common.json.ExternalJson;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;

/**
 * Remembers what services said (FM-BC-3, D34 (d)): "found" and "not found", both for {@link #KEPT}. A failure is never
 * remembered. Every method is a short transaction of its own, so that no connection is held while a service is asked.
 */
@Service
public class LookupCache {

    static final Duration KEPT = Duration.ofDays(30);

    private final BarcodeLookupCacheRepository answers;
    private final ExternalJson json;
    private final Clock clock;

    LookupCache(BarcodeLookupCacheRepository answers, ExternalJson json, Clock clock) {
        this.answers = answers;
        this.json = json;
        this.clock = clock;
    }

    /** The remembered outcomes by service. */
    @Transactional(readOnly = true)
    public Map<Long, LookupOutcome> find(String barcodeKey) {
        Map<Long, LookupOutcome> found = new HashMap<>();
        answers.findByBarcodeAndFetchedAtAfter(barcodeKey, clock.instant().minus(KEPT))
                .forEach(answer -> read(answer.getProduct(), answer.getProviderId(), found));
        return found;
    }

    private void read(@Nullable String product, Long providerId, Map<Long, LookupOutcome> found) {
        if (product == null) {
            found.put(providerId, new NotFound());
            return;
        }
        try {
            found.put(providerId, new Found(json.read(product, ServiceProduct.class)));
        } catch (JacksonException olderForm) {
            // written by a version whose form this one cannot read: ask again
            found.remove(providerId);
        }
    }

    /**
     * Remembers an outcome in place of everything the family said about the barcode before.
     *
     * @param family the services whose earlier answers it replaces, {@code providerId} among them
     */
    @Transactional
    public void store(Collection<Long> family, long providerId, String barcodeKey, @Nullable ServiceProduct product) {
        String text = product == null ? null : json.mapper().writeValueAsString(product);
        Instant now = clock.instant();
        answers.deleteFetchedUntil(now.minus(KEPT));
        answers.deleteAnswers(family, barcodeKey);
        if (text == null || text.length() <= BarcodeLookupCache.PRODUCT_MAX_LENGTH) {
            answers.saveAndFlush(new BarcodeLookupCache(providerId, barcodeKey, now, text));
        }
    }
}
