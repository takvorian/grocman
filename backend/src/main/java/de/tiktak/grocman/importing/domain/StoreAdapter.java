package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.StoreDraft;
import de.tiktak.grocman.masterdata.domain.StoreService;
import java.util.List;
import org.springframework.stereotype.Component;

/** FM-IMP-3, {@code shopping_locations}: Grocy has neither logo nor colour; new stores get the neutral one. */
@Component
class StoreAdapter implements NamedRecordAdapter<StoreDraft> {

    /** The colour the web UI proposes for a new store. */
    static final String COLOR = "#6B7280";

    private final StoreService stores;

    StoreAdapter(StoreService stores) {
        this.stores = stores;
    }

    @Override
    public ImportEntity entity() {
        return ImportEntity.STORE;
    }

    @Override
    public List<StoredRecord<StoreDraft>> stored() {
        return MasterRecords.all(page -> stores.list(null, null, page)).stream()
                .map(view -> new StoredRecord<>(view.id(), view.version(), view.name(), new StoreDraft(view.name(),
                        view.description(), view.color(), view.receiptText(), view.active())))
                .toList();
    }

    @Override
    public StoreDraft merged(StoreDraft current, GrocyRecord record, StageContext context) {
        return new StoreDraft(record.name(),
                record.description() == null ? current.description() : record.description(), current.color(),
                current.receiptText(), record.activeOr(current.active()));
    }

    @Override
    public StoreDraft created(GrocyRecord record, StageContext context) {
        return new StoreDraft(record.name(), record.description(), COLOR, null, record.active());
    }

    @Override
    public boolean isActive(StoreDraft draft) {
        return draft.active();
    }

    @Override
    public long create(StoreDraft draft) {
        return stores.create(draft).id();
    }

    @Override
    public void update(StoredRecord<StoreDraft> stored, StoreDraft draft) {
        stores.update(stored.id(), stored.version(), draft);
    }
}
