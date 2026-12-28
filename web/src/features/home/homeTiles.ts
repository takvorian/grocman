import { api, call, type Permission } from '@/api';
import { enumKey, type TextKey } from '@/shared/i18n';
import type { IconName } from '@/shared/ui';
import type { RouteLocationRaw } from 'vue-router';

/** One number of the start page that leads to what it counts. */
export interface HomeTile {
  key: string;
  label: TextKey;
  icon: IconName;
  count: number;
  /** Something to do about it, when the number is not 0. */
  urgent: boolean;
  to: RouteLocationRaw;
}

/** Tiles read together, for who holds the permission. */
export interface HomeTileSource {
  key: string;
  permission: Permission;
  read(signal: AbortSignal): Promise<HomeTile[]>;
}

/** W02.1, FM-S-3: the server counts, also what the stock page then shows. */
async function stockTiles(signal: AbortSignal): Promise<HomeTile[]> {
  const { expired, expiring, toChill, belowMinimum } = await call(api.getStockSummary({ signal }));
  const tile = (status: 'EXPIRED' | 'EXPIRING' | 'TO_CHILL' | 'BELOW_MIN', count: number, icon: IconName): HomeTile => ({
    key: status, label: enumKey('StockStatus', status), icon, count, urgent: status === 'EXPIRED',
    to: { name: 'stock', query: { status } } });
  return [tile('EXPIRED', expired, 'bookingSpoilage'), tile('EXPIRING', expiring, 'bookingDueDate'),
    tile('TO_CHILL', toChill, 'bookingChillFrom'), tile('BELOW_MIN', belowMinimum, 'stock')];
}

/** W02.1: the row of tiles, in its order. The shopping list adds an entry for its open items here. */
export const HOME_TILES: readonly HomeTileSource[] = [{ key: 'stock', permission: 'STOCK_READ', read: stockTiles }];
