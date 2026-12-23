package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Elsewhere;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Failed;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.LookupOutcome.NotFound;
import de.tiktak.grocman.barcode.domain.SearchResult.Hit;
import de.tiktak.grocman.masterdata.domain.ScannedCode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Asks the active services one after the other until one knows the barcode (FM-BC-3). A family of services is searched
 * as one (D34 (c)): its cached answer counts whichever member gave it, "not found" ends it, and an answer that names
 * another member leads directly there. Never call it inside a transaction.
 */
@Service
public class ProviderSearch {

    private static final Logger LOG = LoggerFactory.getLogger(ProviderSearch.class);

    private final ProviderRegistry registry;
    private final ProviderCalls calls;
    private final LookupCache cache;

    ProviderSearch(ProviderRegistry registry, ProviderCalls calls, LookupCache cache) {
        this.registry = registry;
        this.calls = calls;
        this.cache = cache;
    }

    /**
     * @param code an article number (FM-BC-4)
     * @param refresh ask even if there is a cached answer (D34 (d), "search again")
     */
    SearchResult search(ScannedCode code, boolean refresh) {
        return new Search(code, registry.active(), refresh ? Map.of() : cache.find(code.key())).run();
    }

    private final class Search {

        private final ScannedCode code;
        private final List<ReadyProvider> active;
        private final Map<Long, LookupOutcome> remembered;
        private final List<LookupAttempt> attempts = new ArrayList<>();
        private final Set<Long> asked = new HashSet<>();
        private final Set<String> settledFamilies = new HashSet<>();

        Search(ScannedCode code, List<ReadyProvider> active, Map<Long, LookupOutcome> remembered) {
            this.code = code;
            this.active = active;
            this.remembered = remembered;
        }

        SearchResult run() {
            Optional<Hit> hit = Optional.empty();
            for (int index = 0; index < active.size() && hit.isEmpty(); index++) {
                ReadyProvider provider = active.get(index);
                if (!settledFamilies.contains(provider.provider().family())) {
                    hit = remembered(provider).orElseGet(() -> ask(provider));
                }
            }
            return new SearchResult(hit, attempts);
        }

        /** The cached answer of the family, a product before "not found"; empty outside: there is none. */
        private Optional<Optional<Hit>> remembered(ReadyProvider provider) {
            Predicate<ReadyProvider> sameFamily = other -> isSameFamily(provider, other);
            return member(sameFamily.and(other -> remembered.get(other.id()) instanceof Found))
                    .or(() -> member(sameFamily.and(other -> remembered.get(other.id()) instanceof NotFound)))
                    .map(member -> settle(member, remembered.get(member.id()), true));
        }

        private Optional<ReadyProvider> member(Predicate<ReadyProvider> condition) {
            return active.stream().filter(condition).findFirst();
        }

        private Optional<Hit> ask(ReadyProvider provider) {
            if (!asked.add(provider.id())) {
                return Optional.empty();
            }
            LookupOutcome outcome = calls.ask(provider, code.text()).outcome();
            Optional<Hit> hit = settle(provider, outcome, false);
            return switch (outcome) {
                case Found found -> remember(provider, found.product(), hit);
                case NotFound notFound -> remember(provider, null, hit);
                case Elsewhere elsewhere -> member(other -> isSameFamily(provider, other)
                        && other.provider().identifier().equals(elsewhere.providerIdentifier())).flatMap(this::ask);
                case Failed failed -> hit;
            };
        }

        /** Notes the attempt; every answer but a failure of a single service is the answer of the family. */
        private Optional<Hit> settle(ReadyProvider provider, LookupOutcome outcome, boolean cached) {
            attempts.add(LookupAttempt.of(provider.name(), outcome, cached));
            if (!(outcome instanceof Failed failed) || failed.reason() == LookupFailure.RATE_LIMITED) {
                settledFamilies.add(provider.provider().family());
            }
            return outcome instanceof Found found ? Optional.of(new Hit(provider, found.product())) : Optional.empty();
        }

        private Optional<Hit> remember(ReadyProvider provider, @Nullable ServiceProduct product, Optional<Hit> hit) {
            List<Long> family = active.stream().filter(other -> isSameFamily(provider, other)).map(ReadyProvider::id)
                    .toList();
            try {
                cache.store(family, provider.id(), code.key(), product);
            } catch (DataIntegrityViolationException | ConcurrencyFailureException overtaken) {
                // the same lookup at the same time, or the service was just deleted: the answer is good without a cache
                LOG.debug("The answer of barcode service {} was not kept", provider.id());
            }
            return hit;
        }

        private static boolean isSameFamily(ReadyProvider one, ReadyProvider other) {
            return one.provider().family().equals(other.provider().family());
        }
    }
}
