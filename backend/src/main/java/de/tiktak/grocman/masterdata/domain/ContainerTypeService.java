package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.persistence.ContainerTypeRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.Permission;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Container types (FM-CT-1, W08.4): unique names, empty weight in grams, optional capacity, order by drag and drop. A
 * container type in use (reported through {@link RecordUseCounter}) is only deactivated, never deleted.
 */
@Service
public class ContainerTypeService {

    /** Fields of {@link ContainerTypeDraft}, as named in the requests. */
    public static final String NAME_FIELD = "name";
    public static final String CAPACITY_AMOUNT_FIELD = "capacityAmount";
    public static final String CAPACITY_UNIT_FIELD = "capacityUnitId";
    /** Field of the reorder request naming the container types in their new order. */
    public static final String ORDER_FIELD = "containerTypes";

    private static final Map<String, String> SORT_ALIASES = Map.of(NAME_FIELD, "normalizedName");

    private final ContainerTypeRepository containerTypes;
    private final UnitRepository units;
    private final RecordUses usages;
    private final ContainerTareFollower stock;
    private final CurrentUser currentUser;

    ContainerTypeService(ContainerTypeRepository containerTypes, UnitRepository units, RecordUses usages,
            ContainerTareFollower stock, CurrentUser currentUser) {
        this.containerTypes = containerTypes;
        this.units = units;
        this.usages = usages;
        this.stock = stock;
        this.currentUser = currentUser;
    }

    /** One page of container types, each with its use count. */
    @Transactional(readOnly = true)
    public Page<ContainerTypeView> list(ContainerTypeFilter filter, Pageable pageable) {
        Pageable sorted = SortAliases.replace(pageable, SORT_ALIASES);
        Page<ContainerType> page = filter.active() == null ? containerTypes.findAll(sorted)
                : containerTypes.findByActive(filter.active(), sorted);
        Map<Long, UseCounts> uses = usages.count(RecordKind.CONTAINER_TYPE,
                page.map(ContainerType::getId).getContent());
        return page.map(type -> ContainerTypeView.of(type, uses.get(type.getId()).total()));
    }

    /** @throws NotFoundException 404 when the container type does not exist */
    @Transactional(readOnly = true)
    public ContainerTypeView get(long id) {
        return view(find(id));
    }

    /**
     * What a changed tare of the container type can take along (W08.4).
     *
     * @throws NotFoundException 404 when the container type does not exist
     */
    @Transactional(readOnly = true)
    public ContainerTareUse tareUse(long id) {
        return stock.count(id, find(id).getTareWeight());
    }

    /**
     * Adds a container type at the end of the order (W08.4).
     *
     * @throws ValidationException 400 for an invalid name, {@code CAPACITY_INCOMPLETE}, {@code UNIT_UNKNOWN}
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}
     */
    @Transactional
    public ContainerTypeView create(ContainerTypeDraft draft) {
        Unit capacityUnit = validate(draft);
        if (containerTypes.existsByNormalizedName(UniqueNames.comparisonKey(draft.name()))) {
            throw nameNotUnique();
        }
        // Two concurrent creations may get the same position; no lock is needed: every order (the list, the order
        // endpoint) breaks the tie by id, so the order stays deterministic, and the next reorder renumbers them.
        ContainerType type = new ContainerType(containerTypes.maxSortOrder() + 1);
        type.change(draft, capacityUnit);
        return view(saveAndFlush(type));
    }

    /**
     * Replaces every field of a container type but its position (W08.4). A changed tare weight applies to new
     * assignments; the stock entries that have the present one get it only when asked for, all in this transaction.
     *
     * @param stockFollows whether {@link ContainerTareFollower} takes the stock along
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} also when an entry would silently be left out
     * @throws AccessDeniedException 403: who changes master data may not change stock without {@code STOCK_BOOK}
     * @throws NotFoundException 404 when the container type does not exist
     * @throws ValidationException 400 as for {@link #create}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version, {@code NAME_NOT_UNIQUE}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ContainerTypeView update(long id, long version, ContainerTypeDraft draft, boolean stockFollows) {
        if (stockFollows && !currentUser.require().permissions().contains(Permission.STOCK_BOOK)) {
            throw new AccessDeniedException("Missing permission to change stock entries");
        }
        ContainerType type = find(id);
        OptimisticLocking.verify(version, type);
        Unit capacityUnit = validate(draft);
        if (containerTypes.existsByNormalizedNameAndIdNot(UniqueNames.comparisonKey(draft.name()), id)) {
            throw nameNotUnique();
        }
        BigDecimal tareBefore = type.getTareWeight();
        boolean tareFollows = stockFollows && tareBefore.compareTo(draft.tareWeight()) != 0;
        if (tareFollows) {
            stock.follow(type, draft.tareWeight()); // first: a booking, too, comes to the container type last
        }
        type.change(draft, capacityUnit);
        saveAndFlush(type);
        if (tareFollows) {
            requireNoneLeftOut(id, tareBefore);
        }
        return view(type);
    }

    /**
     * Deletes a container type that is not used (FM-CT-1).
     *
     * @throws NotFoundException 404 when the container type does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version, {@code CONTAINER_TYPE_IN_USE}
     *     when something uses it, also when a use was added concurrently: deactivate it instead
     */
    @Transactional
    public void delete(long id, long version) {
        ContainerType type = find(id);
        OptimisticLocking.verify(version, type);
        NamedRecords.requireUnused(usages.count(RecordKind.CONTAINER_TYPE, id), ErrorCodes.CONTAINER_TYPE_IN_USE);
        try {
            containerTypes.delete(type);
            containerTypes.flush();
        } catch (DataIntegrityViolationException concurrentUse) {
            throw new ConflictException(ErrorCodes.CONTAINER_TYPE_IN_USE);
        }
    }

    /**
     * Sets the order of all container types at once (W08.4, drag to reorder): position i of the list becomes sort
     * order i + 1.
     *
     * @param order every container type exactly once, with the version the client read
     * @return all container types in the new order
     * @throws ValidationException 400 {@code DUPLICATE} on {@code containerTypes} when the list names one twice
     * @throws ConflictException 409 {@code ORDER_MISMATCH} when the list does not name exactly the
     *     current container types, {@code CONCURRENT_MODIFICATION} when one was changed since it was read
     */
    @Transactional
    public List<ContainerTypeView> reorder(List<ContainerTypeVersion> order) {
        Map<Long, ContainerType> current = containerTypes.findAllByOrderBySortOrderAscIdAsc().stream()
                .collect(Collectors.toMap(ContainerType::getId, Function.identity()));
        Set<Long> requested = new HashSet<>();
        order.forEach(entry -> requested.add(entry.id()));
        if (requested.size() != order.size()) {
            throw new ValidationException(new FieldViolation(ORDER_FIELD, ErrorCodes.FIELD_DUPLICATE));
        }
        if (!requested.equals(current.keySet())) {
            throw new ConflictException(ErrorCodes.ORDER_MISMATCH);
        }
        for (int position = 0; position < order.size(); position++) {
            ContainerType type = current.get(order.get(position).id());
            OptimisticLocking.verify(order.get(position).version(), type);
            type.setSortOrder(position + 1);
        }
        containerTypes.flush();
        Map<Long, UseCounts> uses = usages.count(RecordKind.CONTAINER_TYPE, current.keySet());
        return order.stream().map(entry -> current.get(entry.id()))
                .map(type -> ContainerTypeView.of(type, uses.get(type.getId()).total())).toList();
    }

    /** @return the capacity unit, {@code null} without capacity */
    private @Nullable Unit validate(ContainerTypeDraft draft) {
        UniqueNames.requireValidName(NAME_FIELD, draft.name(), ContainerType.NAME_MAX_LENGTH);
        if (draft.capacityAmount() == null && draft.capacityUnitId() == null) {
            return null;
        }
        if (draft.capacityAmount() == null) {
            throw new ValidationException(new FieldViolation(CAPACITY_AMOUNT_FIELD,
                    ErrorCodes.FIELD_CAPACITY_INCOMPLETE));
        }
        if (draft.capacityUnitId() == null) {
            throw new ValidationException(new FieldViolation(CAPACITY_UNIT_FIELD,
                    ErrorCodes.FIELD_CAPACITY_INCOMPLETE));
        }
        return units.findById(draft.capacityUnitId()).orElseThrow(() -> new ValidationException(
                new FieldViolation(CAPACITY_UNIT_FIELD, ErrorCodes.FIELD_UNIT_UNKNOWN)));
    }

    /**
     * Another product got its first entry with the old tare while this waited. Its lock can no longer be taken in the
     * order of the ids, and a new attempt needs a new transaction, which a service joined to another one cannot begin:
     * so nothing is changed, and the same request can simply be sent again.
     */
    private void requireNoneLeftOut(long id, BigDecimal tareBefore) {
        if (stock.count(id, tareBefore).following() > 0) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
    }

    /** Saves; a race that only the database's unique constraint catches gets the code of the check before it. */
    private ContainerType saveAndFlush(ContainerType type) {
        return UniqueViolations.translate(() -> containerTypes.saveAndFlush(type),
                UnitConstraints.CONTAINER_TYPE_NAME, ContainerTypeService::nameNotUnique);
    }

    private static ConflictException nameNotUnique() {
        return ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
    }

    private ContainerType find(long id) {
        return containerTypes.findById(id).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private ContainerTypeView view(ContainerType type) {
        return ContainerTypeView.of(type, usages.count(RecordKind.CONTAINER_TYPE, type.getId()).total());
    }
}
