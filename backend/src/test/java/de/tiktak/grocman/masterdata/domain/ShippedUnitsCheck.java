package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.masterdata.persistence.ShippedDataRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Checks of the shipped units shared by {@code ShippedUnitsIT} and {@code UnitsFirstStartIT}; call in a transaction. */
final class ShippedUnitsCheck {

    private ShippedUnitsCheck() {
    }

    /** Every shipped unit and global conversion exists once, named in English, and the marker is set (FM-U-7). */
    static void assertComplete(UnitRepository units, UnitConversionRepository conversions,
            ShippedDataRepository shippedData, MessageResolver messages) {
        Map<ShippedUnit, Unit> shipped = shipped(units);
        assertThat(shipped).hasSize(ShippedUnit.values().length);
        shipped.forEach((code, unit) -> {
            assertThat(unit.getName()).isEqualTo(messages.resolve(code.nameKey(), Locale.ENGLISH));
            assertThat(unit.getNamePlural()).isEqualTo(messages.resolve(code.pluralKey(), Locale.ENGLISH));
            assertThat(unit.getAbbreviation()).isEqualTo(messages.resolve(code.abbreviationKey(), Locale.ENGLISH));
            assertThat(unit.getKind()).isEqualTo(code.kind());
            assertThat(unit.getDecimals()).isEqualTo(code.decimals());
            assertThat(unit.isActive()).isTrue();
            assertThat(unit.getDescription()).isEmpty();
            assertThat(unit.getCreatedBy()).as("created by the system").isNull();
        });
        Set<Long> shippedIds = shipped.values().stream().map(Unit::getId).collect(Collectors.toSet());
        List<UnitConversion> globalConversions = conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.GLOBAL,
                UnitConversion.GLOBAL_OWNER).stream()
                .filter(conversion -> shippedIds.contains(conversion.getFromUnit().getId())).toList();
        assertThat(globalConversions).hasSize(ShippedConversion.values().length);
        for (ShippedConversion conversion : ShippedConversion.values()) {
            assertThat(globalConversions).anySatisfy(stored -> {
                assertThat(stored.getFromUnit().getId()).isEqualTo(shipped.get(conversion.from()).getId());
                assertThat(stored.getToUnit().getId()).isEqualTo(shipped.get(conversion.to()).getId());
                assertThat(stored.getFactor()).isEqualByComparingTo(conversion.factor());
                assertThat(stored.getNote()).isEmpty();
            });
        }
        assertThat(shippedData.existsByDataSet(ShippedDataSet.UNITS)).isTrue();
    }

    /** The shipped units by their code. */
    static Map<ShippedUnit, Unit> shipped(UnitRepository units) {
        return units.findAll().stream().filter(unit -> unit.getShippedUnit().isPresent())
                .collect(Collectors.toMap(unit -> unit.getShippedUnit().orElseThrow(), Function.identity()));
    }
}
