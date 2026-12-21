package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.StateDraft;
import de.tiktak.grocman.masterdata.domain.StateView;
import de.tiktak.grocman.masterdata.domain.UseCounts;
import org.springframework.stereotype.Component;

/** Maps state requests and views. */
@Component
public class StateMapper {

    public StateResponse toResponse(StateView view) {
        return new StateResponse(view.id(), view.version(), view.name(), view.color(), view.active(),
                toResponse(view.uses()));
    }

    public StateDraft toDraft(StateCreateRequest request) {
        return new StateDraft(request.name(), request.color(), request.active());
    }

    public StateDraft toDraft(StateUpdateRequest request) {
        return new StateDraft(request.name(), request.color(), request.active());
    }

    private static StateUsageResponse toResponse(UseCounts uses) {
        return new StateUsageResponse(uses.of(RecordUse.STATE_STOCK_ENTRIES), uses.of(RecordUse.STATE_ACTIONS),
                uses.of(RecordUse.STATE_TRANSITIONS), uses.total());
    }
}
