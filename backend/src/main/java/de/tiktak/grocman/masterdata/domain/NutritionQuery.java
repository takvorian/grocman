package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/** An amount of a product whose nutrition values are wanted (FM-NU-5), in any unit. */
public record NutritionQuery(BigDecimal amount, long unitId) {
}
