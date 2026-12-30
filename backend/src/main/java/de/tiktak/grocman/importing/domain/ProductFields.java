package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.NutritionDraft;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import de.tiktak.grocman.masterdata.domain.ProductAmounts;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code products}: what Grocy says about a product, laid over what GrocMan has or gives a new one. What
 * Grocy does not know stays: kind, label text, tags, container type, chilling, nutrition values other than the energy.
 */
final class ProductFields {

    private static final int AMOUNT_SCALE = 4;
    private static final int AMOUNT_INTEGER_DIGITS = 11;
    /** Grocy calculates with floating-point numbers: 0.30000000000000004 is 0.3 (FM-IMP-3). */
    private static final BigDecimal FLOATING_POINT_NOISE = new BigDecimal("0.000000001");
    private static final BigDecimal NEVER = BigDecimal.ONE.negate();
    private static final BigDecimal USE_BY = BigDecimal.TWO;
    private static final BigDecimal ONE_STOCK_UNIT = BigDecimal.ONE.setScale(AMOUNT_SCALE);
    private static final String DUE_DAYS = "default_best_before_days";

    private final ImportedBasics basics;
    private final StageReport report;
    private final ProductDraft newProduct;
    private final boolean energyInKilojoules;
    private final DatedStock dated;

    /** @param newProduct what a new product gets when nothing is said */
    ProductFields(ImportedBasics basics, StageReport report, ProductDraft newProduct, boolean energyInKilojoules,
            DatedStock dated) {
        this.basics = basics;
        this.report = report;
        this.newProduct = newProduct;
        this.energyInKilojoules = energyInKilojoules;
        this.dated = dated;
    }

    /**
     * The product as it is after the import. Nothing in it refers to a product the import only creates.
     *
     * @param stockUnitId what its stock unit is in GrocMan
     */
    ProductDraft draft(ProductTarget target, long stockUnitId, ProductParents.@Nullable Parent parent) {
        GrocyRecord record = target.record();
        ProductDraft base = target.current() == null ? newProduct : target.current();
        return new ProductDraft(target.name(),
                record.description() == null ? base.description() : record.description(), base.kind(),
                base.labelText(), record.active(), links(target, base.links(), stockUnitId, parent),
                behaviour(record.row(), base.behaviour()), amounts(target, base.behaviour()),
                shelfLife(target, base.shelfLife()), nutrition(target, base, stockUnitId), base.keyIds());
    }

    // --- References -------------------------------------------------------------------------------------------------

    private ProductLinks links(ProductTarget target, ProductLinks base, long stockUnitId,
            ProductParents.@Nullable Parent parent) {
        return new ProductLinks(
                reference(target, basics.groups(), "product_group_id", ProductField.GROUP, base.productGroupId()),
                parent == null ? null : Long.valueOf(parent.id()), stockUnitId,
                reference(target, basics.units(), "qu_id_purchase", ProductField.PURCHASE_UNIT,
                        base.purchaseUnitId()),
                reference(target, basics.units(), "qu_id_consume", ProductField.CONSUME_UNIT, base.consumeUnitId()),
                base.defaultContainerTypeId(),
                reference(target, basics.locations(), "location_id", ProductField.LOCATION,
                        base.defaultLocationId()),
                reference(target, basics.locations(), "default_consume_location_id", ProductField.CONSUME_LOCATION,
                        base.consumeLocationId()),
                reference(target, basics.stores(), "shopping_location_id", ProductField.STORE,
                        base.defaultStoreId()));
    }

    /** A record that is not there, or that nobody may choose any more, costs the reference and not the product. */
    private @Nullable Long reference(ProductTarget target, NamedRecordPlan<?> records, String column,
            ProductField field, @Nullable Long present) {
        long number = target.record().row().reference(column).orElse(0);
        if (number == 0) {
            return null;
        }
        RecordTarget<?> found = records.target(number);
        if (found == null) {
            report.say(target.ref(), ImportMessageCode.REFERENCE_MISSING, field.label(),
                    ImportArgument.number(number));
            return null;
        }
        if (!found.isActive() && !Objects.equals(present, found.id())) {
            report.say(target.ref(), ImportMessageCode.REFERENCE_INACTIVE, field.label(),
                    ImportArgument.text(found.name()));
            return null;
        }
        return found.id();
    }

    // --- Switches and amounts ---------------------------------------------------------------------------------------

    private static ProductBehaviour behaviour(GrocyRow row, ProductBehaviour base) {
        return new ProductBehaviour(base.stockTracked(),
                !row.flag("not_check_stock_fulfillment_for_recipes", false),
                !row.flag("should_not_be_frozen", false), countsOpenedAsMissing(row), row.flag("move_on_open", false));
    }

    static boolean countsOpenedAsMissing(GrocyRow row) {
        return row.flag("treat_opened_as_out_of_stock", false);
    }

    private ProductAmounts amounts(ProductTarget target, ProductBehaviour base) {
        GrocyRow row = target.record().row();
        BigDecimal minimum = amount(target, ProductField.MIN_STOCK, zeroIsNone(row.number("min_stock_amount")));
        if (minimum != null && !base.stockTracked()) { // FM-P-3
            report.say(target.ref(), ImportMessageCode.MIN_STOCK_NOT_TRACKED);
            minimum = null;
        }
        return new ProductAmounts(
                amount(target, ProductField.QUICK_CONSUME_AMOUNT, zeroIsNone(row.number("quick_consume_amount"))),
                minimum,
                row.flag("enable_tare_weight_handling", false)
                        ? amountOrZero(target, ProductField.TARE, row.number("tare_weight")) : null);
    }

    private static @Nullable BigDecimal zeroIsNone(@Nullable BigDecimal sent) {
        return sent == null || sent.signum() == 0 ? null : sent;
    }

    /** An amount above 0 as GrocMan stores it; {@code null} for one it cannot store. */
    private @Nullable BigDecimal amount(ProductTarget target, ProductField field, @Nullable BigDecimal sent) {
        if (sent != null && sent.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP).signum() == 0) {
            sayNotUsable(target, field, sent);
            return null;
        }
        return amountOrZero(target, field, sent);
    }

    private @Nullable BigDecimal amountOrZero(ProductTarget target, ProductField field, @Nullable BigDecimal sent) {
        if (sent == null) {
            return null;
        }
        BigDecimal rounded = sent.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        if (rounded.signum() < 0 || rounded.precision() - rounded.scale() > AMOUNT_INTEGER_DIGITS) {
            sayNotUsable(target, field, sent);
            return null;
        }
        if (rounded.subtract(sent).abs().compareTo(FLOATING_POINT_NOISE) > 0) {
            report.say(target.ref(), ImportMessageCode.AMOUNT_ROUNDED, field.label(), ImportArgument.number(sent),
                    ImportArgument.number(rounded));
        }
        return rounded;
    }

    private void sayNotUsable(ProductTarget target, ProductField field, BigDecimal sent) {
        report.say(target.ref(), ImportMessageCode.VALUE_NOT_USABLE, field.label(), ImportArgument.number(sent));
    }

    // --- Days -------------------------------------------------------------------------------------------------------

    private ShelfLife shelfLife(ProductTarget target, ShelfLife base) {
        GrocyRow row = target.record().row();
        BigDecimal due = row.number(DUE_DAYS);
        boolean never = due != null && due.compareTo(NEVER) == 0;
        DueType dueType = isEqual(row.number("due_type"), USE_BY) ? DueType.USE_BY : DueType.BEST_BEFORE;
        boolean daysAllowIt = base.chillMode() != ChillMode.DAYS_BEFORE_DUE && saysNothingElse(row);
        if (never && daysAllowIt && dated.allowsNever(target, base.neverExpires())) { // D35
            return new ShelfLife(dueType, true, null, null, null, null, base.chillMode(), base.chillDays());
        }
        if (never) {
            report.say(target.ref(), !daysAllowIt ? ImportMessageCode.NEVER_EXPIRES_NOT_POSSIBLE
                    : dated.isDatedInGrocy(target) ? ImportMessageCode.NEVER_EXPIRES_BUT_DATED
                    : ImportMessageCode.NEVER_EXPIRES_BUT_DATED_HERE);
        }
        return new ShelfLife(dueType, false, never ? null : days(target, ProductField.DUE_DAYS, DUE_DAYS),
                days(target, ProductField.DAYS_AFTER_OPEN, DUE_DAYS + "_after_open"),
                days(target, ProductField.DAYS_AFTER_FREEZING, DUE_DAYS + "_after_freezing"),
                days(target, ProductField.DAYS_AFTER_THAWING, DUE_DAYS + "_after_thawing"), base.chillMode(),
                base.chillDays());
    }

    private static boolean saysNothingElse(GrocyRow row) {
        return Stream.of("_after_open", "_after_freezing", "_after_thawing").map(part -> row.number(DUE_DAYS + part))
                .allMatch(days -> days == null || days.signum() == 0 || days.compareTo(NEVER) == 0);
    }

    private static boolean isEqual(@Nullable BigDecimal number, BigDecimal other) {
        return number != null && number.compareTo(other) == 0;
    }

    /** 0 says in Grocy that nothing is proposed. */
    private @Nullable Integer days(ProductTarget target, ProductField field, String column) {
        BigDecimal sent = target.record().row().number(column);
        if (sent == null || sent.signum() == 0) {
            return null;
        }
        if (sent.signum() < 0 || sent.stripTrailingZeros().scale() > 0
                || sent.compareTo(BigDecimal.valueOf(ShelfLife.MAX_DAYS)) > 0) {
            sayNotUsable(target, field, sent);
            return null;
        }
        return sent.intValueExact();
    }

    // --- Energy -----------------------------------------------------------------------------------------------------

    /** FM-NU-2: Grocy knows the energy of one stock unit. */
    private @Nullable NutritionDraft nutrition(ProductTarget target, ProductDraft base, long stockUnitId) {
        NutritionDraft present = base.nutrition();
        BigDecimal sent = target.record().row().number("calories");
        BigDecimal energy = amountOrZero(target, ProductField.ENERGY,
                sent != null && energyInKilojoules ? NutritionValues.exactKcalOfKj(sent) : sent);
        if (energy == null) {
            return present;
        }
        boolean onlyEnergy = present == null
                || present.values().withEnergy(null).equals(NutritionValues.UNKNOWN);
        boolean ofOldStockUnit = present != null && isOfOne(present, base.links().stockUnitId());
        if (present == null || onlyEnergy && ofOldStockUnit) {
            return new NutritionDraft(ONE_STOCK_UNIT, stockUnitId, NutritionValues.UNKNOWN.withEnergy(energy));
        }
        if (!isOfOne(present, stockUnitId)) {
            report.say(target.ref(), ImportMessageCode.NUTRITION_KEPT);
            return present;
        }
        return new NutritionDraft(present.refAmount(), stockUnitId, present.values().withEnergy(energy));
    }

    private static boolean isOfOne(NutritionDraft nutrition, @Nullable Long unitId) {
        return isEqual(nutrition.refAmount(), BigDecimal.ONE) && Objects.equals(nutrition.refUnitId(), unitId);
    }
}
