import type { FieldMessage } from '@/shared/ui';

/** The code of the server for an entry another row has already. */
const DUPLICATE = 'DUPLICATE';

/**
 * FM-BC-6: the messages of row `index` whose reason still holds. "Contained more than once" is said at the second of two
 * equal rows, but goes as well when the first one is removed or changed. `keys`: what the server compares, row by row.
 */
export function standingErrors(errors: readonly FieldMessage[], keys: readonly string[], index: number): FieldMessage[] {
  const repeated = keys.indexOf(keys[index] ?? '') < index;
  return errors.filter(({ code }) => code !== DUPLICATE || repeated);
}
