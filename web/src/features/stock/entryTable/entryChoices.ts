import { computed } from 'vue';
import { api, call, type Ref as RecordRef, type StateResponse } from '@/api';
import { loadContainerTypes, loadLocations } from '@/shared/booking/form';
import type { Validator } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { loadAllPages } from '@/shared/list';
import type { GridOption } from '@/shared/list/grid';
import { useCombinedFailure, useReferenceList, type ReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';

type Named = RecordRef & { active: boolean; color?: string };

const loadStates = (signal: AbortSignal): Promise<StateResponse[]> =>
  loadAllPages((paging) => call(api.listStates({ query: { ...paging, sort: ['name,asc'] }, signal })));

/** The records of one kind, for the cells of all rows and for a filter. */
export interface EntryChoice {
  readonly list: ReferenceList<Named>;
  /** The active records, and the one an entry has now although it is no longer offered. */
  options(saved?: RecordRef): readonly GridOption[];
  labelOf(id: string, saved?: RecordRef): string;
  /** Refuses a record that was deactivated or deleted, unless the entry has it; before the list is there the server decides. */
  available(saved: RecordRef | undefined): Validator;
  /** Every record, as stock can still have an inactive one. */
  readonly filter: () => readonly ChoiceOption[];
}

function useEntryChoice(load: (signal: AbortSignal) => Promise<Named[]>): EntryChoice {
  const { t } = useText();
  const list = useReferenceList<Named>(load);
  const byId = computed(() => (list.records.value === undefined ? undefined
    : new Map(list.records.value.map((record) => [String(record.id), record]))));

  function optionOf({ id, name, active }: Named): GridOption {
    const inactive = t('web.products.choice.inactive', [name]);
    return { value: String(id), label: active ? name : inactive, otherLabels: [active ? inactive : name] };
  }
  /** Made once: hundreds of rows share them. */
  const offered = computed(() => (list.records.value ?? []).filter(({ active }) => active).map(optionOf));

  function labelOf(id: string, saved?: RecordRef): string {
    const record = byId.value?.get(id);
    if (record !== undefined) {
      return optionOf(record).label;
    }
    const name = String(saved?.id) === id ? saved?.name ?? id : id;
    return byId.value === undefined ? name : t('web.products.choice.gone', [name]);
  }

  return {
    list, labelOf,
    options(saved) {
      if (saved === undefined || byId.value?.get(String(saved.id))?.active === true) {
        return offered.value;
      }
      const record = byId.value?.get(String(saved.id));
      return [...offered.value, record === undefined ? { value: String(saved.id), label: labelOf(String(saved.id), saved) } : optionOf(record)];
    },
    available: (saved) => (value) => (value === '' || byId.value === undefined || value === String(saved?.id)
      || byId.value.get(String(value))?.active === true ? undefined
      : { code: 'REFERENCE_UNAVAILABLE', key: textKey('web.products.choice.unavailable') }),
    filter: () => (list.records.value ?? []).map((record) => ({ value: String(record.id), label: optionOf(record).label,
      ...(record.color === undefined ? {} : { color: record.color }) })),
  };
}

/** W06.6: what cells and filters choose from; readable with the permission of the stock (D63). */
export function useEntryChoices() {
  const locations = useEntryChoice(loadLocations);
  const containerTypes = useEntryChoice(loadContainerTypes);
  const states = useEntryChoice(loadStates);
  return {
    locations, containerTypes, states,
    failed: useCombinedFailure([
      { label: textKey('web.stockEntries.location'), list: locations.list },
      { label: textKey('web.stockEntries.containerType'), list: containerTypes.list },
      { label: textKey('web.stockEntries.state'), list: states.list },
    ]),
  };
}

export type EntryChoices = ReturnType<typeof useEntryChoices>;
