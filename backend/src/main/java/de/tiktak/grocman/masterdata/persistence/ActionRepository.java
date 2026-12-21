package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.Action;
import de.tiktak.grocman.masterdata.domain.IdCount;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ActionRepository extends NamedRecordRepository<Action> {

    /** The number of actions proposing each of the states as result. */
    @Query("select new de.tiktak.grocman.masterdata.domain.IdCount(a.defaultState.id, count(a)) from Action a "
            + "where a.defaultState.id in :stateIds group by a.defaultState.id")
    List<IdCount> countByDefaultStates(@Param("stateIds") Collection<Long> stateIds);
}
