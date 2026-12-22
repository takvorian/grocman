package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.StoreDraft;
import de.tiktak.grocman.masterdata.domain.StoreView;
import org.springframework.stereotype.Component;

/** Maps store requests and views. */
@Component
public class StoreMapper {

    public StoreResponse toResponse(StoreView view) {
        return new StoreResponse(view.id(), view.version(), view.name(), view.description(), view.logoFileId(),
                view.color(), view.receiptText(), view.sortOrder(), view.active(),
                new StoreUsageResponse(view.uses().of(RecordUse.STORE_PRODUCTS), view.uses().total()));
    }

    public StoreDraft toDraft(StoreCreateRequest request) {
        return new StoreDraft(request.name(), request.description(), request.color(), request.receiptText(),
                request.active());
    }

    public StoreDraft toDraft(StoreUpdateRequest request) {
        return new StoreDraft(request.name(), request.description(), request.color(), request.receiptText(),
                request.active());
    }
}
