package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.ProviderSecrets.UsableSecrets;
import de.tiktak.grocman.barcode.persistence.BarcodeLookupCacheRepository;
import de.tiktak.grocman.barcode.persistence.BarcodeProviderRepository;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.RecordVersion;
import de.tiktak.grocman.masterdata.domain.Reordering;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Administers the services of the barcode lookup: activation, order, credentials, own services (FM-BC-6, W23.3). */
@Service
public class BarcodeProviderService {

    private static final String NAME_FIELD = "name";
    private static final String ORDER_FIELD = "providers";
    private static final String NAME_CONSTRAINT = "uk_barcode_provider_normalized_name";

    private final BarcodeProviderRepository rows;
    private final BarcodeLookupCacheRepository cache;
    private final ProviderRegistry registry;
    private final ProviderSecrets secrets;

    BarcodeProviderService(BarcodeProviderRepository rows, BarcodeLookupCacheRepository cache,
            ProviderRegistry registry, ProviderSecrets secrets) {
        this.rows = rows;
        this.cache = cache;
        this.registry = registry;
        this.secrets = secrets;
    }

    /** All services in the order they are asked. */
    @Transactional(readOnly = true)
    public List<ProviderView> list() {
        return rows.findAllByOrderBySortOrderAscIdAsc().stream().map(this::view).toList();
    }

    /** @throws NotFoundException 404 */
    @Transactional(readOnly = true)
    public ProviderView get(long id) {
        return view(find(id));
    }

    /**
     * Adds a freely configured service, asked last.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 naming the invalid fields
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}
     */
    @Transactional
    public ProviderView create(ProviderDraft draft) {
        requireFreeName(draft.name(), null);
        ProviderDraftRules.checkConfigured(draft, null, UsableSecrets.NONE);
        BarcodeProvider row = BarcodeProvider.configured(draft.name(), rows.maxSortOrder() + 1);
        row.change(draft.active(), draft.timeoutSeconds(), draft.contact());
        save(row); // the secrets are bound to the id
        configure(row, draft);
        return view(save(row));
    }

    /**
     * Replaces the settings; secrets that are not sent stay.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 naming the invalid fields, among them the fixed
     *     ones of a shipped service
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}, {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public ProviderView update(long id, long version, ProviderDraft draft) {
        BarcodeProvider row = findLocked(id);
        OptimisticLocking.verify(version, row);
        if (row.isShipped()) {
            boolean needsKey = registry.service(row).filter(BarcodeLookupProvider::needsKey).isPresent();
            ProviderDraftRules.checkShipped(draft, row, needsKey);
            draft.key().ifPresent(key -> storeKey(row, key));
        } else {
            requireFreeName(draft.name(), id);
            ProviderDraftRules.checkConfigured(draft, row, secrets.usable(row));
            row.rename(draft.name());
            configure(row, draft);
            cache.deleteByProvider(id); // read with other paths or from another address
        }
        row.change(draft.active(), draft.timeoutSeconds(), draft.contact());
        return view(save(row));
    }

    private void configure(BarcodeProvider row, ProviderDraft draft) {
        Map<String, StoredHeader> stored = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        row.getHeaders().forEach(header -> stored.put(header.name(), header));
        List<StoredHeader> headers = new ArrayList<>();
        for (ProviderDraft.Header header : draft.headers()) {
            headers.add(header.value().isPresent()
                    ? secrets.encryptHeader(row.getId(), header.name(), header.value().value())
                    : new StoredHeader(header.name(), stored.get(header.name()).encryptedValue()));
        }
        Map<LookupField, String> paths = new EnumMap<>(LookupField.class);
        draft.paths().forEach(path -> paths.put(path.field(), path.path().strip()));
        row.configure(draft.address(), headers, paths);
        draft.key().ifPresent(key -> storeKey(row, key));
    }

    private void storeKey(BarcodeProvider row, @Nullable String key) {
        row.setEncryptedKey(key == null ? null : secrets.encryptKey(row.getId(), key));
    }

    /**
     * Sets the order in which the services are asked.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 {@code DUPLICATE}
     * @throws ConflictException 409 {@code ORDER_MISMATCH}, {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public List<ProviderView> reorder(List<RecordVersion> order) {
        Map<Long, BarcodeProvider> all = rows.findAll().stream()
                .collect(Collectors.toMap(BarcodeProvider::getId, Function.identity()));
        Reordering.requireEveryOnce(ORDER_FIELD, order, all.keySet());
        for (int index = 0; index < order.size(); index++) {
            BarcodeProvider row = all.get(order.get(index).id());
            OptimisticLocking.verify(order.get(index).version(), row);
            row.setSortOrder(index + 1);
        }
        rows.flush();
        return list();
    }

    /**
     * Deletes a configured service with its credentials and cached answers. The origin recorded with products stays.
     *
     * @throws BusinessRuleException 422 {@code BARCODE_PROVIDER_NOT_DELETABLE} for a shipped one
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public void delete(long id, long version) {
        BarcodeProvider row = findLocked(id);
        OptimisticLocking.verify(version, row);
        if (row.isShipped()) {
            throw new BusinessRuleException(ErrorCodes.BARCODE_PROVIDER_NOT_DELETABLE);
        }
        cache.deleteByProvider(id);
        rows.delete(row);
        rows.flush();
    }

    /**
     * The service, locked: {@link LookupCache} locks it as well, so an answer that arrives at this very moment is
     * either stored before the change forgets it, or not stored any more.
     */
    private BarcodeProvider findLocked(long id) {
        return rows.findForUpdateById(id).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private BarcodeProvider find(long id) {
        return rows.findById(id).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private void requireFreeName(String name, @Nullable Long ownId) {
        UniqueNames.requireValidName(NAME_FIELD, name, BarcodeProvider.NAME_MAX_LENGTH);
        String key = UniqueNames.comparisonKey(name);
        if (ownId == null ? rows.existsByNormalizedName(key) : rows.existsByNormalizedNameAndIdNot(key, ownId)) {
            throw nameNotUnique();
        }
    }

    private BarcodeProvider save(BarcodeProvider row) {
        return UniqueViolations.translate(() -> rows.saveAndFlush(row), NAME_CONSTRAINT,
                BarcodeProviderService::nameNotUnique);
    }

    private static ConflictException nameNotUnique() {
        return ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
    }

    private ProviderView view(BarcodeProvider row) {
        Optional<BarcodeLookupProvider> service = registry.service(row);
        String address = row.getAddress();
        UsableSecrets usable = secrets.usable(row);
        boolean needsKey = address == null ? service.filter(BarcodeLookupProvider::needsKey).isPresent()
                : ServiceAddress.needsKey(address);
        return new ProviderView(row.getId(), row.getVersion(), row.getName(), row.getService(), row.isActive(),
                row.getSortOrder(), row.getTimeoutSeconds(), row.getContact(), address, needsKey,
                usable.key(), row.getHeaders().stream().map(StoredHeader::name)
                        .map(name -> new ProviderView.Header(name, usable.headerNames().contains(name))).toList(),
                row.getPaths(), service.map(BarcodeLookupProvider::dataLicence).orElse(null),
                service.map(BarcodeLookupProvider::pictureLicence).orElse(null));
    }
}
