package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.ContainerTareUse;
import de.tiktak.grocman.masterdata.domain.ContainerTypeDraft;
import de.tiktak.grocman.masterdata.domain.ContainerTypeVersion;
import de.tiktak.grocman.masterdata.domain.ContainerTypeView;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps container type requests and views. */
@Component
public class ContainerTypeMapper {

    private final UnitMapper units;

    public ContainerTypeMapper(UnitMapper units) {
        this.units = units;
    }

    public ContainerTypeResponse toResponse(ContainerTypeView view) {
        return new ContainerTypeResponse(view.id(), view.version(), view.name(), view.tareWeight(),
                view.capacityAmount(), view.capacityUnit() == null ? null : units.toRef(view.capacityUnit()),
                view.note(), view.sortOrder(), view.active(), view.usageCount());
    }

    public ContainerTareUseResponse toResponse(ContainerTareUse use) {
        return new ContainerTareUseResponse(use.following(), use.ownTare());
    }

    public ContainerTypeDraft toDraft(ContainerTypeCreateRequest request) {
        return new ContainerTypeDraft(request.name(), request.tareWeight(), request.capacityAmount(),
                request.capacityUnitId(), request.note(), request.active());
    }

    public ContainerTypeDraft toDraft(ContainerTypeUpdateRequest request) {
        return new ContainerTypeDraft(request.name(), request.tareWeight(), request.capacityAmount(),
                request.capacityUnitId(), request.note(), request.active());
    }

    public List<ContainerTypeVersion> toOrder(ContainerTypeOrderRequest request) {
        return request.containerTypes().stream()
                .map(entry -> new ContainerTypeVersion(entry.id(), entry.version())).toList();
    }
}
