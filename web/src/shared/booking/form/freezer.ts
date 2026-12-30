import { shallowReactive, watch } from 'vue';
import type { Form, Validator } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import { textKey } from '@/shared/i18n';

/** Where stock goes in a form of a booking: the line it belongs to and the location chosen there. */
export interface StockTarget {
  /** Of the line: `form.rows('lines').key(index)`; anything that stays while other lines come and go. */
  readonly key: string | number;
  /** Of the field of the confirmation: `lines[0].confirmNotFreezable`. */
  readonly path: string;
  /** The location chosen or proposed, `''`: none. */
  readonly locationId: string;
  /** What the preview says about this location now (`notFreezable`). */
  readonly notFreezable: boolean;
}

/** Rule of the field of the confirmation. It is on the page only while it is asked for, so it is required then. */
export const FREEZER_RULE: Validator = (value) => (value === true ? undefined
  : { code: 'REQUIRED', key: textKey('web.booking.freezer.required') });

export interface FreezerConfirmations {
  isAsked(key: string | number): boolean;
  /** The paths of the confirmations that are asked for and not given: `demanded` of `useProposals`. */
  unconfirmed(): readonly string[];
}

/**
 * FM-BK-12, D57: the confirmation that stock which is not freezable goes into a freezer. It belongs to one line and its
 * location: another location takes it back. It is asked for when the preview says so, and also when the server refused the
 * booking because of it although the preview had not said so. Draw it with `<FreezerConfirmation v-if="isAsked(key)">`.
 */
export function useFreezerConfirmations(form: Pick<Form<object, unknown>, 'values' | 'errorsOf' | 'set'>,
  targets: () => readonly StockTarget[]): FreezerConfirmations {
  /** The lines the server refused at their present location. */
  const refused = shallowReactive(new Set<string | number>());
  const targetOf = (key: string | number) => targets().find((target) => target.key === key);

  watch(targets, (now, before) => {
    for (const { key, path, locationId } of now) {
      const known = before.find((target) => target.key === key);
      if (known !== undefined && known.locationId !== locationId) {
        refused.delete(key);
        form.set(path, false);
      }
    }
    [...refused].filter((key) => now.every((target) => target.key !== key)).forEach((key) => refused.delete(key));
  });
  watch(() => targets().filter(({ path }) => form.errorsOf(path).length > 0).map(({ key }) => key), (keys) => {
    keys.forEach((key) => refused.add(key)); // it stays there when the message goes, or an answer could not be taken back
  });
  const isGiven = ({ path }: StockTarget): boolean => valueAt(form.values, path) === true;
  const isAskedFor = (target: StockTarget): boolean => target.notFreezable || refused.has(target.key) || isGiven(target)
    || form.errorsOf(target.path).length > 0;
  return {
    isAsked(key) {
      const target = targetOf(key);
      return target !== undefined && isAskedFor(target);
    },
    unconfirmed: () => targets().filter((target) => isAskedFor(target) && !isGiven(target)).map(({ path }) => path),
  };
}
