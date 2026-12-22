package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductGroupRepository;
import de.tiktak.grocman.masterdata.persistence.StoreProductGroupOrderRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The order of the product groups (FM-L-3, W10.3): a default order ({@code product_group.sort_order}) and an own
 * order per store ({@link StoreProductGroupOrder}); a store without one uses the default.
 *
 * <ul>
 *   <li>Every order lists every product group. Deactivated groups keep their place (products in them still appear on
 *       shopping lists); a deleted group leaves every order.</li>
 *   <li>A group without a position in a store's own order (created after the order was saved) follows the placed
 *       groups, in default order among themselves, until the store's order is saved again.</li>
 *   <li>Saving sends the complete list with the version read per entry ({@link ProductGroupPosition#version()}):
 *       a concurrent save of the same order makes the later one fail with 409 instead of silently mixing both. Saves
 *       of one store's order are serialised by a lock of the store.</li>
 * </ul>
 */
@Service
public class ProductGroupOrderService {

    /** Field of the order request naming the product groups in their new order. */
    public static final String ORDER_FIELD = "productGroups";

    private final ProductGroupRepository groups;
    private final StoreRepository stores;
    private final StoreProductGroupOrderRepository groupOrders;
    private final RecordUses uses;

    ProductGroupOrderService(ProductGroupRepository groups, StoreRepository stores,
            StoreProductGroupOrderRepository groupOrders, RecordUses uses) {
        this.groups = groups;
        this.stores = stores;
        this.groupOrders = groupOrders;
        this.uses = uses;
    }

    /**
     * The order that applies: the store's own order if it has one, else the default order.
     *
     * @param storeId {@code null} for the default order
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the store does not exist
     */
    @Transactional(readOnly = true)
    public ProductGroupOrderView effectiveOrder(@Nullable Long storeId) {
        if (storeId == null) {
            return defaultOrder();
        }
        return storeOrder(NamedRecords.find(stores, storeId));
    }

    /**
     * Saves the default order, or the store's own order.
     *
     * @param storeId {@code null} for the default order
     * @param order every product group exactly once, with the version read ({@link ProductGroupPosition#version()})
     * @return the order now in force
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the store does not exist
     * @throws de.tiktak.grocman.common.error.ValidationException 400 as {@link Reordering#requireEveryOnce}, or
     *     {@code NOT_NULL} on {@code productGroups[i].version} for an entry of the default order without version
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when a version does not match: the order was saved
     *     or reset meanwhile, or when a group placed for the first time was deleted meanwhile
     */
    @Transactional
    public ProductGroupOrderView save(@Nullable Long storeId, List<RecordVersion> order) {
        if (storeId == null) {
            requireVersions(order);
            Reordering.apply(ORDER_FIELD, order, groupsById());
            groups.flush();
            return defaultOrder();
        }
        Store store = lockStore(storeId);
        Map<Long, ProductGroup> current = groupsById();
        Reordering.requireEveryOnce(ORDER_FIELD, order, current.keySet());
        Map<Long, StoreProductGroupOrder> positions = positionsOf(storeId);
        for (int index = 0; index < order.size(); index++) {
            RecordVersion entry = order.get(index);
            StoreProductGroupOrder position = positions.get(entry.id());
            if (position == null) {
                requireUnplaced(entry);
                groupOrders.save(new StoreProductGroupOrder(store, current.get(entry.id()), index + 1));
            } else {
                Reordering.verify(entry.version(), position);
                position.setSortOrder(index + 1);
            }
        }
        flushPositions();
        return storeOrder(store);
    }

    /**
     * Drops the store's own order: the default order applies again (W10.3, "reset to default"). Needs no version:
     * resetting is the explicit wish to discard the own order, whatever it holds now.
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the store does not exist
     */
    @Transactional
    public void reset(long storeId) {
        lockStore(storeId);
        groupOrders.deleteAll(groupOrders.findByStoreId(storeId));
        groupOrders.flush();
    }

    private ProductGroupOrderView defaultOrder() {
        List<ProductGroup> ordered = groups.findAllByOrderBySortOrderAscIdAsc();
        Map<Long, UseCounts> counts = counts(ordered);
        List<ProductGroupPosition> positions = new ArrayList<>();
        for (ProductGroup group : ordered) {
            positions.add(new ProductGroupPosition(ProductGroupView.of(group, counts.get(group.getId())),
                    positions.size() + 1, group.getVersion()));
        }
        return new ProductGroupOrderView(null, false, positions);
    }

    /** The groups the store placed, by their position, then the others in default order. */
    private ProductGroupOrderView storeOrder(Store store) {
        List<ProductGroup> byDefault = groups.findAllByOrderBySortOrderAscIdAsc();
        Map<Long, StoreProductGroupOrder> placed = positionsOf(store.getId());
        List<ProductGroup> ordered = new ArrayList<>(byDefault);
        // stable sort: groups without a position keep their default order behind the placed ones
        ordered.sort(Comparator.comparing((ProductGroup group) -> placed.get(group.getId()),
                Comparator.nullsLast(Comparator.comparingInt(StoreProductGroupOrder::getSortOrder))));
        Map<Long, UseCounts> counts = counts(ordered);
        List<ProductGroupPosition> positions = new ArrayList<>();
        for (ProductGroup group : ordered) {
            StoreProductGroupOrder position = placed.get(group.getId());
            positions.add(new ProductGroupPosition(ProductGroupView.of(group, counts.get(group.getId())),
                    positions.size() + 1, position == null ? null : position.getVersion()));
        }
        return new ProductGroupOrderView(RecordRef.of(store), !placed.isEmpty(), positions);
    }

    /** A group deleted since it was read is stopped by the foreign key of its new position. */
    private void flushPositions() {
        try {
            groupOrders.flush();
        } catch (DataIntegrityViolationException rejected) {
            if (NamedRecords.isOrderRowReference(rejected)) {
                throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
            }
            throw rejected;
        }
    }

    /** Every entry of the default order has a version; only a store's order may leave it out (groups not placed). */
    private static void requireVersions(List<RecordVersion> order) {
        List<FieldViolation> missing = IntStream.range(0, order.size())
                .filter(index -> order.get(index).version() == null)
                .mapToObj(index -> new FieldViolation(ORDER_FIELD + "[" + index + "].version",
                        ErrorCodes.FIELD_NOT_NULL))
                .toList();
        if (!missing.isEmpty()) {
            throw new ValidationException(missing);
        }
    }

    /** A group without a position must be sent without version; with one, someone else placed it meanwhile. */
    private static void requireUnplaced(RecordVersion entry) {
        if (entry.version() != null) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
    }

    private Map<Long, ProductGroup> groupsById() {
        return groups.findAll().stream().collect(Collectors.toMap(ProductGroup::getId, Function.identity()));
    }

    private Map<Long, StoreProductGroupOrder> positionsOf(long storeId) {
        return groupOrders.findByStoreId(storeId).stream()
                .collect(Collectors.toMap(position -> position.getProductGroup().getId(), Function.identity()));
    }

    private Map<Long, UseCounts> counts(List<ProductGroup> ordered) {
        return uses.count(RecordKind.PRODUCT_GROUP, ordered.stream().map(ProductGroup::getId).toList());
    }

    private Store lockStore(long storeId) {
        return stores.findLockedById(storeId).orElseThrow(NamedRecords::notFound);
    }
}
