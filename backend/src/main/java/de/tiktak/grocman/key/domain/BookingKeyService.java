package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.key.persistence.BookingKeyRepository;
import de.tiktak.grocman.key.persistence.KeyTypeRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The keys of a key type (FM-K-1, FM-K-3; W22.2, W22.4). Every change locks the key type first
 * ({@link KeyTypeRepository#findLockedById}): changes of the keys of one key type run one after the other, so that
 * "at most one default key per key type" (FM-K-3) also holds for concurrent requests on every database.
 */
@Service
public class BookingKeyService {

    /** Fields of {@link KeyDraft}, as named in the requests. */
    public static final String NAME_FIELD = "name";
    public static final String DEFAULT_FIELD = "isDefault";
    /** Field of the reorder request naming the keys in their new order. */
    public static final String ORDER_FIELD = "keys";

    private final KeyTypeRepository keyTypes;
    private final BookingKeyRepository keys;
    private final KeyUsages usages;

    BookingKeyService(KeyTypeRepository keyTypes, BookingKeyRepository keys, KeyUsages usages) {
        this.keyTypes = keyTypes;
        this.keys = keys;
        this.usages = usages;
    }

    /**
     * One page of the keys of a key type, active or not, each with its use count.
     *
     * @throws NotFoundException 404 when the key type does not exist
     */
    @Transactional(readOnly = true)
    public Page<KeyView> list(long keyTypeId, Pageable pageable) {
        requireKeyType(keyTypeId);
        Page<BookingKey> page = keys.findByKeyTypeId(keyTypeId, pageable);
        Map<Long, Long> uses = usages.count(page.getContent().stream().map(BookingKey::getId).toList());
        return page.map(key -> KeyView.of(key, uses.get(key.getId())));
    }

    /** @throws NotFoundException 404 when the key does not exist or belongs to another key type */
    @Transactional(readOnly = true)
    public KeyView get(long keyTypeId, long keyId) {
        return view(find(keyTypeId, keyId));
    }

    /**
     * Adds a key at the end of the order (W22.2). A new default replaces the previous one (FM-K-3).
     *
     * @throws NotFoundException 404 when the key type does not exist
     * @throws ValidationException 400 for an invalid name or {@code DEFAULT_KEY_INACTIVE}
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE} within the key type
     */
    @Transactional
    public KeyView create(long keyTypeId, KeyDraft draft) {
        KeyType type = lockKeyType(keyTypeId);
        validate(draft);
        if (keys.existsByKeyTypeIdAndNormalizedName(keyTypeId, UniqueNames.comparisonKey(draft.name()))) {
            throw nameNotUnique();
        }
        BookingKey key = new BookingKey(type, draft.name(), draft.color(), keys.maxSortOrder(keyTypeId) + 1);
        if (draft.defaultKey()) {
            clearDefault(keyTypeId);
        }
        apply(key, draft);
        return view(saveAndFlush(key));
    }

    /**
     * Replaces name, colour, default and active flag of a key (W22.2). Deactivating is how a key in use is retired
     * (FM-K-3); an inactive key cannot be the default, so deactivating the default key needs {@code isDefault=false}
     * in the same request.
     *
     * @throws NotFoundException 404 when the key does not exist or belongs to another key type
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version, {@code NAME_NOT_UNIQUE}
     * @throws ValidationException 400 for an invalid name or {@code DEFAULT_KEY_INACTIVE}
     * @throws BusinessRuleException 422 {@code LAST_ACTIVE_KEY_OF_REQUIRED_TYPE} when it deactivates the last active
     *     key of a required key type (FM-BK-4)
     */
    @Transactional
    public KeyView update(long keyTypeId, long keyId, long version, KeyDraft draft) {
        KeyType type = lockKeyType(keyTypeId);
        BookingKey key = find(keyTypeId, keyId);
        OptimisticLocking.verify(version, key);
        validate(draft);
        if (key.isActive() && !draft.active()) {
            requireAnotherActiveKey(type, key);
        }
        if (keys.existsByKeyTypeIdAndNormalizedNameAndIdNot(keyTypeId, UniqueNames.comparisonKey(draft.name()),
                keyId)) {
            throw nameNotUnique();
        }
        if (draft.defaultKey() && !key.isDefaultKey()) {
            clearDefault(keyTypeId);
        }
        key.rename(draft.name());
        key.recolor(draft.color());
        apply(key, draft);
        return view(saveAndFlush(key));
    }

    /**
     * Saves; a name that only the database's unique constraint catches gets the error of the check before it. The lock
     * on the key type normally prevents that race.
     */
    private BookingKey saveAndFlush(BookingKey key) {
        return UniqueViolations.translate(() -> keys.saveAndFlush(key), UniqueConstraints.KEY_NAME,
                BookingKeyService::nameNotUnique);
    }

    private static ConflictException nameNotUnique() {
        return ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
    }

    /**
     * Deletes a key that is not used (FM-K-3).
     *
     * @throws NotFoundException 404 when the key does not exist or belongs to another key type
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version, {@code KEY_IN_USE} when it is
     *     used by bookings or products: deactivate it instead
     * @throws BusinessRuleException 422 {@code LAST_ACTIVE_KEY_OF_REQUIRED_TYPE} for the last active key of a required
     *     key type (FM-BK-4)
     */
    @Transactional
    public void delete(long keyTypeId, long keyId, long version) {
        KeyType type = lockKeyType(keyTypeId);
        BookingKey key = find(keyTypeId, keyId);
        OptimisticLocking.verify(version, key);
        if (key.isActive()) {
            requireAnotherActiveKey(type, key);
        }
        if (usages.anyInUse(List.of(keyId))) {
            throw new ConflictException(ErrorCodes.KEY_IN_USE);
        }
        usages.deleteUnused(() -> {
            keys.delete(key);
            keys.flush();
        }, ErrorCodes.KEY_IN_USE);
    }

    /**
     * Sets the order of all keys of a key type at once (W22.2, "drag to reorder"): position i of the list becomes
     * sort order i + 1.
     *
     * @param order every key of the key type exactly once, with the version the client read
     * @return all keys in the new order
     * @throws NotFoundException 404 when the key type does not exist
     * @throws ValidationException 400 {@code DUPLICATE} on {@code keys} when the list names a key twice
     * @throws ConflictException 409 {@code KEY_ORDER_MISMATCH} when the list does not name exactly the current keys
     *     (a key was added or deleted meanwhile), {@code CONCURRENT_MODIFICATION} when one of the keys was changed
     *     since it was read
     */
    @Transactional
    public List<KeyView> reorder(long keyTypeId, List<KeyVersion> order) {
        lockKeyType(keyTypeId);
        Map<Long, BookingKey> current = keys.findByKeyTypeIdOrderBySortOrderAscIdAsc(keyTypeId).stream()
                .collect(Collectors.toMap(BookingKey::getId, Function.identity()));
        Set<Long> requested = new HashSet<>();
        order.forEach(entry -> requested.add(entry.id()));
        if (requested.size() != order.size()) {
            throw new ValidationException(new FieldViolation(ORDER_FIELD, ErrorCodes.FIELD_DUPLICATE));
        }
        if (!requested.equals(current.keySet())) {
            throw new ConflictException(ErrorCodes.KEY_ORDER_MISMATCH);
        }
        for (int position = 0; position < order.size(); position++) {
            BookingKey key = current.get(order.get(position).id());
            OptimisticLocking.verify(order.get(position).version(), key);
            key.setSortOrder(position + 1);
        }
        keys.flush();
        Map<Long, Long> uses = usages.count(current.keySet());
        return order.stream().map(entry -> current.get(entry.id()))
                .map(key -> KeyView.of(key, uses.get(key.getId()))).toList();
    }

    /**
     * Finds a shipped key again, whatever it is called now, e.g. {@link ShippedKey#INVENTORY_REASON_INITIAL_STOCK} as
     * suggestion for the initial stock (FM-P-6). The key keeps its code when it is renamed or deactivated (check
     * {@link KeyView#active()}); once deleted it is gone and never comes back (Q-I18N-7).
     *
     * @return the key, also when inactive; empty when it or its key type was deleted
     */
    @Transactional(readOnly = true)
    public Optional<KeyView> findShipped(ShippedKey shipped) {
        return keys.findByKeyTypeShippedKeyAndShippedKey(shipped.keyType(), shipped.code()).map(this::view);
    }

    /**
     * The keys with these ids, whatever their key type, for modules that refer to keys (product tags, FM-K-4).
     *
     * @return in the order of the key types' ids and of the keys; unknown ids are missing
     */
    @Transactional(readOnly = true)
    public List<KeyTag> findTags(Collection<Long> keyIds) {
        return keyIds.isEmpty() ? List.of() : keys.findWithKeyType(keyIds).stream().map(KeyTag::of).toList();
    }

    /** FM-BK-4: a required key type keeps at least one active key, otherwise none of its bookings is possible. */
    private void requireAnotherActiveKey(KeyType type, BookingKey key) {
        if (type.isRequired() && !keys.existsByKeyTypeIdAndActiveTrueAndIdNot(type.getId(), key.getId())) {
            throw new BusinessRuleException(ErrorCodes.LAST_ACTIVE_KEY_OF_REQUIRED_TYPE);
        }
    }

    private static void validate(KeyDraft draft) {
        UniqueNames.requireValidName(NAME_FIELD, draft.name(), BookingKey.NAME_MAX_LENGTH);
        if (draft.defaultKey() && !draft.active()) {
            throw new ValidationException(new FieldViolation(DEFAULT_FIELD, ErrorCodes.FIELD_DEFAULT_KEY_INACTIVE));
        }
    }

    /** FM-K-3: the key type loses its default, before a new one is set (under the lock of the key type). */
    private void clearDefault(long keyTypeId) {
        keys.findByKeyTypeIdOrderBySortOrderAscIdAsc(keyTypeId).stream()
                .filter(BookingKey::isDefaultKey)
                .forEach(previous -> previous.setDefaultKey(false));
    }

    private static void apply(BookingKey key, KeyDraft draft) {
        key.setDefaultKey(draft.defaultKey());
        key.setActive(draft.active());
    }

    private KeyType lockKeyType(long keyTypeId) {
        return keyTypes.findLockedById(keyTypeId).orElseThrow(BookingKeyService::notFound);
    }

    private void requireKeyType(long keyTypeId) {
        if (!keyTypes.existsById(keyTypeId)) {
            throw notFound();
        }
    }

    private BookingKey find(long keyTypeId, long keyId) {
        return keys.findByIdAndKeyTypeId(keyId, keyTypeId).orElseThrow(BookingKeyService::notFound);
    }

    private KeyView view(BookingKey key) {
        return KeyView.of(key, usages.count(List.of(key.getId())).get(key.getId()));
    }

    private static NotFoundException notFound() {
        return new NotFoundException(ErrorCodes.NOT_FOUND);
    }
}
