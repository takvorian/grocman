package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.masterdata.domain.ProductGroupDraft;
import de.tiktak.grocman.masterdata.domain.ProductGroupOrderView;
import de.tiktak.grocman.masterdata.domain.ProductGroupView;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.RecordVersion;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps product group requests and views. */
@Component
public class ProductGroupMapper {

    public ProductGroupResponse toResponse(ProductGroupView view) {
        return new ProductGroupResponse(view.id(), view.version(), view.name(), view.description(),
                view.sortOrder(), view.active(), new ProductGroupUsageResponse(
                        view.uses().of(RecordUse.PRODUCT_GROUP_PRODUCTS), view.uses().total()));
    }

    public ProductGroupOrderResponse toResponse(ProductGroupOrderView view) {
        RecordRef store = view.store();
        return new ProductGroupOrderResponse(store == null ? null : new Ref(store.id(), store.name()), view.own(),
                view.groups().stream().map(position -> new ProductGroupPositionResponse(position.position(),
                        position.version(), toResponse(position.group()))).toList());
    }

    public ProductGroupDraft toDraft(ProductGroupCreateRequest request) {
        return new ProductGroupDraft(request.name(), request.description(), request.active());
    }

    public ProductGroupDraft toDraft(ProductGroupUpdateRequest request) {
        return new ProductGroupDraft(request.name(), request.description(), request.active());
    }

    public List<RecordVersion> toOrder(ProductGroupOrderRequest request) {
        return request.productGroups().stream().map(entry -> new RecordVersion(entry.id(), entry.version())).toList();
    }
}
