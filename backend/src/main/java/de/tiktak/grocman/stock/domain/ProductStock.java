package de.tiktak.grocman.stock.domain;

import java.util.List;

/**
 * Everything in stock of one product; its child products have stock of their own (FM-P-2).
 *
 * @param amount in all states
 * @param byState the same amount by state, fresh first (FM-ST-5); empty when there is nothing
 */
public record ProductStock(StockAmount amount, List<StateAmount> byState) {
}
