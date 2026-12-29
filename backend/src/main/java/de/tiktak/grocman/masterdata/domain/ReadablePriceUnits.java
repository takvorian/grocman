package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * In which unit prices can be read (W04.2, D46): 0.0028 per gram tells nothing, 2.80 per kilogram does. The price tab
 * of the web ({@code web/src/features/products/priceUnit.ts}) follows the same rule, or two figures of one product
 * would stand in different units: change both together.
 */
@Component
class ReadablePriceUnits {

    /** Below this the four decimals of a price hold fewer than three digits that count. */
    private static final BigDecimal SMALLEST_TELLING_PRICE = new BigDecimal("0.10");
    private static final BigDecimal LARGER_BY = BigDecimal.valueOf(1000);
    /** The kinds of units in which packages of every size compare. */
    private static final Set<UnitKind> MEASURES = Set.of(UnitKind.WEIGHT, UnitKind.VOLUME);

    private final UnitConversionRepository conversions;

    ReadablePriceUnits(UnitConversionRepository conversions) {
        this.conversions = conversions;
    }

    /**
     * The unit 1,000 times as large, when a price of the history, counted or excluded, is too small to be told from
     * others in its own: an active measure of the same kind that a global conversion makes exactly that large;
     * the first by name when there are several, as in the list of units the web chooses from.
     *
     * @return empty when the prices can be read as they are, or there is no such unit
     */
    Optional<Unit> largerFor(PriceHistory history) {
        if (!MEASURES.contains(history.unit().kind())
                || history.entries().stream().noneMatch(entry -> isTooSmall(entry.price()))) {
            return Optional.empty();
        }
        return globalConversions().stream().flatMap(conversion -> thousandfold(conversion, history.unit()).stream())
                .filter(unit -> unit.isActive() && unit.getKind() == history.unit().kind())
                .min(Comparator.comparing(Unit::getNormalizedName));
    }

    /** A price of 0 is the same in every unit. */
    private static boolean isTooSmall(@Nullable BigDecimal price) {
        return price != null && price.signum() > 0 && price.compareTo(SMALLEST_TELLING_PRICE) < 0;
    }

    private List<UnitConversion> globalConversions() {
        return conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.GLOBAL, UnitConversion.GLOBAL_OWNER);
    }

    /** The other unit of the conversion when 1 of it is 1,000 of {@code unit}. */
    private static Optional<Unit> thousandfold(UnitConversion conversion, UnitSummary unit) {
        BigDecimal factor = conversion.getFactor();
        if (conversion.getToUnit().getId() == unit.id() && factor.compareTo(LARGER_BY) == 0) {
            return Optional.of(conversion.getFromUnit());
        }
        return conversion.getFromUnit().getId() == unit.id()
                && factor.multiply(LARGER_BY).compareTo(BigDecimal.ONE) == 0
                ? Optional.of(conversion.getToUnit()) : Optional.empty();
    }
}
