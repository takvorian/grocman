package de.tiktak.grocman.masterdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * The values of a nutrition table (FM-NU-1) for the reference amount of the product (FM-NU-2): energy in kcal,
 * everything else in grams. {@code null} means "unknown", never 0.
 */
@Embeddable
public record NutritionValues(
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal energyKcal,
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal fat,
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal saturatedFat,
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal carbohydrates,
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal sugar,
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal fibre,
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal protein,
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal salt) {

    /** 1 kcal = 4.184 kJ (the thermochemical calorie, as in the sketch W04: 155 kcal = 649 kJ). */
    private static final BigDecimal KJ_PER_KCAL = new BigDecimal("4.184");
    /** Fine enough that the kJ calculated back are the ones of the label. */
    private static final int KCAL_SCALE = 1;
    /** Nothing known. */
    public static final NutritionValues UNKNOWN = new NutritionValues(null, null, null, null, null, null, null, null);

    /** The energy in kJ, rounded half up to whole kJ (FM-NU-1); only for display, never stored. */
    public @Nullable BigDecimal energyKj() {
        return energyKcal == null ? null : energyKcal.multiply(KJ_PER_KCAL).setScale(0, RoundingMode.HALF_UP);
    }

    /** The energy in kcal of a label that names only kJ, to 1 decimal place. */
    public static BigDecimal kcalOfKj(BigDecimal kilojoules) {
        return kilojoules.divide(KJ_PER_KCAL, KCAL_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * The energy in kcal of an amount whose energy is known in kJ, as fine as it is stored: for one gram even the
     * fourth decimal place counts (FM-IMP-3).
     */
    public static BigDecimal exactKcalOfKj(BigDecimal kilojoules) {
        return kilojoules.divide(KJ_PER_KCAL, UnitConverter.AMOUNT_SCALE, RoundingMode.HALF_UP);
    }

    /** The same values with another energy. */
    public NutritionValues withEnergy(@Nullable BigDecimal kcal) {
        return new NutritionValues(kcal, fat, saturatedFat, carbohydrates, sugar, fibre, protein, salt);
    }

    /**
     * FM-NU-4: what is implausible. Unknown values are not judged: a part is compared only with a known whole, and the
     * sum adds the known values, which must fit even without the unknown ones.
     *
     * @param referenceGrams the reference amount in grams, {@code null} when it cannot be converted into grams: then
     *     the sum is not checked
     */
    Set<NutritionWarning> warnings(@Nullable BigDecimal referenceGrams) {
        Set<NutritionWarning> warnings = EnumSet.noneOf(NutritionWarning.class);
        if (exceeds(saturatedFat, fat)) {
            warnings.add(NutritionWarning.SATURATED_FAT_EXCEEDS_FAT);
        }
        if (exceeds(sugar, carbohydrates)) {
            warnings.add(NutritionWarning.SUGAR_EXCEEDS_CARBOHYDRATES);
        }
        BigDecimal sum = Stream.of(fat, carbohydrates, fibre, protein, salt).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (exceeds(sum, referenceGrams)) {
            warnings.add(NutritionWarning.SUM_EXCEEDS_REFERENCE);
        }
        return warnings;
    }

    /** The values with {@code change} applied to every known one. */
    NutritionValues map(UnaryOperator<BigDecimal> change) {
        return new NutritionValues(mapped(energyKcal, change), mapped(fat, change), mapped(saturatedFat, change),
                mapped(carbohydrates, change), mapped(sugar, change), mapped(fibre, change), mapped(protein, change),
                mapped(salt, change));
    }

    /** Whether every known value is small enough for an amount. */
    boolean fitAmounts() {
        return Stream.of(energyKcal, fat, saturatedFat, carbohydrates, sugar, fibre, protein, salt)
                .filter(Objects::nonNull).allMatch(UnitConverter::fitsAmount);
    }

    private static @Nullable BigDecimal mapped(@Nullable BigDecimal value, UnaryOperator<BigDecimal> change) {
        return value == null ? null : change.apply(value);
    }

    NutritionValues asStored() {
        return map(StoredAmount::of);
    }

    private static boolean exceeds(@Nullable BigDecimal part, @Nullable BigDecimal whole) {
        return part != null && whole != null && part.compareTo(whole) > 0;
    }
}
