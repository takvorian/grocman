import { textKey, type TextKey } from '@/shared/i18n';

/** One way to show the records of a list; `value` is stored and handed to `load`, so it never changes once released. */
export interface Arrangement {
  value: string;
  label: TextKey;
  /** What the pager counts then ("Products: {0}"); default: entries. */
  count?: TextKey;
}

/**
 * W03.2: the ways a list can be arranged (one row per product, or one per entry), of which the user chooses one beside the
 * columns; the first is the default. It is no filter: it does not narrow the list, and "reset filters" leaves it.
 */
export interface Arrangements {
  label: TextKey;
  options: readonly [Arrangement, ...Arrangement[]];
}

/** A stored or chosen value the list offers, else `undefined`. */
export function knownArrangement(arrangements: Arrangements | undefined, value: unknown): string | undefined {
  return arrangements?.options.find((option) => option.value === value)?.value;
}

export function defaultArrangement(arrangements: Arrangements | undefined): string | undefined {
  return arrangements?.options[0].value;
}

/** The text of the number of rows, with the number as `{0}`. */
export function countTextOf(arrangements: Arrangements | undefined, value: string | undefined): TextKey {
  return arrangements?.options.find((option) => option.value === value)?.count ?? textKey('web.list.count');
}
