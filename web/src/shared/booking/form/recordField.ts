import {
  api, call, type ApiError, type ContainerTypeResponse, type LocationResponse, type Ref as RecordRef, type StoreResponse,
} from '@/api';
import type { Validator } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import { loadAllPages } from '@/shared/list';
import { isRefused, useOfferedLabel, useOfferedRecords, useReferenceList, type ReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';

export const loadLocations = (signal: AbortSignal): Promise<LocationResponse[]> =>
  loadAllPages((paging) => call(api.listLocations({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));

export const loadStores = (signal: AbortSignal): Promise<StoreResponse[]> =>
  loadAllPages((paging) => call(api.listStores({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));

export const loadContainerTypes = (signal: AbortSignal): Promise<ContainerTypeResponse[]> =>
  loadAllPages((paging) => call(api.listContainerTypes({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));

export interface RecordFieldOptions {
  /** Reads all records of the list, active or not. */
  load: (signal: AbortSignal) => Promise<(RecordRef & { active: boolean })[]>;
  /** The property of the request (`locationId`), at whatever line. */
  field: string;
  /** The records the server names (a proposal): they can be shown before the list is there, or when it cannot be read. */
  named?: () => readonly RecordRef[];
  /** The ids chosen in the form, in every line. */
  chosen: () => readonly string[];
  isRepeat: () => boolean;
}

export interface RecordField {
  /** For `<ReferenceFailure>`. */
  readonly list: ReferenceList<RecordRef & { active: boolean }>;
  /** What the field with this value offers: the active records, and its own even if it may not be booked any more. */
  options(value: string): ChoiceOption[];
  /** Rule of the field: refuses a record that was deactivated or deleted meanwhile. */
  readonly available: Validator;
  /** The booking was refused (`refused` of `useBookingForm`): if because of this field, the list is read again. */
  refused(error: ApiError): void;
}

/**
 * FM-L, FM-CT: a field of a booking that names a location, a store or a container type, once for all lines of the form. Every
 * active record can be chosen; whether the user may read them is not asked here (D63).
 */
export function useRecordField({ load, field, named = () => [], chosen, isRepeat }: RecordFieldOptions): RecordField {
  const list = useReferenceList(load);
  const labelOf = useOfferedLabel();
  const isListed = ({ id }: RecordRef): boolean => list.records.value?.some((record) => record.id === id) === true;
  const offered = useOfferedRecords(list, () => named().filter((record) => !isListed(record)), () => chosen().filter((id) => id !== ''));
  return {
    list,
    options: (value) => offered.value.filter(({ id, choosable }) => choosable || String(id) === value)
      .map((record) => ({ value: String(record.id), label: labelOf(record) })),
    available: (value) => (!isRepeat() && isRefused(offered.value, String(value))
      ? { code: 'REFERENCE_UNAVAILABLE', key: textKey('web.products.choice.unavailable') } : undefined),
    refused(error) {
      if (error.fieldErrors.some((refusal) => refusal.field === field || refusal.field.endsWith(`.${field}`))) {
        void list.refresh();
      }
    },
  };
}
