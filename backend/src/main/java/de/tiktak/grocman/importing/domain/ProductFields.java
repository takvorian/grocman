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
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code products}: what Grocy says about a product, laid over what GrocMan has or gives a new one. What
 * Grocy does not know stays: kind, label text, tags, container type, chilling, nutrition values other than the energy.
 * What is empty in Grocy becomes empty; only a value that cannot be read or stored, which a message names, leaves what
 * GrocMan has.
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
    private static final String AFTER_OPEN = DUE_DAYS + "_after_open";
    private static final String AFTER_FREEZING = DUE_DAYS + "_after_freezing";
    private static final String AFTER_THAWING = DUE_DAYS + "_after_thawing";
    private static final String DUE_TYPE = "due_type";
    private static final String GROUP = "product_group_id";
    private static final String PURCHASE_UNIT = "qu_id_purchase";
    private static final String CONSUME_UNIT = "qu_id_consume";
    private static final String LOCATION = "location_id";
    private static final String CONSUME_LOCATION = "default_consume_location_id";
    private static final String STORE = "shopping_location_id";
    private static final String NOT_CHECKED = "not_check_stock_fulfillment_for_recipes";
    private static final String NOT_FREEZABLE = "should_not_be_frozen";
    private static final String OPENED_IS_MISSING = "treat_opened_as_out_of_stock";
    private static final String MOVE_ON_OPEN = "move_on_open";
    private static final String MIN_STOCK = "min_stock_amount";
    private static final String QUICK_CONSUME = "quick_consume_amount";
    private static final String HAS_TARE = "enable_tare_weight_handling";
    private static final String TARE = "tare_weight";
    private static final String CALORIES = "calories";

    /** The columns that are read as numbers. */
    private static final List<String> NUMBERS = Stream.concat(Stream.of(GrocyRecord.ACTIVE, DUE_DAYS, AFTER_OPEN,
            AFTER_FREEZING, AFTER_THAWING, DUE_TYPE, NOT_CHECKED, NOT_FREEZABLE, OPENED_IS_MISSING, MOVE_ON_OPEN,
            MIN_STOCK, QUICK_CONSUME, HAS_TARE, TARE, CALORIES),
            Arrays.stream(DroppedField.values()).map(DroppedField::column)).toList();
    /** The columns that name a row of another table. */
    private static final List<String> REFERENCES = List.of(ProductPlan.STOCK_UNIT, ProductParents.PARENT, GROUP,
            PURCHASE_UNIT, CONSUME_UNIT, LOCATION, CONSUME_LOCATION, STORE);

    private final ImportedBasics basics;
    private final StageReport report;
    private final ProductDraft newProduct;
    private final TareWeights tares;
    private final boolean energyInKilojoules;
    private final DatedStock dated;

    /** @param newProduct what a new product gets when nothing is said */
    ProductFields(ImportedBasics basics, StageReport report, ProductDraft newProduct, TareWeights tares,
            boolean energyInKilojoules, DatedStock dated) {
        this.basics = basics;
        this.report = report;
        this.newProduct = newProduct;
        this.tares = tares;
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
        record.sayUnreadable(NUMBERS, REFERENCES, report);
        ProductDraft base = target.current() == null ? newProduct : target.current();
        return new ProductDraft(target.name(), record.descriptionOr(base.description()), base.kind(), base.labelText(),
                target.isActive(), links(target, base.links(), stockUnitId, parent),
                behaviour(record.row(), base.behaviour()), amounts(target, base, stockUnitId, parent),
                shelfLife(target, base.shelfLife()), nutrition(target, base, stockUnitId), base.keyIds());
    }

    // --- References -------------------------------------------------------------------------------------------------

    private ProductLinks links(ProductTarget target, ProductLinks base, long stockUnitId,
            ProductParents.@Nullable Parent parent) {
        return new ProductLinks(
                reference(target, basics.groups(), GROUP, ProductField.GROUP, base.productGroupId()),
                parent == null ? null : Long.valueOf(parent.id()), stockUnitId,
                reference(target, basics.units(), PURCHASE_UNIT, ProductField.PURCHASE_UNIT,
                        base.purchaseUnitId()),
                reference(target, basics.units(), CONSUME_UNIT, ProductField.CONSUME_UNIT, base.consumeUnitId()),
                base.defaultContainerTypeId(),
                reference(target, basics.locations(), LOCATION, ProductField.LOCATION,
                        base.defaultLocationId()),
                reference(target, basics.locations(), CONSUME_LOCATION, ProductField.CONSUME_LOCATION,
                        base.consumeLocationId()),
                reference(target, basics.stores(), STORE, ProductField.STORE,
                        base.defaultStoreId()));
    }

    /** A record that is not there, or that nobody may choose any more, costs the reference and not the product. */
    private @Nullable Long reference(ProductTarget target, NamedRecordPlan<?> records, String column,
            ProductField field, @Nullable Long present) {
        GrocyRow row = target.record().row();
        if (row.isUnreadableReference(column)) {
            return present;
        }
        long number = row.reference(column).orElse(0);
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
                !flag(row, NOT_CHECKED, !base.checkStockInRecipes()), !flag(row, NOT_FREEZABLE, !base.freezable()),
                flag(row, OPENED_IS_MISSING, base.openedCountsAsMissing()), flag(row, MOVE_ON_OPEN, base.moveOnOpen()));
    }

    /** Off when Grocy has nothing there. */
    private static boolean flag(GrocyRow row, String column, boolean present) {
        return row.isUnreadable(column) ? present : row.flag(column, false);
    }

    static boolean countsOpenedAsMissing(GrocyRow row) {
        return row.flag(OPENED_IS_MISSING, false);
    }

    /**
     * An amount in the stock unit that cannot be taken over is only kept with that unit: in another one it would mean
     * something else.
     */
    private ProductAmounts amounts(ProductTarget target, ProductDraft base, long stockUnitId,
            ProductParents.@Nullable Parent parent) {
        GrocyRow row = target.record().row();
        ProductAmounts present = base.amounts();
        boolean sameUnit = Objects.equals(base.links().stockUnitId(), stockUnitId);
        BigDecimal minimum = amount(target, ProductField.MIN_STOCK, MIN_STOCK,
                sameUnit ? present.minStockAmount() : null);
        if (minimum != null && !base.behaviour().stockTracked()) { // FM-P-3
            report.say(target.ref(), ImportMessageCode.MIN_STOCK_NOT_TRACKED);
            minimum = null;
        }
        return new ProductAmounts(
                amount(target, ProductField.QUICK_CONSUME_AMOUNT, QUICK_CONSUME,
                        sameUnit ? present.quickConsumeAmount() : null),
                minimum, tare(target, present.tareWeight(), stockUnitId, parent == null ? null : parent.id()));
    }

    private @Nullable BigDecimal tare(ProductTarget target, @Nullable BigDecimal present, long stockUnitId,
            @Nullable Long parentId) {
        GrocyRow row = target.record().row();
        if (row.isUnreadable(HAS_TARE)) {
            return present;
        }
        if (!row.flag(HAS_TARE, false)) {
            return null;
        }
        BigDecimal sent = row.number(TARE);
        if (sent == null) {
            return row.isUnreadable(TARE) ? present : null;
        }
        if (sent.signum() < 0) {
            sayNotUsable(target, ProductField.TARE, sent);
            return present;
        }
        return tares.isStockUnit(stockUnitId) && atScale(sent).signum() > 0 && fits(sent)
                ? rounded(target, ProductField.TARE, sent) : tares.inGrams(sent, target, stockUnitId, parentId);
    }

    /**
     * An amount above 0; 0 says in Grocy that there is none.
     *
     * @param present what stays when Grocy says nothing GrocMan can store
     */
    private @Nullable BigDecimal amount(ProductTarget target, ProductField field, String column,
            @Nullable BigDecimal present) {
        GrocyRow row = target.record().row();
        BigDecimal sent = row.number(column);
        if (sent == null || sent.signum() == 0) {
            return row.isUnreadable(column) ? present : null;
        }
        if (atScale(sent).signum() == 0) {
            sayNotUsable(target, field, sent);
            return present;
        }
        return isStorable(target, field, sent) ? rounded(target, field, sent) : present;
    }

    private static BigDecimal atScale(BigDecimal sent) {
        return sent.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
    }

    /** Whether the amount, 0 or above, fits; else the report says that it does not. */
    private boolean isStorable(ProductTarget target, ProductField field, BigDecimal sent) {
        if (atScale(sent).signum() < 0 || !fits(sent)) {
            sayNotUsable(target, field, sent);
            return false;
        }
        return true;
    }

    private static boolean fits(BigDecimal sent) {
        BigDecimal rounded = atScale(sent);
        return rounded.precision() - rounded.scale() <= AMOUNT_INTEGER_DIGITS;
    }

    private BigDecimal rounded(ProductTarget target, ProductField field, BigDecimal sent) {
        BigDecimal rounded = atScale(sent);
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
        if (row.isUnreadable(DUE_DAYS) && base.neverExpires() && saysNothingElse(row)) {
            return new ShelfLife(dueType(row, base), true, null, null, null, null, base.chillMode(), base.chillDays());
        }
        boolean never = due != null && due.compareTo(NEVER) == 0;
        DueType dueType = dueType(row, base);
        boolean daysAllowIt = base.chillMode() != ChillMode.DAYS_BEFORE_DUE && saysNothingElse(row);
        if (never && daysAllowIt && dated.allowsNever(target, base.neverExpires())) { // D35
            return new ShelfLife(dueType, true, null, null, null, null, base.chillMode(), base.chillDays());
        }
        if (never) {
            report.say(target.ref(), !daysAllowIt ? ImportMessageCode.NEVER_EXPIRES_NOT_POSSIBLE
                    : dated.isDatedInGrocy(target) ? ImportMessageCode.NEVER_EXPIRES_BUT_DATED
                    : ImportMessageCode.NEVER_EXPIRES_BUT_DATED_HERE);
        }
        return new ShelfLife(dueType, false,
                never ? null : days(target, ProductField.DUE_DAYS, DUE_DAYS, base.defaultDueDays()),
                days(target, ProductField.DAYS_AFTER_OPEN, AFTER_OPEN, base.dueDaysAfterOpen()),
                days(target, ProductField.DAYS_AFTER_FREEZING, AFTER_FREEZING, base.dueDaysAfterFreezing()),
                days(target, ProductField.DAYS_AFTER_THAWING, AFTER_THAWING, base.dueDaysAfterThawing()),
                base.chillMode(), base.chillDays());
    }

    private static DueType dueType(GrocyRow row, ShelfLife base) {
        return row.isUnreadable(DUE_TYPE) ? base.dueType()
                : isEqual(row.number(DUE_TYPE), USE_BY) ? DueType.USE_BY : DueType.BEST_BEFORE;
    }

    private static boolean saysNothingElse(GrocyRow row) {
        return Stream.of(AFTER_OPEN, AFTER_FREEZING, AFTER_THAWING).map(row::number)
                .allMatch(days -> days == null || days.signum() == 0 || days.compareTo(NEVER) == 0);
    }

    private static boolean isEqual(@Nullable BigDecimal number, BigDecimal other) {
        return number != null && number.compareTo(other) == 0;
    }

    /**
     * 0 says in Grocy that nothing is proposed. -1 says after freezing that the stock never expires from then on:
     * GrocMan cannot say that for these days alone, and any day would be wrong. After opening and thawing Grocy acts
     * only on days above 0, so -1 is nothing there.
     */
    private @Nullable Integer days(ProductTarget target, ProductField field, String column,
            @Nullable Integer present) {
        GrocyRow row = target.record().row();
        BigDecimal sent = row.number(column);
        if (sent == null || sent.signum() == 0) {
            return row.isUnreadable(column) ? present : null;
        }
        if (sent.compareTo(NEVER) == 0) {
            if (field == ProductField.DAYS_AFTER_FREEZING) {
                report.say(target.ref(), ImportMessageCode.DAYS_NEVER_NOT_POSSIBLE, field.label());
            }
            return null;
        }
        if (sent.signum() < 0 || sent.stripTrailingZeros().scale() > 0
                || sent.compareTo(BigDecimal.valueOf(ShelfLife.MAX_DAYS)) > 0) {
            sayNotUsable(target, field, sent);
            return present;
        }
        return sent.intValueExact();
    }

    // --- Energy -----------------------------------------------------------------------------------------------------

    /**
     * FM-NU-2: Grocy knows the energy of one stock unit, and an import writes no other values. Values with nothing but
     * the energy of one unit therefore follow Grocy, whichever unit that was; a table for another amount is the user's.
     */
    private @Nullable NutritionDraft nutrition(ProductTarget target, ProductDraft base, long stockUnitId) {
        NutritionDraft present = base.nutrition();
        BigDecimal sent = target.record().row().number(CALORIES);
        if (sent == null) {
            return target.record().row().isUnreadable(CALORIES) ? present : withoutEnergy(present, base, stockUnitId);
        }
        BigDecimal kcal = energyInKilojoules ? NutritionValues.exactKcalOfKj(sent) : sent;
        if (!isStorable(target, ProductField.ENERGY, kcal)) {
            return present;
        }
        if (present != null && !isOnlyEnergyOfOne(present) && !isOfOne(present, stockUnitId)) {
            report.say(target.ref(), ImportMessageCode.NUTRITION_KEPT);
            return present;
        }
        BigDecimal energy = rounded(target, ProductField.ENERGY, kcal);
        return present == null || isOnlyEnergyOfOne(present)
                ? new NutritionDraft(ONE_STOCK_UNIT, stockUnitId, NutritionValues.UNKNOWN.withEnergy(energy))
                : new NutritionDraft(present.refAmount(), stockUnitId, present.values().withEnergy(energy));
    }

    private static @Nullable NutritionDraft withoutEnergy(@Nullable NutritionDraft present, ProductDraft base,
            long stockUnitId) {
        if (present == null || isOnlyEnergyOfOne(present)) {
            return null;
        }
        return isOfOne(present, stockUnitId) || isOfOne(present, base.links().stockUnitId())
                ? new NutritionDraft(present.refAmount(), present.refUnitId(), present.values().withEnergy(null))
                : present;
    }

    private static boolean isOnlyEnergyOfOne(NutritionDraft nutrition) {
        return isEqual(nutrition.refAmount(), BigDecimal.ONE)
                && nutrition.values().withEnergy(null).equals(NutritionValues.UNKNOWN);
    }

    private static boolean isOfOne(NutritionDraft nutrition, @Nullable Long unitId) {
        return isEqual(nutrition.refAmount(), BigDecimal.ONE) && Objects.equals(nutrition.refUnitId(), unitId);
    }
}
