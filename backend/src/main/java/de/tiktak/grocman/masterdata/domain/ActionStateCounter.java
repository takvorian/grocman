package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.ActionRepository;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** {@link RecordUse#STATE_ACTIONS}: a state proposed by an action is in use (FM-ST-1). */
@Component
class ActionStateCounter implements RecordUseCounter {

    private final ActionRepository actions;

    ActionStateCounter(ActionRepository actions) {
        this.actions = actions;
    }

    @Override
    public RecordUse use() {
        return RecordUse.STATE_ACTIONS;
    }

    @Override
    public Map<Long, Long> countUses(Collection<Long> ids) {
        return actions.countByDefaultStates(ids).stream().collect(Collectors.toMap(UsageCount::id, UsageCount::count));
    }
}
