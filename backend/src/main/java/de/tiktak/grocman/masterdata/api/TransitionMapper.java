package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.masterdata.domain.TransitionDraft;
import de.tiktak.grocman.masterdata.domain.TransitionView;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps requests and views of state transitions. */
@Component
public class TransitionMapper {

    public TransitionResponse toResponse(TransitionView view) {
        TransitionView.ActionRef action = view.action();
        TransitionView.StateRef from = view.fromState();
        TransitionView.LocationRef location = view.targetLocation();
        return new TransitionResponse(view.id(), view.version(), new Ref(view.product().id(), view.product().name()),
                new TransitionResponse.ActionRef(action.id(), action.name(), action.icon(), action.active()),
                from == null ? null : toResponse(from), toResponse(view.toState()), view.dueMode(), view.dueDays(),
                location == null ? null : new TransitionResponse.TargetLocationRef(location.id(),
                        location.name(), location.active()), view.yieldFactor());
    }

    public TransitionCopyResponse toResponse(List<TransitionView> copies) {
        return new TransitionCopyResponse(copies.stream().map(this::toResponse).toList());
    }

    public TransitionDraft toDraft(TransitionCreateRequest request) {
        BigDecimal factor = request.yieldFactor();
        return new TransitionDraft(request.actionId(), request.fromStateId(), request.toStateId(), request.dueMode(),
                request.dueDays(), request.targetLocationId(), factor == null ? BigDecimal.ONE : factor);
    }

    public TransitionDraft toDraft(TransitionUpdateRequest request) {
        return new TransitionDraft(request.actionId(), request.fromStateId(), request.toStateId(), request.dueMode(),
                request.dueDays(), request.targetLocationId(), request.yieldFactor());
    }

    private static TransitionResponse.StateRef toResponse(TransitionView.StateRef state) {
        return new TransitionResponse.StateRef(state.id(), state.name(), state.color(), state.active());
    }
}
