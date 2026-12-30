package de.tiktak.grocman.stock.domain;

import org.jspecify.annotations.Nullable;

/**
 * What is in stock of a product in one state (FM-ST-5).
 *
 * @param state {@code null}: fresh
 */
public record StateAmount(@Nullable StateView state, StockAmount amount) {
}
