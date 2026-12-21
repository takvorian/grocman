package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.persistence.RecordFilters;
import de.tiktak.grocman.masterdata.persistence.StateRepository;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** States of stock entries, freely maintainable (FM-ST-1, W09.1). */
@Service
public class StateService {

    /** Properties the list can be sorted by. */
    public static final Set<String> SORTABLE_FIELDS = Set.of("id", "name", "active");
    private static final String NAME_CONSTRAINT = "uk_state_normalized_name";

    private final StateRepository states;
    private final RecordUses uses;

    StateService(StateRepository states, RecordUses uses) {
        this.states = states;
        this.uses = uses;
    }

    /**
     * One page of states.
     *
     * @param text part of the name, ignoring case and accents; {@code null} for all
     * @param active only active or only inactive ones; {@code null} for all
     */
    @Transactional(readOnly = true)
    public Page<StateView> list(@Nullable String text, @Nullable Boolean active, Pageable pageable) {
        Page<State> page = states.findAll(RecordFilters.matching(text, active, Map.of()), pageable);
        Map<Long, UseCounts> counts = uses.count(RecordKind.STATE, page.map(State::getId).getContent());
        return page.map(state -> StateView.of(state, counts.get(state.getId())));
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the state does not exist */
    @Transactional(readOnly = true)
    public StateView get(long id) {
        return view(NamedRecords.find(states, id));
    }

    /**
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for an invalid name
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code NAME_NOT_UNIQUE}
     */
    @Transactional
    public StateView create(StateDraft draft) {
        NamedRecords.requireValidUniqueName(states, draft.name(), null);
        return view(NamedRecords.saveAndFlush(states, new State(draft), NAME_CONSTRAINT));
    }

    /**
     * Replaces name, colour and active flag (W09.1).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the state does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION},
     *     {@code NAME_NOT_UNIQUE}
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for an invalid name
     */
    @Transactional
    public StateView update(long id, long version, StateDraft draft) {
        State state = NamedRecords.find(states, id);
        OptimisticLocking.verify(version, state);
        NamedRecords.requireValidUniqueName(states, draft.name(), id);
        state.apply(draft);
        return view(NamedRecords.saveAndFlush(states, state, NAME_CONSTRAINT));
    }

    /**
     * Deletes a state that nothing uses: no stock entry, action or transition (FM-ST-1).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the state does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}, or
     *     {@code STATE_IN_USE}: deactivate it instead
     */
    @Transactional
    public void delete(long id, long version) {
        State state = NamedRecords.find(states, id);
        OptimisticLocking.verify(version, state);
        NamedRecords.requireUnused(uses.count(RecordKind.STATE, id), ErrorCodes.STATE_IN_USE);
        NamedRecords.deleteAndFlush(states, state, ErrorCodes.STATE_IN_USE);
    }

    private StateView view(State state) {
        return StateView.of(state, uses.count(RecordKind.STATE, state.getId()));
    }
}
