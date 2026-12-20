/**
 * W00.7: field paths as the server names fields in its errors (`displayName`, `lines[2].amount`): the form reads and
 * writes its values and its errors by the same paths.
 */
type Segment = string | number;

const SEGMENT = /([^.[\]]+)|\[(\d+)\]/g;
const INDEX = /\[\d+\]/g;

export function segmentsOf(path: string): Segment[] {
  return [...path.matchAll(SEGMENT)].map((match) => (match[2] === undefined ? match[1] as string : Number(match[2])));
}

/** The rule key of a path: indexes become `[]` (`lines[2].amount` → `lines[].amount`). */
export function rulePathOf(path: string): string {
  return path.replace(INDEX, '[]');
}

export function valueAt(root: unknown, path: string): unknown {
  let current = root;
  for (const segment of segmentsOf(path)) {
    if (typeof current !== 'object' || current === null) {
      return undefined;
    }
    current = (current as Record<Segment, unknown>)[segment];
  }
  return current;
}

/** Sets a value; the containers on the way must exist (the form's values have their shape from the start). */
export function setValueAt(root: object, path: string, value: unknown): void {
  const segments = segmentsOf(path);
  const last = segments.pop();
  const parent = segments.reduce<unknown>((current, segment) => (current as Record<Segment, unknown>)[segment], root);
  if (last === undefined || typeof parent !== 'object' || parent === null) {
    throw new RangeError(`No field ${path}`);
  }
  (parent as Record<Segment, unknown>)[last] = value;
}

/** Every concrete path of a rule path in the values (`lines[].amount` → `lines[0].amount`, `lines[1].amount`). */
export function expandRulePath(root: unknown, rulePath: string): string[] {
  const marker = rulePath.indexOf('[]');
  if (marker < 0) {
    return [rulePath];
  }
  const head = rulePath.substring(0, marker);
  const tail = rulePath.substring(marker + 2);
  const list = valueAt(root, head);
  if (!Array.isArray(list)) {
    return [];
  }
  return list.flatMap((_, index) => expandRulePath(root, `${head}[${index}]${tail}`));
}
