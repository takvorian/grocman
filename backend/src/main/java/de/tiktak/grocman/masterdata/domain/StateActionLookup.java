package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.ProductTransitionRepository;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Which actions other modules may offer for stock (FM-ST-3), for many products with one query. */
@Service
public class StateActionLookup {

    private final ProductTransitionRepository transitions;

    StateActionLookup(ProductTransitionRepository transitions) {
        this.transitions = transitions;
    }

    /** The active actions of the products in the order of their names, whatever state they start from. */
    @Transactional(readOnly = true)
    public List<StateAction> find(Collection<Long> productIds) {
        return productIds.isEmpty() ? List.of() : transitions.findActiveActions(productIds);
    }
}
