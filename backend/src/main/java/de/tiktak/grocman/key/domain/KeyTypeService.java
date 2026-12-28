package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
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
import java.util.ArrayList;
import java.util.EnumSet;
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
        List<Long> ids = page.getContent().stream().map(KeyType::getId).toList();
        Map<Long, KeyCounts> counts = counts(ids);
        Map<Long, Set<BookingType>> bookingTypes = bookingTypesOf(ids);
        return page.map(type -> KeyTypeView.of(type,
                bookingTypes.getOrDefault(type.getId(), EnumSet.noneOf(BookingType.class)),
                counts.getOrDefault(type.getId(), KeyCounts.NONE)));
    }

    /** @throws NotFoundException 404 when the key type does not exist */
    @Transactional(readOnly = true)
    public KeyTypeView get(long id) {
        return view(keyTypes.findById(id).orElseThrow(KeyTypeService::notFound));
    }

    /**
     * Creates a key type (W22.3), never a system type.
     *
     * @throws ValidationException 400 for an invalid name, {@code DUPLICATE} when a booking type is named twice, or
     *     {@code NOT_FOR_PRODUCT_KEYS} when a product key type gets booking types or "required"
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}, or {@code BOOKING_TYPE_ALREADY_ASSIGNED} when one of the
     *     booking types belongs to another key type (also when a concurrent request assigned it first)
     * @throws BusinessRuleException 422 {@code REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY} for "required": a new key type
     *     has no keys yet, so it becomes required by an update once it has an active key
     */
    @Transactional
    public KeyTypeView create(KeyTypeDraft draft) {
        keyTypes.lockAllInIdOrder();
        Set<BookingType> bookingTypes = validate(draft.name(), draft.usage(), draft.required(), draft.bookingTypes());
        if (draft.required()) {
            throw new BusinessRuleException(ErrorCodes.REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY);
        }
        if (keyTypes.existsByNormalizedName(UniqueNames.comparisonKey(draft.name()))) {
            throw ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
        }
        requireFree(bookingTypes, NO_ID);
        KeyType type = new KeyType(draft.name(), draft.usage());
        type.assignBookingTypes(bookingTypes);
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
     * @throws BusinessRuleException 422 {@code REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY} for "required" while the key type
     *     has no active key: no booking of its types would be possible (FM-BK-4)
     */
    @Transactional
    public KeyTypeView update(long id, long version, KeyTypeChange change) {
        KeyType type = lockAllAndFind(id);
        OptimisticLocking.verify(version, type);
        Set<BookingType> bookingTypes = validate(change.name(), type.getUsage(), change.required(),
                change.bookingTypes());
        if (change.required() && !keys.existsByKeyTypeIdAndActiveTrue(id)) {
            throw new BusinessRuleException(ErrorCodes.REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY);
        }
        if (keyTypes.existsByNormalizedNameAndIdNot(UniqueNames.comparisonKey(change.name()), id)) {
            throw ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
        }
        requireFree(bookingTypes, id);
        type.rename(change.name());
        type.setRequired(change.required());
        type.assignBookingTypes(bookingTypes);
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
        KeyType type = lockAllAndFind(id);
        OptimisticLocking.verify(version, type);
        if (type.isSystem()) {
            throw new BusinessRuleException(ErrorCodes.SYSTEM_KEY_TYPE_NOT_DELETABLE);
        }
        List<BookingKey> ownKeys = keys.findByKeyTypeIdOrderBySortOrderAscIdAsc(id);
        if (usages.anyInUse(ownKeys.stream().map(BookingKey::getId).toList())) {
            throw new ConflictException(ErrorCodes.KEY_TYPE_IN_USE);
        }
        usages.deleteUnused(() -> {
            keys.deleteAll(ownKeys);
            keyTypes.delete(type);
            keyTypes.flush();
        }, ErrorCodes.KEY_TYPE_IN_USE);
    }

    /** @return the booking types as a set, once each was found to be named only once (H4) */
    private static Set<BookingType> validate(String name, KeyUsage usage, boolean required,
            List<BookingType> bookingTypes) {
        UniqueNames.requireValidName(NAME_FIELD, name, KeyType.NAME_MAX_LENGTH);
        Set<BookingType> distinct = bookingTypes.isEmpty() ? EnumSet.noneOf(BookingType.class)
                : EnumSet.copyOf(bookingTypes);
        if (distinct.size() != bookingTypes.size()) {
            throw new ValidationException(new FieldViolation(BOOKING_TYPES_FIELD, ErrorCodes.FIELD_DUPLICATE));
        }
        if (usage == KeyUsage.PRODUCT) {
            List<FieldViolation> violations = new ArrayList<>();
            if (!distinct.isEmpty()) {
                violations.add(new FieldViolation(BOOKING_TYPES_FIELD, ErrorCodes.FIELD_NOT_FOR_PRODUCT_KEYS));
            }
            if (required) {
                violations.add(new FieldViolation(REQUIRED_FIELD, ErrorCodes.FIELD_NOT_FOR_PRODUCT_KEYS));
            }
            if (!violations.isEmpty()) {
                throw new ValidationException(violations);
            }
        }
        return distinct;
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
            if (UniqueViolations.isViolated(rejected, UniqueConstraints.BOOKING_TYPE)) {
                throw new ConflictException(ErrorCodes.BOOKING_TYPE_ALREADY_ASSIGNED);
            }
            if (UniqueViolations.isViolated(rejected, UniqueConstraints.KEY_TYPE_NAME)) {
                throw ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
            }
            throw rejected;
        }
    }

    private KeyTypeView view(KeyType type) {
        return KeyTypeView.of(type, counts(List.of(type.getId())).getOrDefault(type.getId(), KeyCounts.NONE));
    }

    /** Keys and their uses per key type (W22.1, FM-K-3); key types without keys are absent. */
    private Map<Long, KeyCounts> counts(List<Long> keyTypeIds) {
        if (keyTypeIds.isEmpty()) {
            return Map.of();
        }
        List<KeyOfType> ofTypes = keys.findKeysOfTypes(keyTypeIds);
        Map<Long, Long> uses = usages.count(ofTypes.stream().map(KeyOfType::keyId).toList());
        return ofTypes.stream().collect(Collectors.toMap(KeyOfType::keyTypeId,
                key -> new KeyCounts(1, uses.get(key.keyId())), KeyCounts::plus));
    }

    /** H9: changes of key type definitions are serialised; see {@link KeyTypeRepository#lockAllInIdOrder()}. */
    private KeyType lockAllAndFind(long id) {
        return keyTypes.lockAllInIdOrder().stream().filter(type -> type.getId() == id).findFirst()
                .orElseThrow(KeyTypeService::notFound);
    }

    private Map<Long, Set<BookingType>> bookingTypesOf(List<Long> keyTypeIds) {
        if (keyTypeIds.isEmpty()) {
            return Map.of();
        }
        return keyTypes.findBookingTypesOf(keyTypeIds).stream().collect(Collectors.groupingBy(
                KeyTypeBookingType::keyTypeId,
                Collectors.mapping(KeyTypeBookingType::bookingType,
                        Collectors.toCollection(() -> EnumSet.noneOf(BookingType.class)))));
    }

    private static NotFoundException notFound() {
        return new NotFoundException(ErrorCodes.NOT_FOUND);
    }
}
