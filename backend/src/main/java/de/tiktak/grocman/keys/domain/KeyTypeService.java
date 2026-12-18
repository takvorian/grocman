package de.tiktak.grocman.keys.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.keys.persistence.BookingKeyRepository;
import de.tiktak.grocman.keys.persistence.KeyTypeRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Key types (FM-K-1, FM-K-2, FM-K-4, FM-BK-4; W22.1, W22.3). The usage is fixed at creation: keys of a product key
 * type are attached to products, keys of a booking key type to bookings, and neither may silently become the other.
 */
@Service
public class KeyTypeService {

    /** Fields of {@link KeyTypeDraft} and {@link KeyTypeChange}, as named in the requests. */
    public static final String NAME_FIELD = "name";
    public static final String REQUIRED_FIELD = "required";
    public static final String BOOKING_TYPES_FIELD = "bookingTypes";

    /** Placeholder id for "no key type to exclude" when checking a new key type. */
    private static final long NO_ID = -1L;

    private final KeyTypeRepository keyTypes;
    private final BookingKeyRepository keys;
    private final KeyUsages usages;

    KeyTypeService(KeyTypeRepository keyTypes, BookingKeyRepository keys, KeyUsages usages) {
        this.keyTypes = keyTypes;
        this.keys = keys;
        this.usages = usages;
    }

    /** One page of key types, optionally only those of one usage (FM-K-4: filter by usage). */
    @Transactional(readOnly = true)
    public Page<KeyTypeView> list(@Nullable KeyUsage usage, Pageable pageable) {
        Page<KeyType> page = usage == null ? keyTypes.findAll(pageable) : keyTypes.findByUsage(usage, pageable);
        Map<Long, Long> keyCounts = keyCounts(page.getContent().stream().map(KeyType::getId).toList());
        return page.map(type -> KeyTypeView.of(type, keyCounts.getOrDefault(type.getId(), 0L)));
    }

    /** @throws NotFoundException 404 when the key type does not exist */
    @Transactional(readOnly = true)
    public KeyTypeView get(long id) {
        return view(keyTypes.findById(id).orElseThrow(KeyTypeService::notFound));
    }

    /**
     * Creates a key type (W22.3), never a system type.
     *
     * @throws ValidationException 400 for an invalid name, or {@code NOT_FOR_PRODUCT_KEYS} when a product key type
     *     gets booking types or "required"
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}, or {@code BOOKING_TYPE_ALREADY_ASSIGNED} when one of the
     *     booking types belongs to another key type (also when a concurrent request assigned it first)
     */
    @Transactional
    public KeyTypeView create(KeyTypeDraft draft) {
        validate(draft.name(), draft.usage(), draft.required(), draft.bookingTypes());
        if (keyTypes.existsByNormalizedName(UniqueNames.comparisonKey(draft.name()))) {
            throw new ConflictException(ErrorCodes.NAME_NOT_UNIQUE);
        }
        requireFree(draft.bookingTypes(), NO_ID);
        KeyType type = new KeyType(draft.name(), draft.usage());
        type.setRequired(draft.required());
        type.assignBookingTypes(draft.bookingTypes());
        return view(saveAndFlush(type));
    }

    /**
     * Replaces name, "required" and booking types of a key type (W22.1, W22.3); system key types too (FM-K-2:
     * renamable).
     *
     * @throws NotFoundException 404 when the key type does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version, {@code NAME_NOT_UNIQUE},
     *     {@code BOOKING_TYPE_ALREADY_ASSIGNED}
     * @throws ValidationException 400 as for {@link #create}
     */
    @Transactional
    public KeyTypeView update(long id, long version, KeyTypeChange change) {
        KeyType type = keyTypes.findLockedById(id).orElseThrow(KeyTypeService::notFound);
        OptimisticLocking.verify(version, type);
        validate(change.name(), type.getUsage(), change.required(), change.bookingTypes());
        if (keyTypes.existsByNormalizedNameAndIdNot(UniqueNames.comparisonKey(change.name()), id)) {
            throw new ConflictException(ErrorCodes.NAME_NOT_UNIQUE);
        }
        requireFree(change.bookingTypes(), id);
        type.rename(change.name());
        type.setRequired(change.required());
        type.assignBookingTypes(change.bookingTypes());
        return view(saveAndFlush(type));
    }

    /**
     * Deletes a key type with its keys and booking type assignments in one transaction (W22.3).
     *
     * @throws NotFoundException 404 when the key type does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version, {@code KEY_TYPE_IN_USE} when
     *     one of its keys is used (FM-K-3)
     * @throws BusinessRuleException 422 {@code SYSTEM_KEY_TYPE_NOT_DELETABLE} for a shipped system key type (FM-K-2)
     */
    @Transactional
    public void delete(long id, long version) {
        KeyType type = keyTypes.findLockedById(id).orElseThrow(KeyTypeService::notFound);
        OptimisticLocking.verify(version, type);
        if (type.isSystem()) {
            throw new BusinessRuleException(ErrorCodes.SYSTEM_KEY_TYPE_NOT_DELETABLE);
        }
        List<BookingKey> ownKeys = keys.findByKeyTypeIdOrderBySortOrderAscIdAsc(id);
        if (usages.anyInUse(ownKeys.stream().map(BookingKey::getId).toList())) {
            throw new ConflictException(ErrorCodes.KEY_TYPE_IN_USE);
        }
        keys.deleteAll(ownKeys);
        keyTypes.delete(type);
        keyTypes.flush();
    }

    private static void validate(String name, KeyUsage usage, boolean required, Set<BookingType> bookingTypes) {
        UniqueNames.requireValidName(NAME_FIELD, name, KeyType.NAME_MAX_LENGTH);
        if (usage == KeyUsage.PRODUCT) {
            List<FieldViolation> violations = new ArrayList<>();
            if (!bookingTypes.isEmpty()) {
                violations.add(new FieldViolation(BOOKING_TYPES_FIELD, ErrorCodes.FIELD_NOT_FOR_PRODUCT_KEYS));
            }
            if (required) {
                violations.add(new FieldViolation(REQUIRED_FIELD, ErrorCodes.FIELD_NOT_FOR_PRODUCT_KEYS));
            }
            if (!violations.isEmpty()) {
                throw new ValidationException(violations);
            }
        }
    }

    /** FM-BK-4: a booking type has at most one key type. */
    private void requireFree(Set<BookingType> bookingTypes, long ownId) {
        if (!bookingTypes.isEmpty() && !keyTypes.findOwnersOfAnyExcept(bookingTypes, ownId).isEmpty()) {
            throw new ConflictException(ErrorCodes.BOOKING_TYPE_ALREADY_ASSIGNED);
        }
    }

    /** Saves; a race that only the database's unique constraints catch gets the code of the check before it. */
    private KeyType saveAndFlush(KeyType type) {
        try {
            return keyTypes.saveAndFlush(type);
        } catch (DataIntegrityViolationException rejected) {
            if (UniqueConstraints.isViolated(rejected, UniqueConstraints.BOOKING_TYPE)) {
                throw new ConflictException(ErrorCodes.BOOKING_TYPE_ALREADY_ASSIGNED);
            }
            if (UniqueConstraints.isViolated(rejected, UniqueConstraints.KEY_TYPE_NAME)) {
                throw new ConflictException(ErrorCodes.NAME_NOT_UNIQUE);
            }
            throw rejected;
        }
    }

    private KeyTypeView view(KeyType type) {
        return KeyTypeView.of(type, keyCounts(List.of(type.getId())).getOrDefault(type.getId(), 0L));
    }

    private Map<Long, Long> keyCounts(List<Long> keyTypeIds) {
        if (keyTypeIds.isEmpty()) {
            return Map.of();
        }
        return keys.countByKeyTypes(keyTypeIds).stream()
                .collect(Collectors.toMap(KeyCount::keyTypeId, KeyCount::count));
    }

    private static NotFoundException notFound() {
        return new NotFoundException(ErrorCodes.NOT_FOUND);
    }
}
