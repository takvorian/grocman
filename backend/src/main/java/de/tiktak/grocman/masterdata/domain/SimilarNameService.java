package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.ProductGroupRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds active master data by a similar name ({@link NameSimilarity}): the product group for the category of a barcode
 * service (FM-BC-2), the products a new barcode may belong to (FM-P-5), and for {@link RecordNames} what a name of a
 * script may have meant (API-SCRIPT-2). Suggestions only; nothing is changed.
 */
@Service
public class SimilarNameService {

    /** Three of four words in common; a single common word is enough only for a name of one word. */
    private static final double SIMILAR = 0.7;

    private final ProductRepository products;
    private final ProductGroupRepository groups;

    SimilarNameService(ProductRepository products, ProductGroupRepository groups) {
        this.products = products;
        this.groups = groups;
    }

    /** At most {@code limit} products whose name is similar to one of {@code names}, the most similar first. */
    @Transactional(readOnly = true)
    public List<RecordRef> products(Collection<String> names, int limit) {
        return mostSimilar(names, prepare(products.findActiveNames()), limit);
    }

    /** A record with its name prepared for the comparison. */
    record Candidate(RecordRef record, NameSimilarity.Name name) {
    }

    static List<Candidate> prepare(Collection<RecordRef> records) {
        return records.stream().map(record -> new Candidate(record, NameSimilarity.prepare(record.name()))).toList();
    }

    /** At most {@code limit} records whose name is similar to one of {@code names}, the most similar first. */
    static List<RecordRef> mostSimilar(Collection<String> names, List<Candidate> candidates, int limit) {
        List<NameSimilarity.Name> wanted = names.stream().map(NameSimilarity::prepare).toList();
        return candidates.stream().map(candidate -> Rated.of(candidate, wanted)).filter(Rated::isSimilar)
                .sorted(Rated.BEST_FIRST).limit(limit).map(Rated::record).toList();
    }

    /**
     * The product group for a product of these categories.
     *
     * @param categories from the most specific to the most general; the first with a similar group decides
     */
    @Transactional(readOnly = true)
    public Optional<RecordRef> productGroup(List<String> categories) {
        if (categories.isEmpty()) {
            return Optional.empty();
        }
        List<Candidate> active = prepare(groups.findActiveNames());
        return categories.stream().flatMap(category -> mostSimilar(List.of(category), active, 1).stream()).findFirst();
    }

    private record Rated(RecordRef record, double similarity) {

        static final Comparator<Rated> BEST_FIRST = Comparator.comparingDouble(Rated::similarity).reversed()
                .thenComparing(rated -> rated.record().id());

        static Rated of(Candidate candidate, List<NameSimilarity.Name> names) {
            return new Rated(candidate.record(), names.stream()
                    .mapToDouble(name -> NameSimilarity.of(name, candidate.name())).max().orElse(0));
        }

        boolean isSimilar() {
            return similarity >= SIMILAR;
        }
    }
}
