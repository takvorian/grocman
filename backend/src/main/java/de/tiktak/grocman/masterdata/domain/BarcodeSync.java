package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Barcodes that follow another system (FM-IMP-3): many at once in the transaction of the import, by the rules of a
 * single save ({@link ProductBarcodes}), with a fixed number of statements to look things up. It is not all or nothing:
 * a barcode the rules refuse is left as it is, and the caller learns why. The last price is never touched (FM-PR-5).
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class BarcodeSync {

    private static final String CODE_FIELD = "barcode";

    private final ProductBarcodeRepository barcodes;
    private final ProductBarcodes rules;
    private final ProductRules products;
    private final UnitRepository units;
    private final StoreRepository stores;
    private final InstallationCalendar calendar;

    BarcodeSync(ProductBarcodeRepository barcodes, ProductBarcodes rules, ProductRules products, UnitRepository units,
            StoreRepository stores, InstallationCalendar calendar) {
        this.barcodes = barcodes;
        this.rules = rules;
        this.products = products;
        this.units = units;
        this.stores = stores;
        this.calendar = calendar;
    }

    /**
     * A barcode to create or change.
     *
     * @param current {@code null}: a new one; else as it was read, and it stays with its product
     * @param draft its last price does not count
     */
    public record Entry(@Nullable StoredBarcode current, long productId, BarcodeDraft draft) {

        private String key() {
            return BarcodeCodes.key(draft.barcode());
        }

        private boolean givesUpItsCode() {
            return current != null && !current.key().equals(key());
        }
    }

    /**
     * What became of an entry.
     *
     * @param id {@code null} when it was refused and is no barcode yet
     * @param refusals the rules it breaks; empty when it was saved
     */
    public record Result(@Nullable Long id, List<FieldViolation> refusals) {
    }

    /** An entry the rules allow. */
    private record Allowed(int index, Entry entry, @Nullable ProductBarcode barcode,
            ProductBarcodes.Checked checked) {
    }

    /** Every barcode, by ascending id. */
    public List<StoredBarcode> findAll() {
        return barcodes.findStored();
    }

    /**
     * Saves the entries the rules allow: two of them can swap their codes, and a new one can have a code another gives
     * up. Locks their products first, all at once in the order of their ids.
     *
     * @param entries each barcode at most once
     * @return in the order of the entries
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when a barcode, its product or what it refers to
     *     was changed or deleted meanwhile
     * @throws IllegalStateException in a transaction that is not {@code READ_COMMITTED}
     */
    public List<Result> save(List<Entry> entries) {
        Map<Long, Product> owners = byId(products.lock(entries.stream().map(Entry::productId).distinct().toList()));
        Map<Long, ProductBarcode> present = byId(barcodes.findAllById(
                entries.stream().map(Entry::current).filter(Objects::nonNull).map(StoredBarcode::id).toList()));
        preload(entries, owners.values());
        Result[] results = new Result[entries.size()];
        List<Allowed> allowed = new ArrayList<>();
        for (int index = 0; index < results.length; index++) {
            Entry entry = entries.get(index);
            ProductBarcode barcode = entry.current() == null ? null : unchanged(present, entry.current());
            List<FieldViolation> violations = new ArrayList<>();
            ProductBarcodes.Checked checked = rules.check(entry.draft(), "", barcode, violations);
            if (violations.isEmpty()) {
                allowed.add(new Allowed(index, entry, barcode, checked));
            } else {
                results[index] = refused(entry, violations);
            }
        }
        refuseTakenCodes(allowed, results);
        saveAllowed(allowed, owners, results);
        return List.of(results);
    }

    private static <T extends BaseEntity> Map<Long, T> byId(Collection<T> records) {
        return records.stream().collect(Collectors.toMap(BaseEntity::getId, Function.identity()));
    }

    private static ProductBarcode unchanged(Map<Long, ProductBarcode> present, StoredBarcode read) {
        ProductBarcode barcode = present.get(read.id());
        if (barcode == null) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
        OptimisticLocking.verify(read.version(), barcode);
        return barcode;
    }

    private static Result refused(Entry entry, List<FieldViolation> violations) {
        return new Result(entry.current() == null ? null : entry.current().id(), List.copyOf(violations));
    }

    /** Loads what the entries and the units of their products refer to; the rules then take it from the session. */
    private void preload(List<Entry> entries, Collection<Product> owners) {
        units.findAllById(Stream.concat(entries.stream().map(entry -> entry.draft().unitId()),
                        owners.stream().flatMap(owner -> Stream.of(owner.getStockUnit(), owner.getPurchaseUnit())
                                .filter(Objects::nonNull).map(BaseEntity::getId)))
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        stores.findAllById(entries.stream().map(entry -> entry.draft().storeId()).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    }

    /**
     * FM-P-4: a code stands at one product once. The first entry with a code gets it. One that is refused keeps its
     * present code, which another entry may have counted on, so the rest is judged again.
     */
    private void refuseTakenCodes(List<Allowed> allowed, Result[] results) {
        Map<String, Long> stored = allowed.isEmpty() ? Map.of() : barcodes
                .findByNormalizedBarcodeIn(allowed.stream().map(next -> next.entry().key()).toList()).stream()
                .collect(Collectors.toMap(ProductBarcode::getNormalizedBarcode, ProductBarcode::getId));
        boolean settled = false;
        while (!settled) {
            Map<String, Long> holders = new HashMap<>(stored);
            allowed.stream().map(Allowed::entry).filter(Entry::givesUpItsCode)
                    .forEach(entry -> holders.remove(Objects.requireNonNull(entry.current()).key()));
            List<Allowed> refused = new ArrayList<>();
            for (Allowed next : allowed) {
                StoredBarcode current = next.entry().current();
                long own = current == null ? -next.index() - 1L : current.id();
                if (!Objects.equals(Objects.requireNonNullElse(holders.putIfAbsent(next.entry().key(), own), own),
                        own)) {
                    refused.add(next);
                }
            }
            refused.forEach(next -> results[next.index()] = refused(next.entry(),
                    List.of(new FieldViolation(CODE_FIELD, ErrorCodes.FIELD_BARCODE_NOT_UNIQUE))));
            allowed.removeAll(refused);
            settled = refused.isEmpty();
        }
    }

    private void saveAllowed(List<Allowed> allowed, Map<Long, Product> owners, Result[] results) {
        List<Allowed> renamed = allowed.stream().filter(next -> next.entry().givesUpItsCode()).toList();
        renamed.forEach(next -> Objects.requireNonNull(next.barcode()).claimNoCode());
        if (!renamed.isEmpty()) {
            barcodes.flush(); // every code that is given up is free before another barcode gets it
        }
        LocalDate today = calendar.today();
        List<ProductBarcode> changed = allowed.stream().map(next -> changed(next, owners, today)).toList();
        rules.saveAll(changed);
        for (int position = 0; position < changed.size(); position++) {
            results[allowed.get(position).index()] = new Result(changed.get(position).getId(), List.of());
        }
    }

    private static ProductBarcode changed(Allowed next, Map<Long, Product> owners, LocalDate today) {
        BarcodeDraft draft = next.entry().draft();
        ProductBarcode barcode = next.barcode();
        if (barcode != null) {
            barcode.follow(draft, next.checked().unit(), next.checked().store());
            return barcode;
        }
        Product owner = owners.get(next.entry().productId());
        if (owner == null) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
        return new ProductBarcode(owner, new BarcodeDraft(draft.barcode(), draft.amount(), draft.unitId(),
                draft.storeId(), null, draft.note()), next.checked().unit(), next.checked().store(), today);
    }
}
