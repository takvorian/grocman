package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.LocationView;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.UseCounts;
import org.springframework.stereotype.Component;

/** Maps location requests and views. */
@Component
public class LocationMapper {

    public LocationResponse toResponse(LocationView view) {
        return new LocationResponse(view.id(), view.version(), view.name(), view.description(), view.type(),
                view.sortOrder(), view.active(), toResponse(view.uses()));
    }

    public LocationDraft toDraft(LocationCreateRequest request) {
        return new LocationDraft(request.name(), request.description(), request.type(), request.active());
    }

    public LocationDraft toDraft(LocationUpdateRequest request) {
        return new LocationDraft(request.name(), request.description(), request.type(), request.active());
    }

    private static LocationUsageResponse toResponse(UseCounts uses) {
        return new LocationUsageResponse(uses.of(RecordUse.LOCATION_STOCK_ENTRIES),
                uses.of(RecordUse.LOCATION_DEFAULT_FOR_PRODUCTS), uses.of(RecordUse.LOCATION_CONSUME_FOR_PRODUCTS),
                uses.total());
    }
}
