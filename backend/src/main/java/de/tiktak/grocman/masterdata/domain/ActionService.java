package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ActionRepository;
import de.tiktak.grocman.masterdata.persistence.RecordFilters;
import de.tiktak.grocman.masterdata.persistence.StateRepository;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Actions that change the state of stock, freely maintainable (FM-ST-1, W09.1). */
@Service
public class ActionService {

    /** Field of the proposed state, as named in the requests. */
    public static final String DEFAULT_STATE_FIELD = "defaultStateId";
    /** Properties the list can be sorted by. */
    public static final Set<String> SORTABLE_FIELDS = Set.of("id", "name", "icon", "active");
    private static final String NAME_CONSTRAINT = "uk_action_normalized_name";

    private final ActionRepository actions;
    private final StateRepository states;
    private final RecordUses uses;

    ActionService(ActionRepository actions, StateRepository states, RecordUses uses) {
        this.actions = actions;
        this.states = states;
        this.uses = uses;
    }

    /**
     * One page of actions.
     *
     * @param text part of the name, ignoring case and accents; {@code null} for all
     * @param active only active or only inactive ones; {@code null} for all
     */
    @Transactional(readOnly = true)
    public Page<ActionView> list(@Nullable String text, @Nullable Boolean active, Pageable pageable) {
        Page<Action> page = actions.findAll(RecordFilters.matching(text, active, Map.of()), pageable);
        Map<Long, UseCounts> counts = uses.count(RecordKind.ACTION, page.map(Action::getId).getContent());
        return page.map(action -> ActionView.of(action, counts.get(action.getId())));
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the action does not exist */
    @Transactional(readOnly = true)
    public ActionView get(long id) {
        return view(NamedRecords.find(actions, id));
    }

    /**
     * @throws ValidationException 400 for an invalid name, {@code UNKNOWN_ID} or {@code REFERENCE_INACTIVE} on
     *     {@code defaultStateId}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code NAME_NOT_UNIQUE}
     */
    @Transactional
    public ActionView create(ActionDraft draft) {
        NamedRecords.requireValidUniqueName(actions, draft.name(), null);
        State state = defaultState(draft.defaultStateId(), null);
        Action action = new Action(draft.name(), draft.icon(), state, draft.active());
        return view(NamedRecords.saveAndFlush(actions, action, NAME_CONSTRAINT));
    }

    /**
     * Replaces name, symbol, proposed state and active flag (W09.1). The proposed state may stay an inactive one, but
     * an inactive state cannot newly be chosen.
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the action does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION},
     *     {@code NAME_NOT_UNIQUE}
     * @throws ValidationException 400 as for {@link #create}
     */
    @Transactional
    public ActionView update(long id, long version, ActionDraft draft) {
        Action action = NamedRecords.find(actions, id);
        OptimisticLocking.verify(version, action);
        NamedRecords.requireValidUniqueName(actions, draft.name(), id);
        State state = defaultState(draft.defaultStateId(), action.getDefaultState());
        action.apply(draft.name(), draft.icon(), state, draft.active());
        return view(NamedRecords.saveAndFlush(actions, action, NAME_CONSTRAINT));
    }

    /**
     * Deletes an action that no transition uses (FM-ST-1).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the action does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}, or
     *     {@code ACTION_IN_USE}: deactivate it instead
     */
    @Transactional
    public void delete(long id, long version) {
        Action action = NamedRecords.find(actions, id);
        OptimisticLocking.verify(version, action);
        NamedRecords.requireUnused(uses.count(RecordKind.ACTION, id), ErrorCodes.ACTION_IN_USE);
        NamedRecords.deleteAndFlush(actions, action, ErrorCodes.ACTION_IN_USE);
    }

    /** The proposed state: it must exist and, unless it is the current one, be active. */
    private @Nullable State defaultState(@Nullable Long stateId, @Nullable State current) {
        if (stateId == null) {
            return null;
        }
        State state = states.findById(stateId).orElseThrow(() -> invalidState(ErrorCodes.FIELD_UNKNOWN_ID));
        if (!state.isActive() && !Objects.equals(state, current)) {
            throw invalidState(ErrorCodes.FIELD_REFERENCE_INACTIVE);
        }
        return state;
    }

    private static ValidationException invalidState(String code) {
        return new ValidationException(new FieldViolation(DEFAULT_STATE_FIELD, code));
    }

    private ActionView view(Action action) {
        return ActionView.of(action, uses.count(RecordKind.ACTION, action.getId()));
    }
}
