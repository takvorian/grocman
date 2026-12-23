package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.ContainerTypeRepository;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Container types use the unit of their capacity: such a unit cannot be deleted. */
@Component
class ContainerTypeUnitUsage implements RecordUseCounter {

    private final ContainerTypeRepository containerTypes;

    ContainerTypeUnitUsage(ContainerTypeRepository containerTypes) {
        this.containerTypes = containerTypes;
    }

    @Override
    public RecordUse use() {
        return RecordUse.UNIT_CONTAINER_TYPES;
    }

    @Override
    public Map<Long, Long> countUses(Collection<Long> unitIds) {
        return containerTypes.countByCapacityUnit(unitIds).stream()
                .collect(Collectors.toMap(UsageCount::id, UsageCount::count));
    }
}
