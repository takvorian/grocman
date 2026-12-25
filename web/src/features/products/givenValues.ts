import { inject, provide, shallowReactive, type InjectionKey } from 'vue';
import type { FieldBinding, Form } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import type { ValueBlock } from './creationForm';

/** Where a value comes from that neither the user nor the settings gave: the barcode search, the last of the group. */
export type Origin = 'lookup' | 'group';

export interface GivenValues<T extends object, R> {
  /** The form with its fields bound so that what the user changes is known. */
  readonly form: Form<T, R>;
  /** Fills in values; the paths that got one. */
  give(origin: Origin, blocks: readonly ValueBlock[]): string[];
  /** Takes back what an origin gave and the user left as it was. */
  revoke(origin: Origin): void;
  /** The origin of the value a field has now; none once the user has changed it. */
  originOf(path: string): Origin | undefined;
  /** The field got a value since the form was empty, whatever became of it. */
  wasGiven(path: string): boolean;
  /** Some value differs from a new product, except that of the property `apart`, at whatever level. */
  hasInput(apart?: string): boolean;
  /** The user has changed a field, other than the one at the path `apart`. */
  isEdited(apart: string): boolean;
  /** A new product: nothing is given or changed. */
  clear(): void;
}

/**
 * W05.1, W05.2: fills in a new product beside the user. Which source wins: what the user has entered, then the barcode
 * search (it knows this very product), then the product created last in the group, then the settings (`base`, applied by
 * `form.rebase`). A block of values that belong together is left out as a whole once the user has changed one of them.
 */
export function useGivenValues<T extends object, R>(inner: Form<T, R>, base: () => T): GivenValues<T, R> {
  const given = shallowReactive(new Map<string, { origin: Origin; value: string | boolean }>());
  const everGiven = shallowReactive(new Set<string>());
  const edited = shallowReactive(new Set<string>());

  const form: Form<T, R> = {
    ...inner,
    bind<V = string>(path: string) {
      const binding = inner.bind<V>(path);
      return { ...binding, 'onUpdate:modelValue': (value: V) => {
        if (value !== valueAt(inner.values, path)) {
          edited.add(path);
        }
        binding['onUpdate:modelValue'](value);
      } };
    },
  };

  const isOutranked = (path: string, origin: Origin): boolean => edited.has(path)
    || (origin === 'group' && given.get(path)?.origin === 'lookup');

  return {
    form,
    give(origin, blocks) {
      const values = blocks.filter((block) => !Object.keys(block).some((path) => isOutranked(path, origin)))
        .flatMap((block) => Object.entries(block))
        .filter(([path, value]) => value !== valueAt(base(), path));
      for (const [path, value] of values) {
        given.set(path, { origin, value });
        everGiven.add(path);
        inner.set(path, value);
      }
      return values.map(([path]) => path);
    },
    revoke(origin) {
      for (const [path, entry] of [...given]) {
        if (entry.origin === origin) {
          given.delete(path);
          if (!edited.has(path)) {
            inner.set(path, valueAt(base(), path));
          }
        }
      }
    },
    originOf(path) {
      const entry = given.get(path);
      return entry !== undefined && entry.value === valueAt(inner.values, path) ? entry.origin : undefined;
    },
    wasGiven: (path) => everGiven.has(path),
    hasInput(apart) {
      const [values, empty] = [inner.values, base()].map((state) =>
        JSON.stringify(state, (key, value: unknown) => (key === apart ? undefined : value)));
      return values !== empty;
    },
    isEdited: (apart) => [...edited].some((path) => path !== apart),
    clear() {
      given.clear();
      everGiven.clear();
      edited.clear();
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
