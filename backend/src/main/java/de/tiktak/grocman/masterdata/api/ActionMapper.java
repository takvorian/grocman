package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.masterdata.domain.ActionDraft;
import de.tiktak.grocman.masterdata.domain.ActionView;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import org.springframework.stereotype.Component;

/** Maps action requests and views. */
@Component
public class ActionMapper {

    public ActionResponse toResponse(ActionView view) {
        RecordRef state = view.defaultState();
        return new ActionResponse(view.id(), view.version(), view.name(), view.icon(),
                state == null ? null : new Ref(state.id(), state.name()), view.active(),
                new ActionUsageResponse(view.uses().of(RecordUse.ACTION_TRANSITIONS), view.uses().total()));
    }

    public ActionDraft toDraft(ActionCreateRequest request) {
        return new ActionDraft(request.name(), request.icon(), request.defaultStateId(), request.active());
    }

    public ActionDraft toDraft(ActionUpdateRequest request) {
        return new ActionDraft(request.name(), request.icon(), request.defaultStateId(), request.active());
    }
}
