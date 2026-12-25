package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.NutritionValues;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the nutrition values of the Open Food Facts family (FM-NU-1, FM-NU-3, D34 (e)).
 *
 * <p>Since API 3.5 they are in {@code nutrition}: one {@code aggregated_set} the service put together, and the
 * {@code input_sets} it came from. Taken over is only what is stated for the product as sold, per 100 g or 100 ml, and
 * only values from the package or the manufacturer: estimated and approximate values are dropped, as are those the
 * service calculated ({@code value_computed}). The older form {@code nutriments} is read when there is no other.
 *
 * <p>Drinks are often filed "per 100 g" though the label says 100 ml. For a product measured in millilitres a set of
 * the package per 100 ml is preferred; without one the values count for 100 ml, and {@link StatedReference} tells the
 * user, who can change the reference amount. The older form calls both {@code _100g}: there nothing is stated.
 */
final class OpenFactsNutrition {

    private static final String PER_100_G = "100g";
    private static final String PER_100_ML = "100ml";
    private static final String AS_SOLD = "as_sold";
    private static final String ESTIMATE = "estimate";
    private static final Set<String> FROM_THE_LABEL = Set.of("packaging", "manufacturer");
    private static final String APPROXIMATE = "~";
    private static final String GRAM = "g";
    private static final String KILOJOULE = "kJ";
    private static final String KILOCALORIE = "kcal";

    private OpenFactsNutrition() {
    }

    /** @param inMillilitres whether the content of the package is a volume */
    static Optional<ServiceNutrition> read(JsonNode product, boolean inMillilitres) {
        JsonNode nutrition = product.path("nutrition");
        Optional<JsonNode> set = nutrition.isObject() ? chosenSet(nutrition, inMillilitres) : Optional.empty();
        if (set.isPresent()) {
            JsonNode chosen = set.get();
            StatedReference stated = chosen.path("per").asString("").equals(PER_100_ML) ? StatedReference.PER_100_ML
                    : StatedReference.PER_100_G;
            return known(inMillilitres || stated == StatedReference.PER_100_ML, stated,
                    (name, unit) -> newForm(chosen, name, unit));
        }
        return nutrition.isObject() ? Optional.empty()
                : known(inMillilitres, null, (name, unit) -> oldForm(product.path("nutriments"), name));
    }

    private static Optional<JsonNode> chosenSet(JsonNode nutrition, boolean inMillilitres) {
        Stream<JsonNode> labels = !inMillilitres ? Stream.empty()
                : StreamSupport.stream(nutrition.path("input_sets").spliterator(), false)
                        .filter(set -> FROM_THE_LABEL.contains(set.path("source").asString(""))
                                && set.path("per").asString("").equals(PER_100_ML));
        return Stream.concat(labels, Stream.of(nutrition.path("aggregated_set"))).filter(OpenFactsNutrition::isUsable)
                .findFirst();
    }

    private static boolean isUsable(JsonNode set) {
        String per = set.path("per").asString("");
        return set.path("preparation").asString("").equals(AS_SOLD)
                && (per.equals(PER_100_G) || per.equals(PER_100_ML));
    }

    private static @Nullable BigDecimal newForm(JsonNode set, String name, String unit) {
        JsonNode nutrient = set.path("nutrients").path(name);
        boolean reliable = !nutrient.path("source").asString("").equals(ESTIMATE)
                && !nutrient.path("modifier").asString("").equals(APPROXIMATE);
        return reliable && nutrient.path("unit").asString("").equals(unit) ? number(nutrient.path("value")) : null;
    }

    private static @Nullable BigDecimal oldForm(JsonNode nutriments, String name) {
        boolean reliable = !nutriments.path(name + "_modifier").asString("").equals(APPROXIMATE);
        // the values per 100 g are always in the standard unit, whatever unit was entered
        return reliable ? number(nutriments.path(name + "_100g")) : null;
    }

    private static @Nullable BigDecimal number(JsonNode value) {
        return value.isValueNode() ? ServiceTexts.number(value.asString("")) : null;
    }

    private static Optional<ServiceNutrition> known(boolean perMillilitres, @Nullable StatedReference stated,
            BiFunction<String, String, @Nullable BigDecimal> nutrient) {
        return NutritionOfService.of(perMillilitres, stated, new NutritionValues(
                NutritionOfService.kcal(nutrient.apply("energy-kcal", KILOCALORIE),
                        nutrient.apply("energy-kj", KILOJOULE)),
                nutrient.apply("fat", GRAM), nutrient.apply("saturated-fat", GRAM),
                nutrient.apply("carbohydrates", GRAM), nutrient.apply("sugars", GRAM), nutrient.apply("fiber", GRAM),
                nutrient.apply("proteins", GRAM), nutrient.apply("salt", GRAM)));
    }
}
