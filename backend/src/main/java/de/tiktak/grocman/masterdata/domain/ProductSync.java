package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
 * single save ({@link ProductBatch}), with their conversions. Unlike a bulk change it is not all or nothing: a product
 * the rules refuse is left as it is, and the caller learns why.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class ProductSync {

    private static final int PAGE_SIZE = 500;

    private final ProductRepository products;
    private final ProductRules rules;
    private final ProductBatch batch;
    private final ProductDefaults defaults;
    private final UnitConversionService conversions;

    ProductSync(ProductRepository products, ProductRules rules, ProductBatch batch, ProductDefaults defaults,
            UnitConversionService conversions) {
        this.products = products;
        this.rules = rules;
        this.batch = batch;
        this.defaults = defaults;
        this.conversions = conversions;
    }

    /**
     * A product to create or change.
     *
     * @param id {@code null}: a new one
     * @param draft every amount in the stock unit it names
     * @param newParent position of the entry that creates its parent; the draft then names none
     */
    public record Entry(@Nullable Long id, ProductDraft draft, @Nullable Integer newParent) {

        private boolean hasParent() {
            return newParent != null || draft.links().parentProductId() != null;
        }

        private Entry withParent(@Nullable Long parentId) {
            return new Entry(id, draft.withParent(parentId), null);
        }
    }

    /**
     * A conversion of a product to create or change.
     *
     * @param productId {@code null}: of a product that is created
     * @param newProduct position of the entry that creates it, else {@code null}
     * @param id {@code null}: a new conversion
     * @param version the one the conversion was read with; without meaning for a new one
     */
    public record OwnConversion(@Nullable Long productId, @Nullable Integer newProduct, @Nullable Long id,
            long version, ConversionDraft draft) {

        private UnitConversionService.OfProduct of(long owner) {
            return new UnitConversionService.OfProduct(owner, id, version, draft);
        }
    }

    /**
     * What became of everything.
     *
     * @param products in the order of the entries
     * @param conversions the ids of the conversions in their order; {@code null}: not saved, because its product was
     *     refused
     */
    public record Saved(List<Result> products, List<@Nullable Long> conversions) {
    }

    /**
     * What became of an entry.
     *
     * @param id {@code null} when it was refused and is no product yet
     * @param refusals the rules it breaks; empty when it was saved
     * @param parentRefused it was saved without the parent it was to have, because that one was refused or the rules do
     *     not allow it as a parent
     * @param keptParentId the parent it keeps then, if any
     * @param changed whether anything about the product is different now
     */
    public record Result(@Nullable Long id, List<FieldViolation> refusals, boolean parentRefused,
            @Nullable Long keptParentId, boolean changed) {
    }

    /**
     * Products were refused after their conversions had been saved: the transaction has to be rolled back and all of it
     * done again, with these refusals known from the beginning.
     */
    @SuppressWarnings("serial") // never written anywhere
    public static final class RefusedAfterConversions extends RuntimeException {

        private final Map<Long, List<FieldViolation>> refusals;

        private RefusedAfterConversions(Map<Long, List<FieldViolation>> refusals) {
            super("Products with conversions were refused: " + refusals.keySet());
            this.refusals = Map.copyOf(refusals);
        }

        /** The rules broken, by the id of the product; at least one product. */
        public Map<Long, List<FieldViolation>> refusals() {
            return refusals;
        }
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
     * parent of another. Leaving one out can break a rule for another one, so the rest is judged again. A product is
     * never refused because of its parent: it is saved without.
     *
     * <p>The conversions of products GrocMan has are saved before the products are judged, because a new stock unit is
     * converted with them (FM-U-6). When such a product is refused, nothing of this transaction may stay, so that
     * nothing about the product has changed, not even the version of a conversion.
     *
     * @param entries each product at most once
     * @param own conversions of the entries or of other products, each at most once
     * @param refused products known to be refused, by their ids: neither they nor their conversions are saved
     * @throws RefusedAfterConversions when others than these are refused and have conversions to save
     * @throws ConflictException 409 as for {@link ProductBatch#save} and {@link UnitConversionService#update}
     */
    public Saved save(List<Entry> entries, List<OwnConversion> own, Map<Long, List<FieldViolation>> refused) {
        return new Saving(entries, own, refused).run();
    }

    /** One call of {@link #save}. */
    private final class Saving {

        private final List<Entry> entries;
        private final List<OwnConversion> own;
        /** What is still to be saved; {@code null}: refused. */
        private final @Nullable Entry[] open;
        private final Result[] results;
        private final @Nullable Long[] conversionIds;
        private final Map<Long, List<FieldViolation>> refusedBefore;
        private final Map<Long, List<FieldViolation>> refusedNow = new HashMap<>();

        Saving(List<Entry> entries, List<OwnConversion> own, Map<Long, List<FieldViolation>> refusedBefore) {
            this.entries = entries;
            this.own = own;
            this.open = entries.toArray(Entry[]::new);
            this.results = new Result[open.length];
            this.conversionIds = new Long[own.size()];
            this.refusedBefore = refusedBefore;
        }

        Saved run() {
            for (int index = 0; index < open.length; index++) {
                Long id = entries.get(index).id();
                if (id != null && refusedBefore.containsKey(id)) {
                    refuse(index, refusedBefore.get(id));
                }
            }
            Map<Long, Product> locked = lock();
            loadKeys(locked); // after the next flush Hibernate would read them product by product
            Map<Long, Long> versions = locked.values().stream()
                    .collect(Collectors.toMap(Product::getId, Product::getVersion));
            saveConversions(this::openProduct);
            saveChecked(allowed(locked), versions);
            saveConversions(conversion -> conversion.newProduct() == null ? null
                    : results[conversion.newProduct()].id());
            return new Saved(List.of(results), Collections.unmodifiableList(Arrays.asList(conversionIds)));
        }

        /** Judges until the rules allow all that is left. */
        private List<ProductBatch.Checked> allowed(Map<Long, Product> locked) {
            while (true) {
                List<ProductBatch.RowViolation> violations = new ArrayList<>();
                List<ProductBatch.Row> rows = rows(locked);
                List<ProductBatch.Checked> checked = rows.isEmpty() ? List.of() : batch.check(rows, violations);
                if (violations.isEmpty()) {
                    requireNoneWithConversions();
                    return checked;
                }
                refuse(violations, locked);
            }
        }

        /** Their conversions are saved already. */
        private void requireNoneWithConversions() {
            Map<Long, List<FieldViolation>> withConversions = new HashMap<>();
            for (OwnConversion conversion : own) {
                Long productId = conversion.productId();
                if (productId != null && refusedNow.containsKey(productId)) {
                    withConversions.put(productId, refusedNow.get(productId));
                }
            }
            if (!withConversions.isEmpty()) {
                throw new RefusedAfterConversions(withConversions);
            }
        }

        private @Nullable Long openProduct(OwnConversion conversion) {
            Long productId = conversion.productId();
            return productId == null || refusedBefore.containsKey(productId) ? null : productId;
        }

        /** Saves the conversions whose product this names. */
        private void saveConversions(Function<OwnConversion, @Nullable Long> productOf) {
            List<Integer> positions = IntStream.range(0, own.size())
                    .filter(position -> productOf.apply(own.get(position)) != null).boxed().toList();
            if (positions.isEmpty()) {
                return;
            }
            List<ConversionView> saved = conversions.saveForProducts(positions.stream().map(own::get)
                    .map(conversion -> conversion.of(Objects.requireNonNull(productOf.apply(conversion), "filtered")))
                    .toList());
            for (int index = 0; index < saved.size(); index++) {
                conversionIds[positions.get(index)] = saved.get(index).id();
            }
        }

        private Map<Long, Product> lock() {
            return rules.lock(entries.stream()
                            .flatMap(entry -> Stream.of(entry.id(), entry.draft().links().parentProductId()))
                            .filter(Objects::nonNull).collect(Collectors.toSet())).stream()
                    .collect(Collectors.toMap(Product::getId, Function.identity()));
        }

        private void loadKeys(Map<Long, Product> locked) {
            entries.stream().map(Entry::id).filter(Objects::nonNull).map(locked::get).filter(Objects::nonNull)
                    .forEach(Product::toDraft);
        }

        private List<ProductBatch.Row> rows(Map<Long, Product> locked) {
            return IntStream.range(0, open.length).filter(index -> open[index] != null).mapToObj(index -> {
                Entry entry = open[index];
                return new ProductBatch.Row(index, entry.id() == null ? null
                        : Objects.requireNonNull(locked.get(entry.id()), "locked before"), entry.draft(),
                        entry.newParent(), new NamedAmounts(true, true));
            }).toList();
        }

        private void refuse(int index, List<FieldViolation> violations) {
            results[index] = new Result(entries.get(index).id(), violations, false, null, false);
            open[index] = null;
        }

        private void refuse(List<ProductBatch.RowViolation> violations, Map<Long, Product> locked) {
            Map<Integer, List<FieldViolation>> byEntry = violations.stream().collect(Collectors.groupingBy(
                    ProductBatch.RowViolation::row,
                    Collectors.mapping(ProductBatch.RowViolation::violation, Collectors.toList())));
            byEntry.forEach((index, found) -> {
                Entry entry = Objects.requireNonNull(open[index], "only open ones are judged");
                if (entry.hasParent() && found.stream()
                        .anyMatch(violation -> violation.field().equals(ProductReferenceFinder.PARENT_FIELD))) {
                    open[index] = entry.withParent(parentInPlaceOf(entry, locked));
                } else {
                    refuse(index, found);
                    if (entry.id() != null) {
                        refusedNow.put(entry.id(), found);
                    }
                }
            });
            for (int index = 0; index < open.length; index++) {
                Entry entry = open[index];
                if (entry != null && entry.newParent() != null && open[entry.newParent()] == null) {
                    open[index] = entry.withParent(null);
                }
            }
        }

        /** A product whose parent stays the child of another one keeps that one, if it is its parent already. */
        private @Nullable Long parentInPlaceOf(Entry entry, Map<Long, Product> locked) {
            Product chosen = locked.get(entry.draft().links().parentProductId());
            Product current = locked.get(entry.id());
            Product above = chosen == null ? null : chosen.getParentProduct();
            return above != null && current != null && above.equals(current.getParentProduct()) ? above.getId() : null;
        }

        /** @param versions of the products before anything was changed */
        private void saveChecked(List<ProductBatch.Checked> checked, Map<Long, Long> versions) {
            List<Product> saved = checked.isEmpty() ? List.of() : batch.save(checked);
            for (int position = 0; position < saved.size(); position++) {
                int index = checked.get(position).row().index();
                Product product = saved.get(position);
                Entry entry = Objects.requireNonNull(open[index], "saved");
                boolean parentRefused = !entry.equals(entries.get(index));
                results[index] = new Result(product.getId(), List.of(), parentRefused,
                        parentRefused ? entry.draft().links().parentProductId() : null,
                        !Objects.equals(versions.get(product.getId()), product.getVersion()));
            }
        }
    }
}
