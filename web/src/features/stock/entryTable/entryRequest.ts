import type { ApiError, StockEntriesPatchRequest, StockEntryEditRequest } from '@/api';
import { headRequest, type BookingHeadValues } from '@/shared/booking/form';
import { serverFieldMessage, type StoredFieldMessage, type StoredText } from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import type { CellRef, GridValue, RowState } from '@/shared/list/grid';
import type { EntriesPreview, Entry, EntryPreview } from './entryApi';
import { EDITABLE, type EditableField } from './entryList';

/** What is entered in the view before saving; the key of the head is that of the correction. */
export interface SaveValues extends BookingHeadValues {
  transferKeyId: string;
  /** FM-BK-12: the freezer proposes due dates. */
  useDefaults: boolean;
  /** In the order of the entries sent. */
  entries: { confirmNotFreezable: boolean }[];
}

function valueOf(field: string, value: GridValue): unknown {
  const text = typeof value === 'string' ? value.trim() : '';
  if (text === '') {
    return null;
  }
  return field === 'locationId' || field === 'containerTypeId' ? Number(text) : field === 'tareWeight' ? toApiNumber(text) : text;
}

/** FM-BK-11, FM-BK-16, FM-CT-2: only what was changed is sent, `null` empties; the version is that of the row it was changed in. */
export const editOf = ({ row, changes }: Pick<RowState<Entry>, 'row' | 'changes'>): StockEntryEditRequest => ({
  stockEntryId: row.id, version: row.version, ...Object.fromEntries([...changes].map(([field, value]) => [field, valueOf(field, value)])),
});

/** The request of what the view held when its button was pressed; a key goes along only for what is booked. */
export function saveRequest(states: readonly RowState<Entry>[], values: SaveValues,
  { transfer, correction }: Pick<EntriesPreview, 'transfer' | 'correction'>): StockEntriesPatchRequest {
  const { keyId, ...head } = headRequest(values);
  return {
    ...head, useDefaults: values.useDefaults,
    ...(keyId === undefined || correction === undefined ? {} : { correctionKeyId: keyId }),
    ...(values.transferKeyId === '' || transfer === undefined ? {} : { transferKeyId: Number(values.transferKeyId) }),
    entries: states.map((state, index) => ({ ...editOf(state),
      ...(values.entries[index]?.confirmNotFreezable === true ? { confirmNotFreezable: true } : {}) })),
  };
}

/** The values a save gives the cells of an entry, also those it changes beyond the ones entered. */
export function savedValues(
  { dueDate, chillFrom, location, containerType, tareWeight, note }: Pick<EntryPreview, 'dueDate' | 'chillFrom' | 'location' | 'containerType' | 'tareWeight' | 'note'>): ReadonlyMap<EditableField, GridValue> {
  return new Map<EditableField, GridValue>([['dueDate', dueDate ?? ''], ['chillFrom', chillFrom ?? ''], ['locationId', String(location.id)],
    ['containerTypeId', containerType === undefined ? '' : String(containerType.id)], ['tareWeight', fromApiNumber(tareWeight)], ['note', note ?? '']]);
}

/** Whether an entry, read again after a save, holds everything the save sent for it. */
export function holdsSent({ row, changes }: Pick<RowState<Entry>, 'row' | 'changes'>, now: Entry | undefined): boolean {
  if (now === undefined || now.version <= row.version) {
    return false;
  }
  const values: ReadonlyMap<string, GridValue> = savedValues(now);
  return [...changes].every(([field, value]) => valueOf(field, value) === valueOf(field, values.get(field) ?? ''));
}

const OF_ENTRY = /^entries\[(\d+)\]\.(\w+)$/;
const EDITED: ReadonlySet<string> = new Set(EDITABLE);

/** Whether a refusal is about what stands in the table; one about the head or a confirmation is corrected in the view itself. */
export const isAboutTable = ({ fieldErrors }: ApiError): boolean => fieldErrors.some(({ field }) => {
  const [, , name = ''] = OF_ENTRY.exec(field) ?? [];
  return EDITED.has(name) || name === 'version' || name === 'stockEntryId';
});

export interface Refusal {
  cells: (CellRef & { message: StoredFieldMessage })[];
  /** Entries someone else has changed or used up. */
  stale: number[];
  /** What belongs to no cell. */
  others: StoredText[];
}

export function refusalOf(error: ApiError, sent: readonly Entry[], language: string): Refusal {
  const refusal: Refusal = { cells: [], stale: [], others: [] };
  for (const fieldError of error.fieldErrors) {
    const [, index = '', field = ''] = OF_ENTRY.exec(fieldError.field) ?? [];
    const entry = index === '' ? undefined : sent[Number(index)];
    const message = serverFieldMessage(fieldError, language);
    if (entry !== undefined && (field === 'stockEntryId' || field === 'version')) {
      refusal.stale.push(entry.id);
    } else if (entry !== undefined && EDITED.has(field)) {
      refusal.cells.push({ row: entry.id, column: field, message });
    } else {
      refusal.others.push(message);
    }
  }
  return refusal;
}
