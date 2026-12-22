package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.file.domain.FileMetadata;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.masterdata.persistence.RecordFilters;
import de.tiktak.grocman.masterdata.persistence.StoreProductGroupOrderRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stores (FM-L-2, FM-L-4, W10.1). The logo is prepared by {@link StoreLogoService}. */
@Service
public class StoreService {

    /** Field of the reorder request naming the stores in their new order. */
    public static final String ORDER_FIELD = "stores";
    /** Field of the receipt text, as named in the requests. */
    public static final String RECEIPT_TEXT_FIELD = "receiptText";
    /** Properties the list can be sorted by. */
    public static final Set<String> SORTABLE_FIELDS = Set.of("id", "name", "sortOrder", "active");
    /** Name of every stored logo file (the content is always a PNG, whatever was uploaded). */
    static final String LOGO_FILE_NAME = "store-logo.png";
    private static final String NAME_CONSTRAINT = "uk_store_normalized_name";

    private final StoreRepository stores;
    private final StoreProductGroupOrderRepository groupOrders;
    private final FileService files;
    private final RecordUses uses;

    StoreService(StoreRepository stores, StoreProductGroupOrderRepository groupOrders, FileService files,
            RecordUses uses) {
        this.stores = stores;
        this.groupOrders = groupOrders;
        this.files = files;
        this.uses = uses;
    }

    /**
     * One page of stores.
     *
     * @param text part of the name, ignoring case and accents; {@code null} for all
     * @param active only active or only inactive ones; {@code null} for all
     */
    @Transactional(readOnly = true)
    public Page<StoreView> list(@Nullable String text, @Nullable Boolean active, Pageable pageable) {
        Page<Store> page = stores.findAll(RecordFilters.matching(text, active, Map.of()), pageable);
        Map<Long, UseCounts> counts = uses.count(RecordKind.STORE, page.map(Store::getId).getContent());
        return page.map(store -> StoreView.of(store, counts.get(store.getId())));
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the store does not exist */
    @Transactional(readOnly = true)
    public StoreView get(long id) {
        return view(NamedRecords.find(stores, id));
    }

    /**
     * Adds a store without logo at the end of the order.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for an invalid name or receipt text
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code NAME_NOT_UNIQUE}
     */
    @Transactional
    public StoreView create(StoreDraft draft) {
        validate(draft);
        NamedRecords.requireValidUniqueName(stores, draft.name(), null);
        Store store = new Store(draft, stores.maxSortOrder() + 1);
        return view(NamedRecords.saveAndFlush(stores, store, NAME_CONSTRAINT));
    }

    /**
     * Replaces name, description, colour, receipt text and active flag (W10.1); the logo stays.
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the store does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION},
     *     {@code NAME_NOT_UNIQUE}
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for an invalid name or receipt text
     */
    @Transactional
    public StoreView update(long id, long version, StoreDraft draft) {
        Store store = NamedRecords.find(stores, id);
        OptimisticLocking.verify(version, store);
        validate(draft);
        NamedRecords.requireValidUniqueName(stores, draft.name(), id);
        store.apply(draft);
        return view(NamedRecords.saveAndFlush(stores, store, NAME_CONSTRAINT));
    }

    /**
     * Deletes a store that nothing uses, with its own product group order (FM-L-3) and its logo, in one transaction.
     * It locks the store first, like a save of the store's order, so a save waits and then finds the store gone (404).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the store does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}, or
     *     {@code STORE_IN_USE}: deactivate it instead
     */
    @Transactional
    public void delete(long id, long version) {
        Store store = stores.findLockedById(id).orElseThrow(NamedRecords::notFound);
        OptimisticLocking.verify(version, store);
        NamedRecords.requireUnused(uses.count(RecordKind.STORE, id), ErrorCodes.STORE_IN_USE);
        Long logo = store.getLogoFileId();
        groupOrders.deleteAll(groupOrders.findByStoreId(id));
        NamedRecords.deleteAndFlush(stores, store, ErrorCodes.STORE_IN_USE);
        if (logo != null) {
            files.delete(logo);
        }
    }

    /**
     * Sets the order of all stores at once (W10.1, drag to reorder).
     *
     * @param order every store exactly once, with the version the client read
     * @return all stores in the new order
     * @throws de.tiktak.grocman.common.error.ValidationException 400 as {@link Reordering#requireEveryOnce}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public List<StoreView> reorder(List<RecordVersion> order) {
        Map<Long, Store> current = stores.findAll().stream()
                .collect(Collectors.toMap(Store::getId, Function.identity()));
        List<Store> ordered = Reordering.apply(ORDER_FIELD, order, current);
        stores.flush();
        Map<Long, UseCounts> counts = uses.count(RecordKind.STORE, current.keySet());
        return ordered.stream().map(store -> StoreView.of(store, counts.get(store.getId()))).toList();
    }

    /**
     * Stores a prepared logo (FM-L-2) and deletes the one it replaces, in one transaction.
     *
     * @param png the logo as {@link LogoImages#toLogo} made it
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the store does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public StoreView attachLogo(long id, long version, byte[] png) {
        Store store = NamedRecords.find(stores, id);
        OptimisticLocking.verify(version, store);
        FileMetadata logo = files.store(LOGO_FILE_NAME, png);
        return replaceLogo(store, logo.id());
    }

    /**
     * Removes the logo (FM-L-2): the store shows its name on its colour again. Without a logo nothing changes.
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the store does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public StoreView removeLogo(long id, long version) {
        Store store = NamedRecords.find(stores, id);
        OptimisticLocking.verify(version, store);
        return replaceLogo(store, null);
    }

    private StoreView replaceLogo(Store store, @Nullable Long logo) {
        Long previous = store.getLogoFileId();
        store.setLogoFileId(logo);
        Store saved = stores.saveAndFlush(store);
        if (previous != null) {
            files.delete(previous);
        }
        return view(saved);
    }

    /**
     * FM-L-4: the receipt text is matched line by line against a receipt's header, so it is a single line: no line
     * breaks or tabs ({@code TEXT_NOT_SINGLE_LINE}) and none of the characters names refuse
     * ({@code TEXT_INVALID_CHARACTER}). Its length counts as stored, without the spaces that are dropped
     * ({@code TEXT_TOO_LONG}).
     */
    private static void validate(StoreDraft draft) {
        String stored = Store.singleLine(draft.receiptText());
        if (stored == null) {
            return;
        }
        if (!Store.isSingleLine(stored)) {
            throw invalidReceiptText(ErrorCodes.FIELD_TEXT_NOT_SINGLE_LINE);
        }
        if (!UniqueNames.hasOnlyAllowedCharacters(stored)) {
            throw invalidReceiptText(ErrorCodes.FIELD_TEXT_INVALID_CHARACTER);
        }
        if (stored.length() > Store.RECEIPT_TEXT_MAX_LENGTH) {
            throw invalidReceiptText(ErrorCodes.FIELD_TEXT_TOO_LONG, Store.RECEIPT_TEXT_MAX_LENGTH);
        }
    }

    private static ValidationException invalidReceiptText(String code, Object... args) {
        return new ValidationException(new FieldViolation(RECEIPT_TEXT_FIELD, code, args));
    }

    private StoreView view(Store store) {
        return StoreView.of(store, uses.count(RecordKind.STORE, store.getId()));
    }
}
