package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.UnitDraft;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.masterdata.domain.UnitView;
import org.springframework.stereotype.Component;

/** Maps unit requests and views. */
@Component
public class UnitMapper {

    public UnitResponse toResponse(UnitView view) {
        return new UnitResponse(view.id(), view.version(), view.name(), view.namePlural(), view.abbreviation(),
                view.kind(), view.decimals(), view.description(), view.active(), view.usageCount());
    }

    public UnitRef toRef(UnitSummary unit) {
        return new UnitRef(unit.id(), unit.name(), unit.namePlural(), unit.abbreviation(), unit.decimals(),
                unit.kind());
    }

    public UnitDraft toDraft(UnitCreateRequest request) {
        return new UnitDraft(request.name(), request.namePlural(), request.abbreviation(), request.kind(),
                request.decimals(), request.description(), request.active());
    }

    public UnitDraft toDraft(UnitUpdateRequest request) {
        return new UnitDraft(request.name(), request.namePlural(), request.abbreviation(), request.kind(),
                request.decimals(), request.description(), request.active());
    }
}
