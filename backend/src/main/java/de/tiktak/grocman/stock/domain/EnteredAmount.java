package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.Unit;
import java.math.BigDecimal;

/** An amount as the user entered it, before it was converted into the stock unit (FM-U-5). */
record EnteredAmount(BigDecimal amount, Unit unit) {
}
