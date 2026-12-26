import { computed, watch, type ComputedRef } from 'vue';
import type { ApiError, Ref as RecordRef } from '@/api';
import type { Form, Validator } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import { textKey, useText } from '@/shared/i18n';
import type { ChoiceOption } from '@/shared/ui';
import { useOfferedRecords, type OfferedRecord } from './offeredRecords';
import type { ReferenceList } from './referenceList';

/** The name of a record in a choice; one that may no longer be chosen says so. */
export function useOfferedLabel(): (record: OfferedRecord) => string {
  const { t } = useText();
  return ({ name, status }) => {
    if (status === 'active') {
      return name;
    }
    return status === 'inactive' ? t('web.products.choice.inactive', [name]) : t('web.products.choice.gone', [name]);
  };
}

/** A record the list knows and that may not be saved; one that is not in the list (yet) is left to the server. */
export function isRefused(records: readonly OfferedRecord[], id: string): boolean {
  return records.some((record) => !record.choosable && String(record.id) === id);
}

export interface RecordChoice {
  readonly options: ComputedRef<readonly ChoiceOption[]>;
  /** Refuses a record that is no longer available. */
  readonly available: Validator;
  /** The server refused the record of the field: the list is older than the server's and is read again. */
  refused(error: ApiError): void;
}

/** One field of a dialog that names a record of a list (`path`, its id): offered as in the form of the product. */
export function useRecordChoice(form: Pick<Form<object, unknown>, 'values' | 'set' | 'touch'>, path: string,
  list: ReferenceList<RecordRef & { active: boolean }>, saved: () => RecordRef | undefined): RecordChoice {
  const labelOf = useOfferedLabel();
  const chosen = (): string => String(valueAt(form.values, path));
  const offered = useOfferedRecords(list, () => [saved()].filter((record) => record !== undefined),
    () => [chosen()].filter((id) => id !== ''));

  watch(offered, (now) => {
    if (isRefused(now, chosen())) {
      form.set(path, chosen()); // the server's reason goes, the form says it from now on
      form.touch(path);
    }
  });
  return {
    options: computed(() => offered.value.map((record) => ({ value: String(record.id), label: labelOf(record) }))),
    available: (value) => (isRefused(offered.value, String(value))
      ? { code: 'REFERENCE_UNAVAILABLE', key: textKey('web.products.choice.unavailable') } : undefined),
    refused(error) {
      if (error.errorsOf(path).length > 0) {
        void list.refresh();
      }
    },
  };
}
