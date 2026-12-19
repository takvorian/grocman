import type { Permission } from '@/api';

/** A page in the navigation (W00.2). */
export interface NavigationEntry {
  /** Text key of the label. */
  key: string;
  /** Name of the route; the entry is shown only when a feature has registered this route. */
  route: string;
  /** Icon name of the icon set. */
  icon: string;
  /** Q-SEC-7: shown and opened only with at least one of these permissions; empty = every signed-in user. */
  permissions: readonly Permission[];
}

/** A heading with pages below it; shown when at least one of its pages is shown. */
export interface NavigationGroup {
  key: string;
  icon: string;
  children: readonly NavigationEntry[];
}

export type NavigationItem = NavigationEntry | NavigationGroup;

export function isGroup(item: NavigationItem): item is NavigationGroup {
  return 'children' in item;
}

const EVERY_USER: readonly Permission[] = [];
const BOOK: readonly Permission[] = ['STOCK_BOOK'];
const MASTER_DATA: readonly Permission[] = ['MASTERDATA_READ'];

/**
 * W00.2: the complete navigation of the web app, the one place where pages get their label, icon and permission.
 * A feature adds its routes (src/features/<name>/feature.ts) under the route names below; entries of features that
 * do not exist yet stay hidden. Keys may be read by every user (D3); settings need one of the two admin permissions.
 */
export const NAVIGATION: readonly NavigationItem[] = [
  { key: 'web.nav.home', route: 'home', icon: 'home', permissions: EVERY_USER },
  { key: 'web.nav.stock', route: 'stock', icon: 'box', permissions: ['STOCK_READ'] },
  {
    key: 'web.nav.booking',
    icon: 'arrow-right-arrow-left',
    children: [
      { key: 'web.nav.bookingConsume', route: 'bookingConsume', icon: 'minus-circle', permissions: BOOK },
      { key: 'web.nav.bookingSpoil', route: 'bookingSpoil', icon: 'trash', permissions: BOOK },
      { key: 'web.nav.bookingOpen', route: 'bookingOpen', icon: 'folder-open', permissions: BOOK },
      { key: 'web.nav.bookingTransfer', route: 'bookingTransfer', icon: 'arrow-right-arrow-left', permissions: BOOK },
      { key: 'web.nav.bookingSplit', route: 'bookingSplit', icon: 'arrows-split', permissions: BOOK },
      { key: 'web.nav.bookingMerge', route: 'bookingMerge', icon: 'arrows-merge', permissions: BOOK },
      { key: 'web.nav.bookingStateChange', route: 'bookingStateChange', icon: 'sync', permissions: BOOK },
      { key: 'web.nav.bookingPurchase', route: 'bookingPurchase', icon: 'cart-plus', permissions: BOOK },
    ],
  },
  { key: 'web.nav.shopping', route: 'shopping', icon: 'shopping-cart', permissions: ['SHOPPING_READ'] },
  { key: 'web.nav.inventory', route: 'inventory', icon: 'clipboard', permissions: ['INVENTORY_READ'] },
  { key: 'web.nav.recipes', route: 'recipes', icon: 'book', permissions: ['RECIPE_READ'] },
  { key: 'web.nav.mealPlan', route: 'mealPlan', icon: 'calendar', permissions: ['MEALPLAN_READ'] },
  { key: 'web.nav.journal', route: 'journal', icon: 'history', permissions: ['JOURNAL_READ'] },
  {
    key: 'web.nav.masterData',
    icon: 'database',
    children: [
      { key: 'web.nav.products', route: 'products', icon: 'tag', permissions: MASTER_DATA },
      { key: 'web.nav.units', route: 'units', icon: 'calculator', permissions: MASTER_DATA },
      { key: 'web.nav.locations', route: 'locations', icon: 'warehouse', permissions: MASTER_DATA },
      { key: 'web.nav.actionsStates', route: 'actionsStates', icon: 'bolt', permissions: MASTER_DATA },
      { key: 'web.nav.stores', route: 'stores', icon: 'shop', permissions: MASTER_DATA },
      { key: 'web.nav.productGroups', route: 'productGroups', icon: 'tags', permissions: MASTER_DATA },
      { key: 'web.nav.keys', route: 'keys', icon: 'key', permissions: EVERY_USER },
      { key: 'web.nav.labels', route: 'labels', icon: 'qrcode', permissions: MASTER_DATA },
    ],
  },
  { key: 'web.nav.settings', route: 'settings', icon: 'cog', permissions: ['SETTINGS_ADMIN', 'USER_ADMIN'] },
];
