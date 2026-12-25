package de.tiktak.grocman.barcode.domain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Asks one service, within the limits of its family ({@link RequestBudget}). Whatever goes wrong is an answer, so that
 * the next service gets its turn (FM-BC-3).
 */
@Component
public class ProviderCalls {

    private static final Logger LOG = LoggerFactory.getLogger(ProviderCalls.class);

    private final RequestBudget budget;

    ProviderCalls(RequestBudget budget) {
        this.budget = budget;
    }

    ProviderAnswer ask(ReadyProvider ready, String barcode) {
        BarcodeLookupProvider provider = ready.provider();
        if (ready.lacksSecret()) {
            return ProviderAnswer.failed(LookupFailure.KEY_MISSING);
        }
        if (!budget.take(provider.family(), provider.requestsPerMinute())) {
            return ProviderAnswer.failed(LookupFailure.RATE_LIMITED);
        }
        ProviderAnswer answer = answer(provider, barcode, ready.access());
        if (answer.outcome() instanceof LookupOutcome.Failed failed) {
            LOG.info("Barcode service {} gave no answer: {}", provider.identifier(), failed.reason());
            if (failed.pause() != null) {
                budget.pause(provider.family(), failed.pause());
            }
        }
        return answer;
    }

    private static ProviderAnswer answer(BarcodeLookupProvider provider, String barcode, ProviderAccess access) {
        try {
            return provider.lookup(barcode, access);
        } catch (RuntimeException defect) {
            // the message could name the address with its key: only the kind of the error is logged (Q-SEC-9)
            LOG.warn("Barcode service {} failed with {}", provider.identifier(), defect.getClass().getName());
            return ProviderAnswer.failed(LookupFailure.NOT_READABLE);
        }
    }
}
