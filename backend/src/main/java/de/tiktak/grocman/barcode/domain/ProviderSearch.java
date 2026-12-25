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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Service;

/**
 * Asks the active services one after the other until one knows the barcode (FM-BC-3). A family of services is searched
 * as one (D34 (c)): its cached answer counts whichever member gave it, "not found" ends it, and an answer that names
 * another member leads directly there. Simultaneous searches for one barcode with the same settings are one search.
 * Never call it inside a transaction.
 */
@Service
public class ProviderSearch {

    private static final Logger LOG = LoggerFactory.getLogger(ProviderSearch.class);

    private final ProviderRegistry registry;
    private final ProviderCalls calls;
    private final LookupCache cache;
    private final Map<Question, CompletableFuture<SearchResult>> running = new ConcurrentHashMap<>();

    /** What makes two searches the same. */
    private record Question(String barcodeKey, boolean refresh, List<Settings> active) {
    }

    /** A state of the settings of a service. */
    private record Settings(long providerId, long version) {
    }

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
        List<ReadyProvider> active = registry.active();
        Question question = new Question(code.key(), refresh,
                active.stream().map(provider -> new Settings(provider.id(), provider.version())).toList());
        CompletableFuture<SearchResult> own = new CompletableFuture<>();
        CompletableFuture<SearchResult> other = running.putIfAbsent(question, own);
        if (other != null) {
            return resultOf(other); // every request counts for the limit of the service
        }
        try {
            own.complete(new Search(code, active, refresh ? Map.of() : cache.find(code.key())).run());
        } catch (RuntimeException | Error failed) { // whatever it is, the others must not wait for ever
            own.completeExceptionally(failed);
            throw failed;
        } finally {
            running.remove(question);
        }
        return own.join();
    }

    /** Waits for the search of another request; its failure is thrown as if this one had failed itself. */
    private static SearchResult resultOf(CompletableFuture<SearchResult> other) {
        try {
            return other.join();
        } catch (CompletionException failed) {
            switch (failed.getCause()) {
                case RuntimeException cause -> throw cause;
                case Error cause -> throw cause;
                case null, default -> throw failed;
            }
        }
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
                    hit = remembered(provider).map(this::recall).orElseGet(() -> ask(provider));
                }
            }
            return new SearchResult(hit, attempts);
        }

        /** The member of the family whose answer is cached. */
        private Optional<ReadyProvider> remembered(ReadyProvider provider) {
            return member(other -> isSameFamily(provider, other) && remembered.containsKey(other.id()));
        }

        /** Takes the cached answer; one that names another member leads there as if it had just been given. */
        private Optional<Hit> recall(ReadyProvider provider) {
            LookupOutcome outcome = remembered.get(provider.id());
            Optional<Hit> hit = settle(provider, outcome, true);
            return outcome instanceof Elsewhere elsewhere ? askSister(provider, elsewhere) : hit;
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
                case Found found -> remember(provider, found, hit);
                case NotFound notFound -> remember(provider, notFound, hit);
                case Elsewhere elsewhere -> {
                    remember(provider, elsewhere, hit);
                    yield askSister(provider, elsewhere);
                }
                case Failed failed -> hit;
            };
        }

        /** The member that has the product, unless it is switched off. */
        private Optional<Hit> askSister(ReadyProvider provider, Elsewhere elsewhere) {
            return member(other -> isSameFamily(provider, other)
                    && other.provider().identifier().equals(elsewhere.providerIdentifier())).flatMap(this::ask);
        }

        /** Notes the attempt; every answer but a failure of a single service is the answer of the family. */
        private Optional<Hit> settle(ReadyProvider provider, LookupOutcome outcome, boolean cached) {
            attempts.add(LookupAttempt.of(provider.name(), outcome, cached));
            if (!(outcome instanceof Failed failed) || failed.reason() == LookupFailure.RATE_LIMITED) {
                settledFamilies.add(provider.provider().family());
            }
            return outcome instanceof Found found ? Optional.of(new Hit(provider, found.product())) : Optional.empty();
        }

        private Optional<Hit> remember(ReadyProvider provider, LookupOutcome outcome, Optional<Hit> hit) {
            List<Long> family = active.stream().filter(other -> isSameFamily(provider, other)).map(ReadyProvider::id)
                    .toList();
            try {
                cache.store(family, provider.id(), provider.version(), code.key(), outcome);
            } catch (ConcurrencyFailureException overtaken) {
                // a deadlock or a lock held too long: the answer is good without a cache
                LOG.debug("The answer of barcode service {} was not kept", provider.id());
            }
            return hit;
        }

        private static boolean isSameFamily(ReadyProvider one, ReadyProvider other) {
            return one.provider().family().equals(other.provider().family());
        }
    }
}
