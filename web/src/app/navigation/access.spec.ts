import { describe, expect, it } from 'vitest';
import type { RouteLocationNormalized } from 'vue-router';
import type { Permission } from '@/api';
import { breadcrumbKeys, partShown, requiredPermissions, visibleNavigation } from './access';
import { isGroup, NAVIGATION, type NavigationItem } from './navigation';

function route(name: string, metas: { permissions?: Permission[]; titleKey?: string; under?: string }[] = [{}]) {
  return { name, meta: metas.at(-1) ?? {}, matched: metas.map((meta) => ({ meta })) } as unknown as
    RouteLocationNormalized;
}

const everyRoute = () => true;
const holding = (...held: Permission[]) => (needed: readonly Permission[]) =>
  needed.length === 0 || needed.some((permission) => held.includes(permission));

function labels(items: readonly NavigationItem[]): string[] {
  return items.flatMap((item) => (isGroup(item) ? [item.key, ...item.children.map((child) => child.key)] : [item.key]));
}

describe('navigation (W00.2, Q-SEC-7)', () => {
  it('W00.2: the table holds the complete structure in the order of the specification', () => {
    expect(NAVIGATION.map((item) => item.key)).toEqual(['web.nav.home', 'web.nav.stock', 'web.nav.booking',
      'web.nav.shopping', 'web.nav.inventory', 'web.nav.recipes', 'web.nav.mealPlan', 'web.nav.journal',
      'web.nav.masterData', 'web.nav.settings']);
    const groups = NAVIGATION.filter(isGroup);
    expect(groups.map((group) => group.children.length)).toEqual([8, 8]);
    const routes = labels(NAVIGATION);
    expect(new Set(routes).size).toBe(routes.length);
  });

  it('Q-SEC-7: entries without permission are hidden, groups without visible entries too', () => {
    const visible = labels(visibleNavigation(everyRoute, holding('STOCK_READ', 'JOURNAL_READ')));
    expect(visible).toEqual(['web.nav.home', 'web.nav.stock', 'web.nav.journal', 'web.nav.masterData',
      'web.nav.keys']);
  });

  it('W00.2: an entry is shown only when its feature registered the route', () => {
    const visible = labels(visibleNavigation((name) => name === 'home' || name === 'bookingConsume',
      holding('STOCK_BOOK', 'MASTERDATA_READ')));
    expect(visible).toEqual(['web.nav.home', 'web.nav.booking', 'web.nav.bookingConsume']);
  });

  it('settings need one of the two admin permissions', () => {
    expect(labels(visibleNavigation(everyRoute, holding('USER_ADMIN')))).toContain('web.nav.settings');
    expect(labels(visibleNavigation(everyRoute, holding('SETTINGS_ADMIN')))).toContain('web.nav.settings');
    expect(labels(visibleNavigation(everyRoute, holding()))).not.toContain('web.nav.settings');
  });

  it('routes need the permissions of their navigation entry and of their route records', () => {
    expect(requiredPermissions(route('stock'))).toEqual([['STOCK_READ']]);
    expect(requiredPermissions(route('stockDetail', [{}, { permissions: ['STOCK_BOOK'] }]))).toEqual([['STOCK_BOOK']]);
    expect(requiredPermissions(route('bookingSpoil', [{ permissions: ['STOCK_READ'] }])))
      .toEqual([['STOCK_BOOK'], ['STOCK_READ']]);
    expect(requiredPermissions(route('anything'))).toEqual([]);
  });

  it('W00.1, W10: a part of a page with an entry of its own is named by the hash of the address', () => {
    const groups = { ...route('stores'), hash: '#product-groups' };
    expect(partShown(groups)?.route).toBe('productGroups');
    expect(breadcrumbKeys(groups)).toEqual(['web.nav.masterData', 'web.nav.productGroups']);
    expect(requiredPermissions(groups)).toEqual([['MASTERDATA_READ']]);
    expect(breadcrumbKeys({ ...groups, hash: '' })).toEqual(['web.nav.masterData', 'web.nav.stores']);
    expect(partShown({ name: 'units', hash: '#product-groups' })).toBeUndefined();
  });

  it('W00.1: the breadcrumb shows group and page, else the page title', () => {
    expect(breadcrumbKeys(route('units'))).toEqual(['web.nav.masterData', 'web.nav.units']);
    expect(breadcrumbKeys(route('home'))).toEqual(['web.nav.home']);
    expect(breadcrumbKeys(route('notFound', [{ titleKey: 'web.notFound.title' }]))).toEqual(['web.notFound.title']);
    expect(breadcrumbKeys(route('untitled'))).toEqual([]);
  });

  it('Q-SEC-7: a page under an entry of the navigation needs the permission of the entry and its own', () => {
    expect(requiredPermissions(route('productNew', [{ under: 'products', permissions: ['MASTERDATA_WRITE'] }])))
      .toEqual([['MASTERDATA_READ'], ['MASTERDATA_WRITE']]);
    expect(requiredPermissions(route('product', [{ under: 'products' }]))).toEqual([['MASTERDATA_READ']]);
  });

  it('W00.1, W04.1: a page under an entry of the navigation has the path of the entry and its own title', () => {
    expect(breadcrumbKeys(route('product', [{ under: 'products', titleKey: 'web.products.pageTitle' }])))
      .toEqual(['web.nav.masterData', 'web.nav.products', 'web.products.pageTitle']);
    expect(breadcrumbKeys(route('product', [{ under: 'products' }]))).toEqual(['web.nav.masterData', 'web.nav.products']);
  });
});
