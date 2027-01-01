import { defineAsyncComponent, type Component } from 'vue';
import { textKey, type TextKey } from '@/shared/i18n';
import ProductMasterData from './ProductMasterData.vue';
import type { Permission } from '@/api';
import type { ProductEntries } from './productEntries';
import type { ProductFiguresReading } from './productFigures';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';
import { ProductTabName } from './routeNames';

/** W04.1: what the numbers in the tabs are taken from. */
export interface TabEntries extends ProductEntries {
  /** The open entries of the stock, from the key figures. */
  readonly openEntries: ProductFiguresReading['openEntries'];
  /** The rows of the journal. */
  readonly bookings: ProductPage['bookings'];
}

/**
 * A tab of a product: its component gets the props `product: Product` and `page: ProductPage`. The product is the newest
 * one the page has read; only the master data get the one their form was loaded with.
 */
export interface ProductTab {
  /** In the address: `/products/7?tab=<name>`; the first tab goes without. */
  name: string;
  label: TextKey;
  /** Q-SEC-7: the tab is there for who holds one of them; default: for everybody who may open the product. */
  permissions?: readonly Permission[];
  component: Component;
  /** The number of its entries, shown in the tab; `undefined` while it is not known. */
  count?: (product: Product, entries: TabEntries) => number | undefined;
}

/** W04.1: the tabs in their order; a tab appears by its entry here. Load further ones with `defineAsyncComponent`. */
export const PRODUCT_TABS: readonly [ProductTab, ...ProductTab[]] = [
  { name: ProductTabName.DATA, label: textKey('web.products.tab.data'), component: ProductMasterData },
  { name: ProductTabName.CONVERSIONS, label: textKey('web.products.tab.conversions'),
    component: defineAsyncComponent(() => import('./ProductConversions.vue')),
    count: (_product, { conversions }) => conversions.value },
  { name: ProductTabName.BARCODES, label: textKey('web.products.tab.barcodes'),
    component: defineAsyncComponent(() => import('./ProductBarcodes.vue')),
    count: (_product, { barcodes }) => barcodes.value },
  { name: ProductTabName.TRANSITIONS, label: textKey('web.products.tab.transitions'),
    component: defineAsyncComponent(() => import('./ProductTransitions.vue')),
    count: (_product, { transitions }) => transitions.value },
  { name: ProductTabName.STOCK, label: textKey('web.products.tab.stock'), permissions: ['STOCK_READ'],
    component: defineAsyncComponent(() => import('./ProductStock.vue')),
    count: (_product, { openEntries }) => openEntries.value },
  // no number: only the whole history would tell it, too much to read for every view of a product
  { name: ProductTabName.PRICES, label: textKey('web.products.tab.prices'),
    component: defineAsyncComponent(() => import('./ProductPrices.vue')) },
  { name: ProductTabName.JOURNAL, label: textKey('web.products.tab.journal'),
    permissions: ['STOCK_READ', 'JOURNAL_READ'],
    component: defineAsyncComponent(() => import('./ProductJournal.vue')),
    count: (_product, { bookings }) => bookings.value },
  { name: ProductTabName.QR_CODE, label: textKey('web.products.tab.qrCode'),
    component: defineAsyncComponent(() => import('./ProductQrCode.vue')) },
];
