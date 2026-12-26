import { inject, provide, shallowReactive, type InjectionKey } from 'vue';
import type { FieldBinding, Form } from '@/shared/form';
import { sameValues } from '@/shared/form/equality';
import { valueAt } from '@/shared/form/paths';
import type { ValueBlock } from './creationForm';

/** Where a value comes from that neither the user nor the settings gave: the barcode search, the last of the group. */
export type Origin = 'lookup' | 'group';

interface Given {
  readonly origin: Origin;
  readonly value: string | boolean;
}

/** A value that was taken out of its field, with where it came from unless the user had entered it. */
export interface TakenBack {
  readonly path: string;
  readonly value: unknown;
  readonly entry: Given | undefined;
}

export interface GivenValues<T extends object, R> {
  readonly form: Form<T, R>;
  /** Fills in values; the paths of the blocks that were not left out. */
  give(origin: Origin, blocks: readonly ValueBlock[]): string[];
  /** Takes back what an origin gave and the user left as it was, except at the paths `kept`; what went. */
  revoke(origin: Origin, kept?: readonly string[]): TakenBack[];
  /** Gives fields back what a new product has, whoever changed them; what went. */
  reset(paths: readonly string[]): TakenBack[];
  /** Puts back what was taken back, unless a field has got another value since. */
  restore(values: readonly TakenBack[]): void;
  /** The origin of the value a field has now; none once the user has changed it. */
  originOf(path: string): Origin | undefined;
  /** The field got a value since the form was empty, whatever became of it. */
  wasGiven(path: string): boolean;
  /** Some value differs from a new product, except that of the property `apart`, at whatever level. */
  hasInput(apart?: string): boolean;
  /** The user has entered something, other than at the path `apart`. */
  isEdited(apart: string): boolean;
  /** A new product: nothing is given or changed. */
  clear(): void;
}

/** Every value of a form with its path; a list of plain values is one value. */
function leavesOf(value: unknown, path = ''): [path: string, value: unknown][] {
  if (Array.isArray(value) && value.some((item) => typeof item === 'object')) {
    return value.flatMap((item, index) => leavesOf(item, `${path}[${index}]`));
  }
  if (typeof value === 'object' && value !== null && !Array.isArray(value)) {
    return Object.entries(value).flatMap(([key, item]) => leavesOf(item, path === '' ? key : `${path}.${key}`));
  }
  return [[path, value]];
}

const NO_SETS: ReadonlySet<string> = new Set();

/**
 * W05.1, W05.2: fills in a new product beside the user. Which source wins: what the user has entered, then the barcode
 * search or the product created last in the group (they know different fields), then the settings (`base`, applied by
 * `form.rebase`). A value is the user's while it is not empty and differs from what the page put there last: a field that
 * got back what it had (a scan typed into it) or was emptied is not. A block of values that belong together is left out as
 * a whole when one of them is the user's, unless its other values are from the same origin already.
 */
export function useGivenValues<T extends object, R>(inner: Form<T, R>, base: () => T): GivenValues<T, R> {
  const given = shallowReactive(new Map<string, Given>());
  const everGiven = shallowReactive(new Set<string>());

  const isEmpty = (value: unknown): boolean => value === '' || (Array.isArray(value) && value.length === 0);
  const lastPut = (path: string): unknown => given.get(path)?.value ?? valueAt(base(), path);
  const isUsers = (path: string, value = valueAt(inner.values, path)): boolean =>
    !isEmpty(value) && !sameValues(value, lastPut(path), NO_SETS);
  const originOf = (path: string): Origin | undefined => {
    const entry = given.get(path);
    return entry !== undefined && entry.value === valueAt(inner.values, path) ? entry.origin : undefined;
  };

  function put(path: string, value: unknown): void {
    if (valueAt(inner.values, path) !== value) {
      inner.set(path, value);
    }
  }

  function takeBack(path: string): TakenBack {
    const taken = { path, value: valueAt(inner.values, path), entry: given.get(path) };
    given.delete(path);
    put(path, valueAt(base(), path));
    return taken;
  }

  function isLeftOut(paths: readonly string[], origin: Origin): boolean {
    return paths.some((path) => isUsers(path)) && !paths.some((path) => originOf(path) === origin);
  }

  return {
    form: inner,
    give(origin, blocks) {
      const offered = blocks.filter((block) => !isLeftOut(Object.keys(block), origin));
      for (const [path, value] of offered.flatMap((block) => Object.entries(block)).filter(([at]) => !isUsers(at))) {
        if (value === valueAt(base(), path)) {
          given.delete(path);
        } else {
          given.set(path, { origin, value });
          everGiven.add(path);
        }
        put(path, value);
      }
      return offered.flatMap((block) => Object.keys(block));
    },
    revoke(origin, kept = []) {
      const gone = [...given].filter(([path, entry]) => entry.origin === origin && !kept.includes(path)).map(([path]) => path);
      const taken = gone.filter((path) => originOf(path) === origin).map(takeBack);
      gone.forEach((path) => given.delete(path));
      return taken;
    },
    reset: (paths) => paths.filter((path) => !sameValues(valueAt(inner.values, path), valueAt(base(), path), NO_SETS))
      .map(takeBack),
    restore(values) {
      for (const { path, value, entry } of values) {
        if (sameValues(valueAt(inner.values, path), valueAt(base(), path), NO_SETS)) {
          put(path, value);
          if (entry !== undefined) {
            given.set(path, entry);
          }
        }
      }
    },
    originOf,
    wasGiven: (path) => everGiven.has(path),
    hasInput(apart) {
      const [values, empty] = [inner.values, base()].map((state) =>
        JSON.stringify(state, (key, value: unknown) => (key === apart ? undefined : value)));
      return values !== empty;
    },
    isEdited: (apart) => leavesOf(inner.values).some(([path, value]) => path !== apart && isUsers(path, value)),
    clear() {
      given.clear();
      everGiven.clear();
    },
  };
}

/** How a field shows where its value comes from: with a text, not by its colour alone. */
export interface FieldMark {
  hint?: string;
  class?: string;
}

export interface FieldMarks {
  of(path: string): FieldMark;
  /** Whether the short form shows a field that is not among the most important ones. */
  isRevealed(path: string): boolean;
}

const MARKS: InjectionKey<FieldMarks> = Symbol('field marks');
const NO_MARKS: FieldMarks = { of: () => ({}), isRevealed: () => false };

/** For the fields of the product form below this component. */
export function provideFieldMarks(marks: FieldMarks): void {
  provide(MARKS, marks);
}

export interface MarkedFields {
  /** As `form.bind`, with the mark of the field; its text comes before `hint`, what the field itself has to say. */
  bind: <V = string>(path: string, hint?: string) => FieldBinding<V> & FieldMark;
  isRevealed: (path: string) => boolean;
}

/** The fields of a form with their marks. Without a provider (a saved product, a copy) no field is marked. */
export function useMarkedFields(form: () => Pick<Form<object, unknown>, 'bind'>): MarkedFields {
  const marks = inject(MARKS, NO_MARKS);
  return {
    bind(path, hint) {
      const mark = marks.of(path);
      const hints = [mark.hint, hint].filter((text) => text !== undefined);
      return { ...form().bind(path), ...mark, ...(hints.length === 0 ? {} : { hint: hints.join(' · ') }) };
    },
    isRevealed: (path) => marks.isRevealed(path),
  };
}
