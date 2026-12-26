import { watch } from 'vue';
import { decimal, positive, type Form, type Validator } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import { textKey } from '@/shared/i18n';
import { AMOUNT } from './limits';

/** W04.4, W05.3: the content of a barcode, an amount with its unit, as every form that edits one checks it. */

/**
 * D40 (d): an amount without a unit, or a unit without an amount, says nothing. `other`: the path of the other one in the
 * form.
 */
export const contentComplete = (other: string): Validator => (value, { values }) =>
  (value === '' && valueAt(values, other) !== ''
    ? { code: 'CONTENT_INCOMPLETE', key: textKey('web.products.barcodes.contentIncomplete') } : undefined);

export const amountRules = (unitPath: string): readonly Validator[] =>
  [contentComplete(unitPath), decimal(AMOUNT), positive(textKey('web.products.amountPositive'))];

/** "Amount and unit" stands at the one that is missing, but clearing the other one mends it too. */
export function useContentPair(form: Pick<Form<object, unknown>, 'values' | 'set' | 'errorsOf'>, amountPath: string,
  unitPath: string): void {
  watch(() => [valueAt(form.values, amountPath), valueAt(form.values, unitPath)], () => {
    for (const path of [amountPath, unitPath]) {
      const value = valueAt(form.values, path);
      if (value === '' && form.errorsOf(path).length > 0) {
        form.set(path, value);
      }
    }
  });
}
