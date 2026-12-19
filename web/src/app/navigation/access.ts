import type { RouteLocationNormalized } from 'vue-router';
import type { Permission } from '@/api';
import type { TextKey } from '@/shared/i18n';
import { isGroup, NAVIGATION, type NavigationGroup, type NavigationItem, type NavigationPage } from './navigation';

/** Whether the user holds one of the permissions (empty: signed in is enough). */
export type PermissionCheck = (permissions: readonly Permission[]) => boolean;
/** Whether a route of this name exists, i.e. its feature is registered. */
export type RouteCheck = (name: string) => boolean;

/** W00.2, Q-SEC-7: the navigation the user sees; pages without feature or permission and empty groups are left out. */
export function visibleNavigation(routeExists: RouteCheck, holdsAny: PermissionCheck,
  items: readonly NavigationItem[] = NAVIGATION): NavigationItem[] {
  const visible = (entry: NavigationPage) => routeExists(entry.route) && holdsAny(entry.permissions);
  return items.flatMap((item): NavigationItem[] => {
    if (!isGroup(item)) {
      return visible(item) ? [item] : [];
    }
    const children = item.children.filter(visible);
    return children.length > 0 ? [{ ...item, children }] : [];
  });
}

interface Located {
  entry: NavigationPage;
  group?: NavigationGroup;
}

function locate(routeName: unknown, items: readonly NavigationItem[]): Located | undefined {
  for (const item of items) {
    if (!isGroup(item)) {
      if (item.route === routeName) {
        return { entry: item };
      }
      continue;
    }
    const entry = item.children.find((child) => child.route === routeName);
    if (entry !== undefined) {
      return { entry, group: item };
    }
  }
  return undefined;
}

/**
 * Q-SEC-7: what a route needs. Each list is "one of these"; all lists must be met: the navigation entry of the route
 * and the `permissions` of every matched route record (so that sub-pages can add their own).
 */
export function requiredPermissions(route: RouteLocationNormalized,
  items: readonly NavigationItem[] = NAVIGATION): (readonly Permission[])[] {
  const fromTable = locate(route.name, items)?.entry.permissions;
  const fromRoutes = route.matched.flatMap((record) => (record.meta.permissions === undefined
    ? [] : [record.meta.permissions]));
  return fromTable === undefined ? fromRoutes : [fromTable, ...fromRoutes];
}

/** Q-SEC-7: whether the user may open the route (navigation table and route records); else "no access" is shown. */
export function routePermitted(route: RouteLocationNormalized, holdsAny: PermissionCheck,
  items: readonly NavigationItem[] = NAVIGATION): boolean {
  return requiredPermissions(route, items).every((permissions) => holdsAny(permissions));
}

/** W00.1: the text keys of the path to a page: group and entry of the navigation, else the page's own title. */
export function breadcrumbKeys(route: RouteLocationNormalized, items: readonly NavigationItem[] = NAVIGATION):
  TextKey[] {
  const located = locate(route.name, items);
  if (located !== undefined) {
    return located.group === undefined ? [located.entry.key] : [located.group.key, located.entry.key];
  }
  return route.meta.titleKey === undefined ? [] : [route.meta.titleKey];
}
