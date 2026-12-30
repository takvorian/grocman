package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.ConversionOutcome;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.UnitConverter;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** FM-CT-2: GrocMan has the tare of a product in grams, Grocy in the product's stock unit. */
final class TareWeights {

    private final ProductConversions conversions;
    private final @Nullable Long gramId;
    private final StageContext context;

    /** @param gramId the shipped gram, whatever it is called now; {@code null} when the user deleted it */
    TareWeights(ProductConversions conversions, @Nullable Long gramId, StageContext context) {
        this.conversions = conversions;
        this.gramId = gramId;
        this.context = context;
    }

    /** Whether a product with this stock unit needs no conversion. */
    boolean isStockUnit(long unitId) {
        return gramId != null && gramId == unitId;
    }

    /**
     * The tare in grams, rounded once like every converted amount.
     *
     * @param sent 0 or above, in the stock unit
     * @param parentId the product's parent after the import, whose conversions count too
     * @return {@code null} when it cannot be converted; the report says why
     */
    @Nullable BigDecimal inGrams(BigDecimal sent, ProductTarget target, long stockUnitId, @Nullable Long parentId) {
        if (sent.signum() == 0) {
            return sent.setScale(UnitConverter.AMOUNT_SCALE);
        }
        if (gramId == null) {
            return none(ImportMessageCode.TARE_WITHOUT_GRAM, sent, target, stockUnitId);
        }
        return switch (conversions.converted(new ConversionQuery(sent, stockUnitId, gramId), target, parentId)) {
            case ConversionOutcome.Converted converted -> converted.amount();
            case ConversionOutcome.NoPath _ -> none(ImportMessageCode.TARE_WITHOUT_WAY, sent, target, stockUnitId);
            case ConversionOutcome.OutOfRange _ ->
                    none(ImportMessageCode.TARE_OUT_OF_RANGE, sent, target, stockUnitId);
        };
    }

    private @Nullable BigDecimal none(ImportMessageCode code, BigDecimal sent, ProductTarget target,
            long stockUnitId) {
        context.report().say(target.ref(), code, ImportArgument.number(sent),
                ImportArgument.text(context.handover().basics().units().nameOf(stockUnitId)));
        return null;
    }
}
