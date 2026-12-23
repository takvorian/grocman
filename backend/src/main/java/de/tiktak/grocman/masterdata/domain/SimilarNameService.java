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
 * service (FM-BC-2) and the products a new barcode may belong to (FM-P-5). Suggestions only; nothing is changed.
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
        return products.findActiveNames().stream().map(product -> Rated.of(product, names)).filter(Rated::isSimilar)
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
        List<RecordRef> active = groups.findActiveNames();
        return categories.stream()
                .flatMap(category -> active.stream().map(group -> Rated.of(group, List.of(category)))
                        .filter(Rated::isSimilar).sorted(Rated.BEST_FIRST).limit(1))
                .map(Rated::record).findFirst();
    }

    private record Rated(RecordRef record, double similarity) {

        static final Comparator<Rated> BEST_FIRST = Comparator.comparingDouble(Rated::similarity).reversed()
                .thenComparing(rated -> rated.record().id());

        static Rated of(RecordRef record, Collection<String> names) {
            return new Rated(record, names.stream().mapToDouble(name -> NameSimilarity.of(name, record.name())).max()
                    .orElse(0));
        }

        boolean isSimilar() {
            return similarity >= SIMILAR;
        }
    }
}
