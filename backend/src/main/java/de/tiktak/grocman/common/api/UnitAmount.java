package de.tiktak.grocman.common.api;

import java.math.BigDecimal;

/** An amount with its unit, the same in answers and in problems (API-C-8). */
public record UnitAmount(BigDecimal amount, UnitRef unit) {
}
