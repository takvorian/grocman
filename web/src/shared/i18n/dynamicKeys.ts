import { PERMISSIONS, type TextResponse } from '@/api';
import type { TextKey } from './textKey';

/** W25.2: the status of a text in a language; the type check fails when the contract gains or loses one. */
const TEXT_STATUSES = ['DEFAULT', 'MODIFIED', 'MISSING'] as const satisfies readonly TextResponse['status'][];
type MissingTextStatus = Exclude<TextResponse['status'], (typeof TEXT_STATUSES)[number]>;
const everyTextStatusListed: [MissingTextStatus] extends [never] ? true : never = true;
void everyTextStatusListed;

/**
 * Q-I18N-8: enums whose labels the web app shows, with all their values. Enum values are never shown raw; the label key
 * is `common.enum.<EnumName>.<VALUE>`, built only by {@link enumKey}. The key-consistency test checks every key of
 * every enum declared here, so a new enum shown in the web app is added to this table.
 */
export const DECLARED_ENUMS = {
  Permission: PERMISSIONS,
  TextStatus: TEXT_STATUSES,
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
