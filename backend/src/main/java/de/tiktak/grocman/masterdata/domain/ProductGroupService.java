package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.persistence.ProductGroupRepository;
import de.tiktak.grocman.masterdata.persistence.RecordFilters;
import de.tiktak.grocman.masterdata.persistence.StoreProductGroupOrderRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Product groups (FM-L-3, W10.2). Their order, default and per store, is kept by {@link ProductGroupOrderService}. */
@Service
public class ProductGroupService {

    /** Properties the list can be sorted by. */
    public static final Set<String> SORTABLE_FIELDS = Set.of("id", "name", "sortOrder", "active");
    private static final String NAME_CONSTRAINT = "uk_product_group_normalized_name";

    private final ProductGroupRepository groups;
    private final StoreProductGroupOrderRepository groupOrders;
    private final StoreRepository stores;
    private final RecordUses uses;

    ProductGroupService(ProductGroupRepository groups, StoreProductGroupOrderRepository groupOrders,
            StoreRepository stores, RecordUses uses) {
        this.groups = groups;
        this.groupOrders = groupOrders;
        this.stores = stores;
        this.uses = uses;
    }

    /**
     * One page of product groups.
     *
     * @param text part of the name, ignoring case and accents; {@code null} for all
     * @param active only active or only inactive ones; {@code null} for all
     */
    @Transactional(readOnly = true)
    public Page<ProductGroupView> list(@Nullable String text, @Nullable Boolean active, Pageable pageable) {
        Page<ProductGroup> page = groups.findAll(RecordFilters.matching(text, active, Map.of()), pageable);
        Map<Long, UseCounts> counts = uses.count(RecordKind.PRODUCT_GROUP, page.map(ProductGroup::getId).getContent());
        return page.map(group -> ProductGroupView.of(group, counts.get(group.getId())));
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product group does not exist */
    @Transactional(readOnly = true)
    public ProductGroupView get(long id) {
        return view(NamedRecords.find(groups, id));
    }

    /**
     * Adds a product group at the end of the default order. Stores with an own order show it after the groups they
     * placed, in default order ({@link ProductGroupOrderService}).
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for an invalid name
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code NAME_NOT_UNIQUE}
     */
    @Transactional
    public ProductGroupView create(ProductGroupDraft draft) {
        NamedRecords.requireValidUniqueName(groups, draft.name(), null);
        ProductGroup group = new ProductGroup(draft, groups.maxSortOrder() + 1);
        return view(NamedRecords.saveAndFlush(groups, group, NAME_CONSTRAINT));
    }

    /**
     * Renames, describes, activates or deactivates a product group (W10.2). A deactivated group keeps its positions.
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product group does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION},
     *     {@code NAME_NOT_UNIQUE}
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for an invalid name
     */
    @Transactional
    public ProductGroupView update(long id, long version, ProductGroupDraft draft) {
        ProductGroup group = NamedRecords.find(groups, id);
        OptimisticLocking.verify(version, group);
        NamedRecords.requireValidUniqueName(groups, draft.name(), id);
        group.apply(draft);
        return view(NamedRecords.saveAndFlush(groups, group, NAME_CONSTRAINT));
    }

    /**
     * Deletes a product group that no product uses, with its positions in the stores' own orders, in one transaction.
     * Like every change of a store's order, it first locks the stores whose order it changes (in the order of their
     * ids), so that all such transactions lock in one order: store rows, then order rows, then the group. The rows
     * are loaded only under the locks, and {@code READ_COMMITTED} makes that read see what a transaction it waited for
     * has committed (MariaDB would otherwise read from the snapshot taken before the wait).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product group does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION} (also when
     *     a store placed the group for the first time meanwhile), or {@code PRODUCT_GROUP_IN_USE}: deactivate it
     *     instead
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long id, long version) {
        ProductGroup group = NamedRecords.find(groups, id);
        OptimisticLocking.verify(version, group);
        NamedRecords.requireUnused(uses.count(RecordKind.PRODUCT_GROUP, id), ErrorCodes.PRODUCT_GROUP_IN_USE);
        List<Long> storeIds = groupOrders.findStoreIdsByProductGroupId(id);
        if (!storeIds.isEmpty()) {
            stores.findLockedByIdIn(storeIds);
        }
        groupOrders.deleteAll(groupOrders.findByProductGroupId(id));
        NamedRecords.deleteAndFlush(groups, group, ErrorCodes.PRODUCT_GROUP_IN_USE);
    }

    private ProductGroupView view(ProductGroup group) {
        return ProductGroupView.of(group, uses.count(RecordKind.PRODUCT_GROUP, group.getId()));
    }
}
