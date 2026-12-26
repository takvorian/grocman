package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Conversions use both of their units (W07.4): a unit with a conversion of any scope cannot be deleted. */
@Component
class ConversionUnitUsage implements RecordUseCounter {

    private final UnitConversionRepository conversions;

    ConversionUnitUsage(UnitConversionRepository conversions) {
        this.conversions = conversions;
    }

    @Override
    public RecordUse use() {
        return RecordUse.UNIT_CONVERSIONS;
    }

    @Override
    public Map<Long, Long> countUses(Collection<Long> unitIds) {
        Map<Long, Long> uses = new HashMap<>();
        conversions.countByLowUnit(unitIds).forEach(count -> uses.merge(count.id(), count.count(), Long::sum));
        conversions.countByHighUnit(unitIds).forEach(count -> uses.merge(count.id(), count.count(), Long::sum));
        return uses;
    }
}
