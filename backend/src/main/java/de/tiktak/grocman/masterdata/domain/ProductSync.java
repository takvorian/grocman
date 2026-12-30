package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Products that follow another system (FM-IMP-1): many at once in the transaction of the import, by the rules of a
 * single save ({@link ProductBatch}). Unlike a bulk change it is not all or nothing: a product the rules refuse is left
 * as it is, and the caller learns why.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class ProductSync {

    private static final int PAGE_SIZE = 500;

    private final ProductRepository products;
    private final ProductRules rules;
    private final ProductBatch batch;
    private final ProductDefaults defaults;

    ProductSync(ProductRepository products, ProductRules rules, ProductBatch batch, ProductDefaults defaults) {
        this.products = products;
        this.rules = rules;
        this.batch = batch;
        this.defaults = defaults;
    }

    /**
     * A product to create or change.
     *
     * @param id {@code null}: a new one
     * @param draft every amount in the stock unit it names
     * @param newParent position of the entry that creates its parent; the draft then names none
     */
    public record Entry(@Nullable Long id, ProductDraft draft, @Nullable Integer newParent) {

        private Entry withoutNewParent() {
            return new Entry(id, draft, null);
        }
    }

    /**
     * What became of an entry.
     *
     * @param id {@code null} when it was refused and is no product yet
     * @param refusals the rules it breaks; empty when it was saved
     * @param parentRefused it was saved without parent, because the entry that was to create it was refused
     */
    public record Result(@Nullable Long id, List<FieldViolation> refusals, boolean parentRefused) {
    }

    /** Every product, by ascending id. */
    public List<StoredProduct> findAll() {
        List<StoredProduct> all = new ArrayList<>();
        Pageable next = PageRequest.of(0, PAGE_SIZE, Sort.by("id"));
        while (true) {
            Page<Product> page = products.findAll((_, _, _) -> null, next);
            page.forEach(product -> all.add(new StoredProduct(product.getId(), product.getVersion(),
                    product.toDraft())));
            if (!page.hasNext()) {
                return all;
            }
            next = next.next();
        }
    }

    /** Which picture every product has, if any (FM-P-9). */
    public List<ProductPicture> findPictures() {
        return products.findPictures();
    }

    /** The same for one product as it is now; empty when it does not exist (any more). */
    public Optional<ProductPicture> findPicture(long id) {
        return products.findPicture(id);
    }

    /** What a new product gets when nothing is said about it (FM-P-1); it has no name. */
    public ProductDraft newProduct() {
        return defaults.newProduct();
    }

    /**
     * Locks the products that change and the parents chosen, all at once in the order of their ids and before anything
     * is changed, so that what was decided about them still holds.
     *
     * @param versions the version each of them was read with, by id
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when one was changed or deleted since
     * @throws IllegalStateException in a transaction that is not {@code READ_COMMITTED}
     */
    public void lock(Map<Long, Long> versions) {
        if (versions.isEmpty()) {
            return;
        }
        rules.lock(versions.keySet());
        Map<Long, Long> now = products.findVersions(versions.keySet()).stream()
                .collect(Collectors.toMap(ProductVersion::id, ProductVersion::version));
        if (!now.equals(versions)) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
    }

    /**
     * Saves the entries the rules allow, judged together: two of them can swap their names, and one can create the
     * parent of another. Leaving one out can break a rule for another one, so the rest is judged again.
     *
     * @param entries each product at most once
     * @return in the order of the entries
     * @throws ConflictException 409 as for {@link ProductBatch#save}
     */
    public List<Result> save(List<Entry> entries) {
        Map<Long, Product> locked = rules.lock(entries.stream()
                        .flatMap(entry -> Stream.of(entry.id(), entry.draft().links().parentProductId()))
                        .filter(Objects::nonNull).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        Entry[] open = entries.toArray(Entry[]::new);
        Result[] results = new Result[open.length];
        while (true) {
            Map<Integer, List<FieldViolation>> refused = new HashMap<>();
            List<ProductBatch.RowViolation> violations = new ArrayList<>();
            List<ProductBatch.Row> rows = rows(open, locked);
            if (rows.isEmpty()) {
                return List.of(results);
            }
            List<ProductBatch.Checked> checked = batch.check(rows, violations);
            violations.forEach(violation -> refused.computeIfAbsent(violation.row(), _ -> new ArrayList<>())
                    .add(violation.violation()));
            if (refused.isEmpty()) {
                saveChecked(checked, entries, open, results);
                return List.of(results);
            }
            refused.forEach((index, found) -> {
                results[index] = new Result(entries.get(index).id(), found, false);
                open[index] = null;
            });
            for (int index = 0; index < open.length; index++) {
                if (open[index] != null && refused.containsKey(open[index].newParent())) {
                    open[index] = open[index].withoutNewParent();
                }
            }
        }
    }

    private static List<ProductBatch.Row> rows(@Nullable Entry[] open, Map<Long, Product> locked) {
        return IntStream.range(0, open.length).filter(index -> open[index] != null).mapToObj(index -> {
            Entry entry = open[index];
            return new ProductBatch.Row(index, entry.id() == null ? null
                    : Objects.requireNonNull(locked.get(entry.id()), "locked before"), entry.draft(),
                    entry.newParent(), new NamedAmounts(true, true));
        }).toList();
    }

    private void saveChecked(List<ProductBatch.Checked> checked, List<Entry> entries, Entry[] open,
            Result[] results) {
        List<Product> saved = batch.save(checked);
        for (int position = 0; position < saved.size(); position++) {
            int index = checked.get(position).row().index();
            results[index] = new Result(saved.get(position).getId(), List.of(),
                    !Objects.equals(entries.get(index).newParent(), open[index].newParent()));
        }
    }
}
