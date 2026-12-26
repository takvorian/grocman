import type { Permission } from '@/api';
import { textKey, type TextKey } from '@/shared/i18n';
import type { IconName } from '@/shared/ui';
import { SETTINGS_SECTION, sectionPermissions } from './sectionTabs';

/** A page in the navigation (W00.2). */
export interface NavigationPage {
  /** Text key of the label. */
  key: TextKey;
  /** Name of the route; the entry is shown only when a feature has registered this route. */
  route: string;
  /** Q-SEC-7: shown and opened only with at least one of these permissions; empty = every signed-in user. */
  permissions: readonly Permission[];
  /**
   * The entry is a part of another page (the product groups of W10): its route redirects to that page with this hash.
   * An address with the hash belongs to this entry, else to that of the page.
   */
  partOf?: { route: string; hash: string };
}

/** A page at the top level, with its icon; pages inside a group stand under the group's icon. */
export interface NavigationEntry extends NavigationPage {
  icon: IconName;
}

/** A heading with pages below it; shown when at least one of its pages is shown. */
export interface NavigationGroup {
  key: TextKey;
  icon: IconName;
  children: readonly NavigationPage[];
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
  { key: textKey('web.nav.home'), route: 'home', icon: 'home', permissions: EVERY_USER },
  { key: textKey('web.nav.stock'), route: 'stock', icon: 'stock', permissions: ['STOCK_READ'] },
  {
    key: textKey('web.nav.booking'),
    icon: 'bookings',
    children: [
      { key: textKey('web.nav.bookingConsume'), route: 'bookingConsume', permissions: BOOK },
      { key: textKey('web.nav.bookingSpoil'), route: 'bookingSpoil', permissions: BOOK },
      { key: textKey('web.nav.bookingOpen'), route: 'bookingOpen', permissions: BOOK },
      { key: textKey('web.nav.bookingTransfer'), route: 'bookingTransfer', permissions: BOOK },
      { key: textKey('web.nav.bookingSplit'), route: 'bookingSplit', permissions: BOOK },
      { key: textKey('web.nav.bookingMerge'), route: 'bookingMerge', permissions: BOOK },
      { key: textKey('web.nav.bookingStateChange'), route: 'bookingStateChange', permissions: BOOK },
      { key: textKey('web.nav.bookingPurchase'), route: 'bookingPurchase', permissions: BOOK },
    ],
  },
  { key: textKey('web.nav.shopping'), route: 'shopping', icon: 'shopping', permissions: ['SHOPPING_READ'] },
  { key: textKey('web.nav.inventory'), route: 'inventory', icon: 'inventory', permissions: ['INVENTORY_READ'] },
  { key: textKey('web.nav.recipes'), route: 'recipes', icon: 'recipes', permissions: ['RECIPE_READ'] },
  { key: textKey('web.nav.mealPlan'), route: 'mealPlan', icon: 'mealPlan', permissions: ['MEALPLAN_READ'] },
  { key: textKey('web.nav.journal'), route: 'journal', icon: 'journal', permissions: ['JOURNAL_READ'] },
  {
    key: textKey('web.nav.masterData'),
    icon: 'masterData',
    children: [
      { key: textKey('web.nav.products'), route: 'products', permissions: MASTER_DATA },
      { key: textKey('web.nav.units'), route: 'units', permissions: MASTER_DATA },
      { key: textKey('web.nav.locations'), route: 'locations', permissions: MASTER_DATA },
      { key: textKey('web.nav.actionsStates'), route: 'actionsStates', permissions: MASTER_DATA },
      { key: textKey('web.nav.stores'), route: 'stores', permissions: MASTER_DATA },
      { key: textKey('web.nav.productGroups'), route: 'productGroups', permissions: MASTER_DATA,
        partOf: { route: 'stores', hash: '#product-groups' } },
      { key: textKey('web.nav.keys'), route: 'keys', permissions: EVERY_USER },
      { key: textKey('web.nav.labels'), route: 'labels', permissions: MASTER_DATA },
    ],
  },
  // W23.1: shown to whoever may open one of its tabs (derived from the tab table, so that the two cannot drift)
  {
    key: textKey('web.nav.settings'), route: 'settings', icon: 'settings',
    permissions: sectionPermissions(SETTINGS_SECTION),
  },
];
