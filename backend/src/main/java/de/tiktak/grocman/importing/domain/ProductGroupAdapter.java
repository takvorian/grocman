package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.ProductGroupDraft;
import de.tiktak.grocman.masterdata.domain.ProductGroupService;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/** FM-IMP-3, {@code product_groups}: Grocy has no order; new ones are added at the end, in alphabetical order. */
@Component
class ProductGroupAdapter implements NamedRecordAdapter<ProductGroupDraft> {

    private final ProductGroupService groups;

    ProductGroupAdapter(ProductGroupService groups) {
        this.groups = groups;
    }

    @Override
    public ImportEntity entity() {
        return ImportEntity.PRODUCT_GROUP;
    }

    @Override
    public List<StoredRecord<ProductGroupDraft>> stored() {
        return MasterRecords.all(page -> groups.list(null, null, page)).stream()
                .map(view -> new StoredRecord<>(view.id(), view.version(), view.name(),
                        new ProductGroupDraft(view.name(), view.description(), view.active())))
                .toList();
    }

    @Override
    public ProductGroupDraft merged(ProductGroupDraft current, GrocyRecord record, StageContext context) {
        return new ProductGroupDraft(record.name(),
                record.description() == null ? current.description() : record.description(),
                record.activeOr(current.active()));
    }

    @Override
    public ProductGroupDraft created(GrocyRecord record, StageContext context) {
        return new ProductGroupDraft(record.name(), record.description(), record.active());
    }

    @Override
    public Comparator<GrocyRecord> creationOrder() {
        return Comparator.comparing(GrocyRecord::key);
    }

    @Override
    public boolean isActive(ProductGroupDraft draft) {
        return draft.active();
    }

    @Override
    public long create(ProductGroupDraft draft) {
        return groups.create(draft).id();
    }

    @Override
    public void update(StoredRecord<ProductGroupDraft> stored, ProductGroupDraft draft) {
        groups.update(stored.id(), stored.version(), draft);
    }
}
