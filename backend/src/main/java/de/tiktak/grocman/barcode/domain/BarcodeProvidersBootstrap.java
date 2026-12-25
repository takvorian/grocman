package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.persistence.BarcodeProviderRepository;
import de.tiktak.grocman.common.domain.StartupAttempts;
import de.tiktak.grocman.common.text.UniqueNames;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Gives every built-in service its settings (FM-BC-1, FM-BC-5), run at every start. A shipped service cannot be
 * deleted, only deactivated, so a missing row means that the service is new: at the first installation all of them,
 * after an update those the new version brought. New services are active and come last, in the order of the beans.
 *
 * <p>Instances starting at once all try to create the rows; the unique constraint lets one of them commit, the others
 * repeat their attempt ({@link StartupAttempts}) and find them.
 */
@Service
public class BarcodeProvidersBootstrap {

    private static final Logger LOG = LoggerFactory.getLogger(BarcodeProvidersBootstrap.class);

    private final BarcodeProviderRepository providers;
    private final List<BarcodeLookupProvider> services;
    private final StartupAttempts attempts;

    BarcodeProvidersBootstrap(BarcodeProviderRepository providers, List<BarcodeLookupProvider> services,
            StartupAttempts attempts) {
        this.providers = providers;
        this.services = List.copyOf(services);
        this.attempts = attempts;
    }

    /** @throws IllegalStateException when rows are missing and cannot be created (see {@link StartupAttempts}) */
    public void initialize() {
        attempts.run("the shipped barcode services", this::createMissing);
    }

    private void createMissing() {
        for (BarcodeLookupProvider service : services) {
            if (!providers.existsByService(service.identifier())) {
                providers.saveAndFlush(BarcodeProvider.shipped(service.identifier(), freeName(service),
                        providers.maxSortOrder() + 1));
                LOG.info("Added the barcode service {}", service.identifier());
            }
        }
    }

    /** The user may have configured a service of the same name before the update that brings it. */
    private String freeName(BarcodeLookupProvider service) {
        String name = service.displayName();
        return providers.existsByNormalizedName(UniqueNames.comparisonKey(name))
                ? name + " (" + service.identifier() + ")" : name;
    }
}
