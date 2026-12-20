import { PERMISSIONS, type BookingTypeResponse, type KeyTypeResponse } from '@/api';
import type { TextKey } from './textKey';

/** FM-BK: every booking type once, in the order of the contract; the type check fails when the contract changes. */
export const BOOKING_TYPES = [
  'PURCHASE', 'CONSUME', 'SPOIL', 'OPEN', 'TRANSFER', 'SPLIT', 'MERGE', 'STATE_CHANGE', 'INVENTORY', 'PRODUCE', 'REVERSAL',
] as const satisfies readonly BookingTypeResponse['bookingType'][];
const everyBookingTypeListed: [Exclude<BookingTypeResponse['bookingType'], (typeof BOOKING_TYPES)[number]>] extends [never]
  ? true : never = true;
void everyBookingTypeListed;

/** FM-K-1, FM-K-4: what a key type is for. */
export const KEY_USAGES = ['BOOKING', 'PRODUCT'] as const satisfies readonly KeyTypeResponse['usage'][];
const everyKeyUsageListed: [Exclude<KeyTypeResponse['usage'], (typeof KEY_USAGES)[number]>] extends [never] ? true : never
  = true;
void everyKeyUsageListed;

/**
 * Q-I18N-8: enums whose labels the web app shows, with all their values. Enum values are never shown raw; the label key
 * is `common.enum.<EnumName>.<VALUE>`, built only by {@link enumKey}. The key-consistency test checks every key of
 * every enum declared here, so a new enum shown in the web app is added to this table.
 */
export const DECLARED_ENUMS = {
  Permission: PERMISSIONS,
  BookingType: BOOKING_TYPES,
  KeyUsage: KEY_USAGES,
} as const satisfies Record<string, readonly string[]>;

export type DeclaredEnum = keyof typeof DECLARED_ENUMS;
export type EnumValue<E extends DeclaredEnum> = (typeof DECLARED_ENUMS)[E][number];

const ENUM_KEY_PREFIX = 'common.enum';

/** The text key of an enum value: `t(enumKey('Permission', 'STOCK_READ'))`. */
export function enumKey<E extends DeclaredEnum>(enumName: E, value: EnumValue<E>): TextKey {
  return `${ENUM_KEY_PREFIX}.${enumName}.${value}` as TextKey;
}

/** Every dynamic key the web app can build; used by the key-consistency test. */
export function allDynamicKeys(): string[] {
  return Object.entries(DECLARED_ENUMS).flatMap(([enumName, values]) =>
    values.map((value) => `${ENUM_KEY_PREFIX}.${enumName}.${value}`));
}
