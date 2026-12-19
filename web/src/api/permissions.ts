import type { MeResponse } from './generated/types.gen';

/** The fixed permissions of the server (Q-SEC-5), as the contract lists them for the signed-in user. */
export type Permission = MeResponse['permissions'][number];

/** Every permission once; the type check below fails when the contract gains or loses one. */
export const PERMISSIONS = [
  'STOCK_READ', 'STOCK_BOOK', 'STOCK_REVERSE', 'SHOPPING_READ', 'SHOPPING_WRITE', 'INVENTORY_READ', 'INVENTORY_WRITE',
  'RECIPE_READ', 'RECIPE_WRITE', 'MEALPLAN_READ', 'MEALPLAN_WRITE', 'MASTERDATA_READ', 'MASTERDATA_WRITE', 'KEYS_WRITE',
  'JOURNAL_READ', 'SETTINGS_ADMIN', 'USER_ADMIN',
] as const satisfies readonly Permission[];

type MissingPermission = Exclude<Permission, (typeof PERMISSIONS)[number]>;
const everyPermissionListed: [MissingPermission] extends [never] ? true : never = true;
void everyPermissionListed;
