import type { ChartPointKind } from '@/shared/ui';
import type { PriceStore } from './priceHistory';
import type { Price } from './pricesApi';

/**
 * W04.9: how the line of a store looks without its colour, the same in chart, legend and table while the page is open.
 * Prices without a store come first, so that a store seen later changes no line.
 */
export function styleIndexOf(stores: readonly PriceStore[], storeId: number | undefined): number {
  return storeId === undefined ? 0 : stores.findIndex(({ id }) => id === storeId) + 1;
}

/** FM-PR-4 before FM-PR-1: an excluded price is a cross, special offer or not. */
export function markerKind({ excluded, discounted }: Pick<Price, 'excluded' | 'discounted'>): ChartPointKind {
  return excluded ? 'apart' : discounted ? 'marked' : 'regular';
}
