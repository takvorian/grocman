package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Elsewhere;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.LookupOutcome.NotFound;
import de.tiktak.grocman.barcode.persistence.BarcodeLookupCacheRepository;
import de.tiktak.grocman.barcode.persistence.BarcodeProviderRepository;
import de.tiktak.grocman.common.json.ExternalJson;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;

/**
 * Remembers what services said (FM-BC-3, D34 (d)): "found", "not found" and "a sister service has it", all for
 * {@link #KEPT}. A failure is never remembered. Every method is a short transaction of its own, so that no connection
 * is held while a service is asked.
 */
@Service
public class LookupCache {

    static final Duration KEPT = Duration.ofDays(30);

    private final BarcodeLookupCacheRepository answers;
    private final BarcodeProviderRepository providers;
    private final ExternalJson json;
    private final Clock clock;

    LookupCache(BarcodeLookupCacheRepository answers, BarcodeProviderRepository providers, ExternalJson json,
            Clock clock) {
        this.answers = answers;
        this.providers = providers;
        this.json = json;
        this.clock = clock;
    }

    /** The remembered outcomes by service. */
    @Transactional(readOnly = true)
    public Map<Long, LookupOutcome> find(String barcodeKey) {
        Map<Long, LookupOutcome> found = new HashMap<>();
        answers.findByBarcodeAndFetchedAtAfter(barcodeKey, clock.instant().minus(KEPT))
                .forEach(answer -> read(answer).ifPresent(outcome -> found.put(answer.getProviderId(), outcome)));
        return found;
    }

    private Optional<LookupOutcome> read(BarcodeLookupCache answer) {
        if (answer.getOtherService() != null) {
            return Optional.of(new Elsewhere(answer.getOtherService()));
        }
        if (answer.getProduct() == null) {
            return Optional.of(new NotFound());
        }
        try {
            return Optional.of(new Found(json.read(answer.getProduct(), ServiceProduct.class)));
        } catch (JacksonException olderForm) {
            return Optional.empty(); // written by a version whose form this one cannot read: ask again
        }
    }

    /**
     * Remembers an outcome in place of everything the family said about the barcode before; nothing happens when the
     * settings of the service have changed since it was asked, or it is gone.
     *
     * <p>Locks the service, like {@link BarcodeProviderService} does before it forgets the answers. Isolation
     * {@code READ_COMMITTED}: on MariaDB two of these transactions could otherwise lock the same gap of the index and
     * end in a deadlock.
     *
     * @param family the services whose earlier answers it replaces, {@code providerId} among them
     * @param settingsVersion of the service when it was asked
     * @param outcome any but a failure
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void store(Collection<Long> family, long providerId, long settingsVersion, String barcodeKey,
            LookupOutcome outcome) {
        if (providers.findForUpdateById(providerId).filter(row -> row.getVersion() == settingsVersion).isEmpty()) {
            return;
        }
        String text = outcome instanceof Found found ? json.mapper().writeValueAsString(found.product()) : null;
        String otherService = outcome instanceof Elsewhere elsewhere ? elsewhere.providerIdentifier() : null;
        Instant now = clock.instant();
        answers.deleteFetchedUntil(now.minus(KEPT));
        answers.deleteAnswers(family, barcodeKey);
        if (text == null || text.length() <= BarcodeLookupCache.PRODUCT_MAX_LENGTH) {
            answers.saveAndFlush(new BarcodeLookupCache(providerId, barcodeKey, now, text, otherService));
        }
    }
}
