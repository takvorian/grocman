import type { Component } from 'vue';
import { textKey, type TextKey } from '@/shared/i18n';
import ProductMasterData from './ProductMasterData.vue';
import type { Product } from './productsApi';

/** A tab of a product: its component gets the props `product: Product` and `page: ProductPage`. */
export interface ProductTab {
  /** In the address: `/products/7?tab=<name>`; the first tab goes without. */
  name: string;
  label: TextKey;
  component: Component;
  /** The number of its entries, shown in the tab. */
  count?: (product: Product) => number | undefined;
}

/** W04.1: the tabs in their order; a tab appears by its entry here. Load further ones with `defineAsyncComponent`. */
export const PRODUCT_TABS: readonly [ProductTab, ...ProductTab[]] = [
  { name: 'data', label: textKey('web.products.tab.data'), component: ProductMasterData },
];
