import { toRaw } from 'vue';
import { rulePathOf } from './paths';

/** An empty text: `null`, absent and `''` all mean "nothing entered" (a cleared note is no change of an absent one). */
function isNoText(value: unknown): boolean {
  return value === null || value === undefined || value === '';
}

/**
 * W00.7: whether the values differ from the loaded state, deeply. Arrays listed in `unordered` (rule paths such as
 * `roles` or `lines[].tags`) are compared as sets of values: choosing the same roles in another order is no change.
 * `null`, absent and `''` are the same (an empty text).
 */
export function sameValues(left: unknown, right: unknown, unordered: ReadonlySet<string>, path = ''): boolean {
  if (isNoText(left) && isNoText(right)) {
    return true;
  }
  if (Array.isArray(left) && Array.isArray(right)) {
    if (left.length !== right.length) {
      return false;
    }
    if (unordered.has(rulePathOf(path))) {
      const remaining = [...right];
      return left.every((item) => {
        const found = remaining.findIndex((candidate) => sameValues(item, candidate, unordered, `${path}[0]`));
        return found >= 0 && remaining.splice(found, 1).length === 1;
      });
    }
    return left.every((item, index) => sameValues(item, right[index], unordered, `${path}[${index}]`));
  }
  if (isPlainObject(left) && isPlainObject(right)) {
    const keys = new Set([...Object.keys(left), ...Object.keys(right)]);
    return [...keys].every((key) => sameValues(left[key], right[key], unordered, path === '' ? key : `${path}.${key}`));
  }
  return Object.is(left, right);
}

function isPlainObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** A deep copy of plain form values (objects, arrays, primitives), also of reactive ones. */
export function copyValues<T>(values: T): T {
  const raw = toRaw(values);
  if (Array.isArray(raw)) {
    return raw.map((item: unknown) => copyValues(item)) as T;
  }
  if (isPlainObject(raw)) {
    return Object.fromEntries(Object.entries(raw).map(([key, item]) => [key, copyValues(item)])) as T;
  }
  return raw;
}
