package de.tiktak.grocman.barcode.api;

import java.math.BigDecimal;

/** An amount in a unit of the installation. */
public record SuggestedAmountResponse(BigDecimal amount, SuggestedUnitResponse unit) {
}
